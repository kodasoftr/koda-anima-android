package com.example.engine

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.model.AppUiMode
import com.example.model.DeviceInterfaceOverride

/**
 * Detected physical / window form factor for adaptive interface layout and sizing.
 */
enum class DeviceFormFactor(
    val id: String,
    val labelPt: String,
    val descriptionPt: String
) {
    MOBILE(
        id = "MOBILE",
        labelPt = "Mobile (Celular)",
        descriptionPt = "Layout compacto para toque com uma mão e barra inferior otimizada."
    ),
    FOLDABLE_DUAL(
        id = "FOLDABLE_DUAL",
        labelPt = "Dual-Screen / Dobrável",
        descriptionPt = "Interface dividida equilibrada para celulares dobráveis e telas duplas."
    ),
    TABLET(
        id = "TABLET",
        labelPt = "Tablet",
        descriptionPt = "Layout amplo intermediário com grade de 3 colunas e painéis ergonômicos."
    ),
    DESKTOP(
        id = "DESKTOP",
        labelPt = "Desktop / DeX / ChromeOS",
        descriptionPt = "Tamanho compacto de computador, workspace PC e densidade nítida."
    ),
    ANDROID_TV(
        id = "ANDROID_TV",
        labelPt = "Android TV / TV Box",
        descriptionPt = "Escala pequena proporcional à tela com margens de segurança e foco D-Pad."
    )
}

/**
 * Runtime signals extracted from Android `Context` / `Configuration` to classify
 * the device form factor cleanly without leaking Activity references.
 */
@Immutable
data class DeviceHardwareSignals(
    val isTelevision: Boolean = false,
    val isDeskMode: Boolean = false,
    val isChromeOs: Boolean = false,
    val hasHingeSensor: Boolean = false,
    val hasTouchscreen: Boolean = true,
    val isLowRam: Boolean = false
)

/**
 * Resolved UI profile driving adaptive scale, layout structure, grid density,
 * overscan margins, dialog widths, and remote/keyboard ergonomics.
 */
@Immutable
data class DeviceUiProfile(
    val formFactor: DeviceFormFactor = DeviceFormFactor.MOBILE,
    val recommendedUiMode: AppUiMode = AppUiMode.MOBILE,
    val recommendedUiScale: Float = 0.94f,
    val overscanPaddingHorizontalDp: Int = 0,
    val overscanPaddingVerticalDp: Int = 0,
    val homeGridColumns: Int = 2,
    val maxContentWidthDp: Int = 600,
    val dialogMaxWidthDp: Int = 440,
    val isDualPaneLayout: Boolean = false,
    val isTvRemoteMode: Boolean = false,
    val compactControls: Boolean = false,
    val isLowRam: Boolean = false,
    val effectiveWidthDp: Int = 412,
    val effectiveHeightDp: Int = 915
)

val LocalDeviceUiProfile = staticCompositionLocalOf { DeviceUiProfile() }

/**
 * Multi-form-factor detection and adaptive sizing engine for Kodanima2D.
 *
 * Covers:
 * - Mobile phones (compact & standard, portrait & landscape)
 * - Dual-screen & foldable devices (hinge sensor / near-square inner viewport)
 * - Tablets (portrait & landscape)
 * - Desktop / Samsung DeX / ChromeOS / large freeform windows
 * - Android TV / TV Box (small screen-proportional scale + TV-safe overscan margins + D-Pad mode)
 */
object DeviceFormFactorEngine {

    /**
     * Collects hardware/OS capabilities safely across API 24–36+ OEMs and TV boxes.
     */
    fun collectHardwareSignals(context: Context): DeviceHardwareSignals {
        val pm = context.packageManager
        val uiModeType = runCatching {
            val um = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            um?.currentModeType ?: context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        }.getOrElse {
            context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        }

        val hasLeanback = runCatching { pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }.getOrDefault(false)
        @Suppress("DEPRECATION")
        val hasTelevisionFeature = runCatching { pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) }.getOrDefault(false)
        val isTelevision = uiModeType == Configuration.UI_MODE_TYPE_TELEVISION || hasLeanback || hasTelevisionFeature

        val isChromeOs = runCatching {
            pm.hasSystemFeature("org.chromium.arc") ||
                pm.hasSystemFeature("org.chromium.arc.device_management") ||
                pm.hasSystemFeature("android.hardware.type.pc")
        }.getOrDefault(false)

        val isDeskMode = uiModeType == Configuration.UI_MODE_TYPE_DESK || isChromeOs

        val hasHingeSensor = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
            } else {
                pm.hasSystemFeature("android.hardware.sensor.hinge_angle")
            }
        }.getOrDefault(false)

        val hasTouchscreen = runCatching {
            pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) ||
                pm.hasSystemFeature(PackageManager.FEATURE_FAKETOUCH)
        }.getOrDefault(true)

        val isLowRam = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.isLowRamDevice == true
        }.getOrDefault(false)

        return DeviceHardwareSignals(
            isTelevision = isTelevision,
            isDeskMode = isDeskMode,
            isChromeOs = isChromeOs,
            hasHingeSensor = hasHingeSensor,
            hasTouchscreen = hasTouchscreen,
            isLowRam = isLowRam
        )
    }

    /**
     * Pure classification function (100% unit-testable in JVM/Robolectric without a display).
     * Uses available viewport dimensions (e.g. from `BoxWithConstraints`) instead of static
     * display metrics so fold/unfold, split-screen, DeX resizing, and TV boxes react instantly.
     */
    fun classifyDeviceProfile(
        widthDp: Int,
        heightDp: Int,
        isTelevision: Boolean = false,
        isDeskMode: Boolean = false,
        isChromeOs: Boolean = false,
        hasHingeSensor: Boolean = false,
        hasTouchscreen: Boolean = true,
        isLowRam: Boolean = false,
        override: DeviceInterfaceOverride = DeviceInterfaceOverride.AUTO
    ): DeviceUiProfile {
        val safeW = widthDp.coerceAtLeast(240)
        val safeH = heightDp.coerceAtLeast(240)
        val aspect = safeW.toFloat() / safeH.toFloat()
        val isNearSquareUnfolded = safeW >= 580 && safeH >= 540 && aspect in 0.72f..1.38f
        val isLandscape = safeW > safeH

        val detectedFormFactor = when {
            isTelevision || (!hasTouchscreen && isLandscape && safeW >= 720) -> DeviceFormFactor.ANDROID_TV
            isDeskMode || isChromeOs || (safeW >= 1200 && safeH >= 600) -> DeviceFormFactor.DESKTOP
            hasHingeSensor && safeW >= 540 && safeH >= 500 -> DeviceFormFactor.FOLDABLE_DUAL
            isNearSquareUnfolded -> DeviceFormFactor.FOLDABLE_DUAL
            safeW >= 600 && safeH >= 480 -> DeviceFormFactor.TABLET
            else -> DeviceFormFactor.MOBILE
        }

        val formFactor = when (override) {
            DeviceInterfaceOverride.AUTO -> detectedFormFactor
            DeviceInterfaceOverride.MOBILE -> DeviceFormFactor.MOBILE
            DeviceInterfaceOverride.FOLDABLE_DUAL -> DeviceFormFactor.FOLDABLE_DUAL
            DeviceInterfaceOverride.TABLET -> DeviceFormFactor.TABLET
            DeviceInterfaceOverride.DESKTOP -> DeviceFormFactor.DESKTOP
            DeviceInterfaceOverride.ANDROID_TV -> DeviceFormFactor.ANDROID_TV
        }

        return when (formFactor) {
            DeviceFormFactor.ANDROID_TV -> {
                // TV gets deliberately SMALL, screen-proportional UI scale so 1080p/4K TVs look
                // crisp and refined instead of giant blown-up phone controls.
                val tvScale = when {
                    safeW >= 1600 -> 0.58f
                    safeW >= 1200 -> 0.64f
                    safeW >= 960 -> 0.70f
                    else -> 0.76f
                }
                val tvCols = when {
                    safeW >= 1400 -> 5
                    safeW >= 900 -> 4
                    else -> 3
                }
                DeviceUiProfile(
                    formFactor = DeviceFormFactor.ANDROID_TV,
                    recommendedUiMode = AppUiMode.PC,
                    recommendedUiScale = tvScale,
                    overscanPaddingHorizontalDp = 28,
                    overscanPaddingVerticalDp = 18,
                    homeGridColumns = tvCols,
                    maxContentWidthDp = 1480,
                    dialogMaxWidthDp = 560,
                    isDualPaneLayout = true,
                    isTvRemoteMode = true,
                    compactControls = true,
                    isLowRam = isLowRam,
                    effectiveWidthDp = safeW,
                    effectiveHeightDp = safeH
                )
            }

            DeviceFormFactor.DESKTOP -> {
                val desktopScale = when {
                    safeW >= 1600 -> 0.80f
                    safeW >= 1200 -> 0.84f
                    else -> 0.88f
                }
                val desktopCols = when {
                    safeW >= 1440 -> 5
                    safeW >= 1040 -> 4
                    else -> 3
                }
                DeviceUiProfile(
                    formFactor = DeviceFormFactor.DESKTOP,
                    recommendedUiMode = AppUiMode.PC,
                    recommendedUiScale = desktopScale,
                    overscanPaddingHorizontalDp = 12,
                    overscanPaddingVerticalDp = 8,
                    homeGridColumns = desktopCols,
                    maxContentWidthDp = 1440,
                    dialogMaxWidthDp = 540,
                    isDualPaneLayout = true,
                    isTvRemoteMode = false,
                    compactControls = true,
                    isLowRam = isLowRam,
                    effectiveWidthDp = safeW,
                    effectiveHeightDp = safeH
                )
            }

            DeviceFormFactor.TABLET -> {
                val tabletScale = when {
                    safeW >= 1000 -> 0.86f
                    safeW >= 800 -> 0.88f
                    else -> 0.90f
                }
                val tabletCols = when {
                    safeW >= 960 -> 4
                    safeW >= 700 -> 3
                    else -> 2
                }
                DeviceUiProfile(
                    formFactor = DeviceFormFactor.TABLET,
                    recommendedUiMode = if (isLandscape && safeW >= 840) AppUiMode.PC else AppUiMode.MOBILE,
                    recommendedUiScale = tabletScale,
                    overscanPaddingHorizontalDp = 8,
                    overscanPaddingVerticalDp = 4,
                    homeGridColumns = tabletCols,
                    maxContentWidthDp = 1120,
                    dialogMaxWidthDp = 500,
                    isDualPaneLayout = isLandscape || safeW >= 840,
                    isTvRemoteMode = false,
                    compactControls = false,
                    isLowRam = isLowRam,
                    effectiveWidthDp = safeW,
                    effectiveHeightDp = safeH
                )
            }

            DeviceFormFactor.FOLDABLE_DUAL -> {
                val isOuterCover = safeW < 500
                val foldableScale = when {
                    isOuterCover -> 0.86f
                    safeW >= 760 -> 0.88f
                    else -> 0.90f
                }
                val foldableCols = if (isOuterCover) 1 else 2
                DeviceUiProfile(
                    formFactor = DeviceFormFactor.FOLDABLE_DUAL,
                    recommendedUiMode = if (safeW >= 680) AppUiMode.PC else AppUiMode.MOBILE,
                    recommendedUiScale = foldableScale,
                    overscanPaddingHorizontalDp = if (isOuterCover) 0 else 8,
                    overscanPaddingVerticalDp = 0,
                    homeGridColumns = foldableCols,
                    maxContentWidthDp = 980,
                    dialogMaxWidthDp = if (isOuterCover) 400 else 480,
                    isDualPaneLayout = !isOuterCover,
                    isTvRemoteMode = false,
                    compactControls = isOuterCover,
                    isLowRam = isLowRam,
                    effectiveWidthDp = safeW,
                    effectiveHeightDp = safeH
                )
            }

            DeviceFormFactor.MOBILE -> {
                val isCompactPhone = safeW < 360 || (isLandscape && safeH < 420)
                val phoneScale = if (isCompactPhone) 0.86f else 0.94f
                val phoneCols = when {
                    isLandscape && safeW >= 640 -> 3
                    safeW >= 340 -> 2
                    else -> 1
                }
                DeviceUiProfile(
                    formFactor = DeviceFormFactor.MOBILE,
                    recommendedUiMode = AppUiMode.MOBILE,
                    recommendedUiScale = phoneScale,
                    overscanPaddingHorizontalDp = 0,
                    overscanPaddingVerticalDp = 0,
                    homeGridColumns = phoneCols,
                    maxContentWidthDp = 760,
                    dialogMaxWidthDp = 420,
                    isDualPaneLayout = false,
                    isTvRemoteMode = false,
                    compactControls = isCompactPhone,
                    isLowRam = isLowRam,
                    effectiveWidthDp = safeW,
                    effectiveHeightDp = safeH
                )
            }
        }
    }
}
