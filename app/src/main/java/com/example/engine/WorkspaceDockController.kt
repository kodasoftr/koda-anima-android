package com.example.engine

import android.content.Context
import com.example.model.DockLayoutState
import com.example.model.DockPanelState
import com.example.model.DockRegion
import com.example.model.WorkspaceUiTheme
import org.json.JSONArray
import org.json.JSONObject

/**
 * Thin Kotlin wrapper persisting per-profile `DockLayoutState` JSON offline and routing
 * every layout mutation (collapse/minimize, resize, re-dock, float, factory reset) through
 * the Rust `DockManager` via `NativeRustBridge`.
 */
object WorkspaceDockController {
    private const val PREFS_NAME = "kodanima_dock_layouts_v1"

    data class ProfileSwitchResult(
        val layout: DockLayoutState,
        val activeToolId: String,
        val activeToolBase: String,
        val activeToolLabel: String,
        val usedFallback: Boolean
    )

    fun switchProfile(
        context: Context,
        theme: WorkspaceUiTheme,
        viewportWDp: Float,
        viewportHDp: Float
    ): ProfileSwitchResult {
        val saved = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString("dock_${theme.id}", "")
        }.getOrNull().orEmpty()
        val safeW = if (viewportWDp.isFinite() && viewportWDp > 0f) viewportWDp else 800f
        val safeH = if (viewportHDp.isFinite() && viewportHDp > 0f) viewportHDp else 420f
        val respJson = NativeRustBridge.switchWorkspaceProfileJson(
            profileId = theme.id,
            savedJson = saved,
            viewportWDp = safeW,
            viewportHDp = safeH
        )
        return try {
            val obj = JSONObject(respJson)
            val layoutObj = obj.optJSONObject("layout")
            val layout = if (layoutObj != null) {
                parseLayout(theme.id, layoutObj.toString())
            } else {
                parseLayout(theme.id, NativeRustBridge.defaultDockLayoutJson(theme.id, safeW, safeH))
            }
            val safeLayout = if (layout.panels.isEmpty()) {
                parseLayout(theme.id, NativeRustBridge.defaultDockLayoutJson(theme.id, safeW, safeH))
            } else layout
            val usedFallback = obj.optBoolean("used_fallback", false)
            if (usedFallback) {
                runCatching {
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString("dock_${theme.id}", serializeLayout(safeLayout))
                        .apply()
                }
            }
            val fallbackTool = NativeRustBridge.resolveCanonicalTool(theme.id, "")
            ProfileSwitchResult(
                layout = safeLayout,
                activeToolId = obj.optString("active_tool_id", fallbackTool.id).ifBlank { fallbackTool.id },
                activeToolBase = obj.optString("active_tool_base", fallbackTool.baseTool).ifBlank { fallbackTool.baseTool },
                activeToolLabel = obj.optString("active_tool_label", fallbackTool.label).ifBlank { fallbackTool.label },
                usedFallback = usedFallback
            )
        } catch (_: Throwable) {
            val fallbackLayout = parseLayout(theme.id, NativeRustBridge.defaultDockLayoutJson(theme.id, safeW, safeH))
            val fallbackTool = NativeRustBridge.resolveCanonicalTool(theme.id, "")
            ProfileSwitchResult(
                layout = fallbackLayout,
                activeToolId = fallbackTool.id,
                activeToolBase = fallbackTool.baseTool,
                activeToolLabel = fallbackTool.label,
                usedFallback = true
            )
        }
    }

    fun load(context: Context, theme: WorkspaceUiTheme, viewportWDp: Float, viewportHDp: Float): DockLayoutState {
        return switchProfile(context, theme, viewportWDp, viewportHDp).layout
    }

    fun applyAndSave(
        context: Context,
        theme: WorkspaceUiTheme,
        current: DockLayoutState,
        action: String,
        panelId: String = "",
        regionId: String = "",
        deltaA: Float = 0f,
        deltaB: Float = 0f,
        viewportWDp: Float = current.lastViewportWDp,
        viewportHDp: Float = current.lastViewportHDp
    ): DockLayoutState {
        val safeW = if (viewportWDp.isFinite() && viewportWDp > 0f) viewportWDp else 800f
        val safeH = if (viewportHDp.isFinite() && viewportHDp > 0f) viewportHDp else 420f
        val nextJson = NativeRustBridge.dispatchDockActionJson(
            profileId = theme.id,
            currentJson = serializeLayout(current),
            action = action,
            panelId = panelId,
            regionId = regionId,
            deltaA = if (deltaA.isFinite()) deltaA else 0f,
            deltaB = if (deltaB.isFinite()) deltaB else 0f,
            viewportWDp = safeW,
            viewportHDp = safeH
        )
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("dock_${theme.id}", nextJson)
                .apply()
        }
        return parseLayout(theme.id, nextJson)
    }

    fun serializeLayout(state: DockLayoutState): String = JSONObject().apply {
        put("profile", state.profileId)
        put("left_dock_dp", state.leftDockDp.toDouble())
        put("right_dock_dp", state.rightDockDp.toDouble())
        put("top_dock_dp", state.topDockDp.toDouble())
        put("bottom_dock_dp", state.bottomDockDp.toDouble())
        put("chrome_hidden", state.chromeHidden)
        put("last_viewport_w_dp", state.lastViewportWDp.toDouble())
        put("last_viewport_h_dp", state.lastViewportHDp.toDouble())
        val arr = JSONArray()
        state.panels.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("title", p.title)
                put("region", p.region.id)
                put("restore_region", p.restoreRegion.id)
                put("size_dp", p.sizeDp.toDouble())
                put("min_size_dp", p.minSizeDp.toDouble())
                put("max_size_dp", p.maxSizeDp.toDouble())
                put("collapsed", p.collapsed)
                put("visible", p.visible)
                put("tab_group", p.tabGroup)
                put("tab_order", p.tabOrder)
                put("float_x", p.floatX.toDouble())
                put("float_y", p.floatY.toDouble())
                put("float_w", p.floatW.toDouble())
                put("float_h", p.floatH.toDouble())
            })
        }
        put("panels", arr)
    }.toString()

    fun parseLayout(fallbackProfileId: String, json: String): DockLayoutState {
        return try {
            val obj = JSONObject(json)
            val panelsArr = obj.optJSONArray("panels") ?: JSONArray()
            val panels = ArrayList<DockPanelState>(panelsArr.length())
            for (i in 0 until panelsArr.length()) {
                val p = panelsArr.optJSONObject(i) ?: continue
                panels.add(
                    DockPanelState(
                        id = p.optString("id", "panel_$i"),
                        title = p.optString("title", "Panel"),
                        region = DockRegion.fromId(p.optString("region", "RIGHT")),
                        restoreRegion = DockRegion.fromId(p.optString("restore_region", "RIGHT")),
                        sizeDp = p.optDouble("size_dp", 160.0).toFloat(),
                        minSizeDp = p.optDouble("min_size_dp", 96.0).toFloat(),
                        maxSizeDp = p.optDouble("max_size_dp", 320.0).toFloat(),
                        collapsed = p.optBoolean("collapsed", false),
                        visible = p.optBoolean("visible", true),
                        tabGroup = p.optString("tab_group", "main"),
                        tabOrder = p.optInt("tab_order", i),
                        floatX = p.optDouble("float_x", 40.0).toFloat(),
                        floatY = p.optDouble("float_y", 72.0).toFloat(),
                        floatW = p.optDouble("float_w", 220.0).toFloat(),
                        floatH = p.optDouble("float_h", 260.0).toFloat()
                    )
                )
            }
            DockLayoutState(
                profileId = obj.optString("profile", fallbackProfileId),
                panels = panels,
                leftDockDp = obj.optDouble("left_dock_dp", 148.0).toFloat(),
                rightDockDp = obj.optDouble("right_dock_dp", 176.0).toFloat(),
                topDockDp = obj.optDouble("top_dock_dp", 0.0).toFloat(),
                bottomDockDp = obj.optDouble("bottom_dock_dp", 124.0).toFloat(),
                chromeHidden = obj.optBoolean("chrome_hidden", false),
                lastViewportWDp = obj.optDouble("last_viewport_w_dp", 800.0).toFloat(),
                lastViewportHDp = obj.optDouble("last_viewport_h_dp", 420.0).toFloat()
            )
        } catch (_: Throwable) {
            DockLayoutState(
                profileId = fallbackProfileId,
                panels = emptyList(),
                leftDockDp = 148f,
                rightDockDp = 176f,
                topDockDp = 0f,
                bottomDockDp = 124f,
                chromeHidden = false,
                lastViewportWDp = 800f,
                lastViewportHDp = 420f
            )
        }
    }

    fun saveCustomTheme(context: Context, theme: com.example.ui.components.ThreeWheelCustomTheme) {
        runCatching {
            val obj = JSONObject().apply {
                put("enabled", theme.enabled)
                put("bg", theme.bgArgb)
                put("panel", theme.panelArgb)
                put("accent", theme.accentArgb)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("three_wheel_theme_v1", obj.toString())
                .apply()
        }
    }

    fun loadCustomTheme(context: Context, fallback: com.example.model.KodanimaTheme): com.example.ui.components.ThreeWheelCustomTheme {
        return runCatching {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString("three_wheel_theme_v1", "")
                .orEmpty()
            if (raw.isBlank()) {
                return com.example.ui.components.ThreeWheelCustomTheme(false, fallback.bg, fallback.panel, fallback.accent)
            }
            val obj = JSONObject(raw)
            com.example.ui.components.ThreeWheelCustomTheme(
                enabled = obj.optBoolean("enabled", false),
                bgArgb = obj.optLong("bg", fallback.bg),
                panelArgb = obj.optLong("panel", fallback.panel),
                accentArgb = obj.optLong("accent", fallback.accent)
            )
        }.getOrElse {
            com.example.ui.components.ThreeWheelCustomTheme(false, fallback.bg, fallback.panel, fallback.accent)
        }
    }
}
