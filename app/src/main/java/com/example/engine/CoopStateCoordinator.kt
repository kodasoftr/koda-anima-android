package com.example.engine

import com.example.model.ConfirmedStrokeOp
import com.example.model.CoopKhqDelta
import com.example.model.CoopKhqOpType
import com.example.model.DrawingStroke
import com.example.model.RemoteLiveStroke
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Flicker-free Coop state coordinator shared across Animation (`.kodanima`) and Manga/HQ (`.khq`).
 *
 * Architectural guarantees:
 * 1) Confirmed base strokes are indexed and ordered deterministically by `(pageId, peerId, opSeq, strokeId)`.
 * 2) In-flight live strokes from remote peers live in a completely isolated per-peer buffer (`inFlightByPeer`),
 *    so preview updates NEVER mutate or re-bake the confirmed base canvas.
 * 3) On `StrokeEnd` (`STROKE` packet), the confirmed op is promoted atomically and only matching in-flight
 *    entries are cleared in the same lock acquisition — eliminating single-frame stroke disappearance/flicker.
 * 4) On reconnect snapshot sync, confirmed state swaps atomically in one transaction (zero blank-canvas wipe).
 * 5) Collaborative `.khq` deltas (strokes, layers, vector panels, speech balloons/text) carry `(pageId, peerId, opSeq)`.
 */
class CoopStateCoordinator {

    private val lock = Any()
    private val confirmedOps = LinkedHashMap<String, ConfirmedStrokeOp>() // strokeId -> op
    private val inFlightByPeer = ConcurrentHashMap<String, RemoteLiveStroke>()
    private val lastConfirmedSeqByPeer = ConcurrentHashMap<String, Long>()
    private val pendingKhqDeltas = ArrayList<CoopKhqDelta>()
    private val localOpSeqGenerator = AtomicLong(0L)

    @Volatile
    var snapshotGeneration: Long = 0L
        private set

    fun nextLocalOpSeq(): Long = localOpSeqGenerator.incrementAndGet()

    /**
     * Updates a peer's isolated in-flight live stroke buffer without modifying the confirmed base.
     */
    fun upsertInFlightLiveStroke(live: RemoteLiveStroke): Boolean {
        synchronized(lock) {
            val stroke = live.stroke
            if (stroke != null && confirmedOps.containsKey(stroke.id)) {
                return false
            }
            val prev = inFlightByPeer[live.peerId]
            if (prev != null && live.opSeq > 0L && prev.opSeq > live.opSeq) {
                return false
            }
            if (stroke == null) {
                inFlightByPeer.remove(live.peerId)
            } else {
                inFlightByPeer[live.peerId] = live
            }
            return true
        }
    }

    /**
     * Atomically promotes a peer's in-flight stroke into the confirmed base on `StrokeEnd`.
     * Returns `true` if the op is newly confirmed (idempotent on duplicate packets).
     */
    fun promoteOnStrokeEnd(op: ConfirmedStrokeOp): Boolean {
        synchronized(lock) {
            val live = inFlightByPeer[op.peerId]
            if (live != null) {
                val sameStroke = live.stroke?.id == op.stroke.id
                val sameScope = (live.pageId == op.pageId && live.frameIndex == op.frameIndex && live.layerIndex == op.layerIndex)
                if (sameStroke || sameScope) {
                    inFlightByPeer.remove(op.peerId)
                }
            }
            if (confirmedOps.containsKey(op.stroke.id)) {
                return false
            }
            val prevSeq = lastConfirmedSeqByPeer[op.peerId] ?: 0L
            if (op.opSeq > prevSeq) {
                lastConfirmedSeqByPeer[op.peerId] = op.opSeq
            }
            confirmedOps[op.stroke.id] = op
            return true
        }
    }

    /**
     * Returns confirmed strokes sorted deterministically by `(pageId, peerId, opSeq, stroke.id)`.
     */
    fun snapshotConfirmedOrdered(pageId: String? = null): List<ConfirmedStrokeOp> {
        synchronized(lock) {
            val source = if (pageId == null) {
                confirmedOps.values.toList()
            } else {
                confirmedOps.values.filter { it.pageId == pageId }
            }
            return source.sortedWith(
                compareBy<ConfirmedStrokeOp>(
                    { it.pageId },
                    { it.peerId },
                    { it.opSeq },
                    { it.stroke.id }
                )
            )
        }
    }

    /**
     * Returns a snapshot of isolated in-flight strokes for overlay rendering (never touching confirmed base).
     */
    fun snapshotInFlightStrokes(pageId: String? = null): List<RemoteLiveStroke> {
        val values = inFlightByPeer.values.toList()
        return if (pageId == null) values else values.filter { it.pageId == pageId }
    }

    fun isStrokeConfirmed(strokeId: String): Boolean = synchronized(lock) {
        confirmedOps.containsKey(strokeId)
    }

    /**
     * Atomically replaces the confirmed base after a reconnect/resync without ever clearing
     * the canvas to an intermediate empty state.
     */
    fun atomicReconnectSwap(newConfirmed: List<ConfirmedStrokeOp>): Long {
        synchronized(lock) {
            val ordered = newConfirmed.sortedWith(
                compareBy<ConfirmedStrokeOp>(
                    { it.pageId },
                    { it.peerId },
                    { it.opSeq },
                    { it.stroke.id }
                )
            )
            confirmedOps.clear()
            lastConfirmedSeqByPeer.clear()
            for (op in ordered) {
                confirmedOps[op.stroke.id] = op
                val prev = lastConfirmedSeqByPeer[op.peerId] ?: 0L
                if (op.opSeq > prev) {
                    lastConfirmedSeqByPeer[op.peerId] = op.opSeq
                }
            }
            // Drop any in-flight preview that is now already part of confirmed base
            val iterator = inFlightByPeer.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val liveId = entry.value.stroke?.id
                if (liveId != null && confirmedOps.containsKey(liveId)) {
                    iterator.remove()
                }
            }
            snapshotGeneration += 1L
            return snapshotGeneration
        }
    }

    fun recordKhqDelta(delta: CoopKhqDelta): Boolean {
        synchronized(lock) {
            val duplicate = pendingKhqDeltas.any {
                it.pageId == delta.pageId &&
                    it.peerId == delta.peerId &&
                    it.opSeq == delta.opSeq &&
                    it.opType == delta.opType
            }
            if (duplicate) return false
            pendingKhqDeltas.add(delta)
            if (pendingKhqDeltas.size > 512) {
                pendingKhqDeltas.removeAt(0)
            }
            return true
        }
    }

    fun drainKhqDeltasOrdered(pageId: String? = null): List<CoopKhqDelta> {
        synchronized(lock) {
            val matched = if (pageId == null) {
                pendingKhqDeltas.toList()
            } else {
                pendingKhqDeltas.filter { it.pageId == pageId }
            }
            return matched.sortedWith(
                compareBy<CoopKhqDelta>({ it.pageId }, { it.peerId }, { it.opSeq })
            )
        }
    }

    fun clearPeerInFlight(peerId: String) {
        inFlightByPeer.remove(peerId)
    }

    fun clearAll() {
        synchronized(lock) {
            confirmedOps.clear()
            inFlightByPeer.clear()
            lastConfirmedSeqByPeer.clear()
            pendingKhqDeltas.clear()
            snapshotGeneration += 1L
        }
    }
}
