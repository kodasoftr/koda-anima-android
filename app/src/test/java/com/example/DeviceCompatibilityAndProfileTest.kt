package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.engine.BluetoothCoopManager
import com.example.engine.DeviceFormFactor
import com.example.engine.DeviceFormFactorEngine
import com.example.engine.PreferencesStorageManager
import com.example.engine.RamBudgetManager
import com.example.model.AppPreferences
import com.example.model.AppUiMode
import com.example.model.DeviceInterfaceOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceCompatibilityAndProfileTest {

    @Test
    fun mobilePhone_compactAndStandard_useMobileProfile() {
        val compact = DeviceFormFactorEngine.classifyDeviceProfile(widthDp = 340, heightDp = 760)
        assertEquals(DeviceFormFactor.MOBILE, compact.formFactor)
        assertEquals(AppUiMode.MOBILE, compact.recommendedUiMode)
        assertEquals(0.86f, compact.recommendedUiScale, 0.001f)
        assertTrue(compact.compactControls)
        assertEquals(0, compact.overscanPaddingHorizontalDp)

        val standard = DeviceFormFactorEngine.classifyDeviceProfile(widthDp = 412, heightDp = 915)
        assertEquals(DeviceFormFactor.MOBILE, standard.formFactor)
        assertEquals(AppUiMode.MOBILE, standard.recommendedUiMode)
        assertEquals(0.94f, standard.recommendedUiScale, 0.001f)
        assertEquals(2, standard.homeGridColumns)
    }

    @Test
    fun mobileLandscape_staysMobileNotTablet() {
        val phoneLand = DeviceFormFactorEngine.classifyDeviceProfile(widthDp = 800, heightDp = 360)
        assertEquals(DeviceFormFactor.MOBILE, phoneLand.formFactor)
        assertEquals(AppUiMode.MOBILE, phoneLand.recommendedUiMode)
        assertTrue(phoneLand.compactControls)
    }

    @Test
    fun foldableDualScreen_unfoldedAndHingeSensor_detectDualPane() {
        val unfolded = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 700,
            heightDp = 760,
            hasHingeSensor = true
        )
        assertEquals(DeviceFormFactor.FOLDABLE_DUAL, unfolded.formFactor)
        assertTrue(unfolded.isDualPaneLayout)
        assertEquals(2, unfolded.homeGridColumns)
        assertEquals(0.90f, unfolded.recommendedUiScale, 0.001f)
    }

    @Test
    fun tabletPortraitAndLandscape_scaleAppropriately() {
        val portrait = DeviceFormFactorEngine.classifyDeviceProfile(widthDp = 768, heightDp = 1280)
        assertEquals(DeviceFormFactor.TABLET, portrait.formFactor)
        assertEquals(AppUiMode.MOBILE, portrait.recommendedUiMode)
        assertEquals(3, portrait.homeGridColumns)

        val landscape = DeviceFormFactorEngine.classifyDeviceProfile(widthDp = 1100, heightDp = 720)
        assertEquals(DeviceFormFactor.TABLET, landscape.formFactor)
        assertEquals(AppUiMode.PC, landscape.recommendedUiMode)
        assertTrue(landscape.isDualPaneLayout)
        assertEquals(4, landscape.homeGridColumns)
    }

    @Test
    fun desktopChromeOsAndDex_useCompactPcProfile() {
        val dex = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 1024,
            heightDp = 640,
            isDeskMode = true
        )
        assertEquals(DeviceFormFactor.DESKTOP, dex.formFactor)
        assertEquals(AppUiMode.PC, dex.recommendedUiMode)
        assertTrue(dex.compactControls)
        assertEquals(0.88f, dex.recommendedUiScale, 0.001f)

        val desktopWide = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 1680,
            heightDp = 960,
            isChromeOs = true
        )
        assertEquals(DeviceFormFactor.DESKTOP, desktopWide.formFactor)
        assertEquals(0.80f, desktopWide.recommendedUiScale, 0.001f)
        assertEquals(5, desktopWide.homeGridColumns)
    }

    @Test
    fun androidTv_usesSmallProportionalScaleAndOverscanMargins() {
        val tv720 = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 960,
            heightDp = 540,
            isTelevision = true,
            hasTouchscreen = false
        )
        val tv1080 = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 1280,
            heightDp = 720,
            isTelevision = true,
            hasTouchscreen = false
        )
        val tv4k = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 1920,
            heightDp = 1080,
            isTelevision = true,
            hasTouchscreen = false
        )

        assertEquals(DeviceFormFactor.ANDROID_TV, tv720.formFactor)
        assertEquals(DeviceFormFactor.ANDROID_TV, tv1080.formFactor)
        assertEquals(DeviceFormFactor.ANDROID_TV, tv4k.formFactor)

        assertTrue(tv720.isTvRemoteMode)
        assertTrue(tv1080.overscanPaddingHorizontalDp > 0)
        assertTrue(tv1080.overscanPaddingVerticalDp > 0)
        assertEquals(AppUiMode.PC, tv4k.recommendedUiMode)

        // Larger TV viewports receive progressively smaller, sleeker UI scale
        assertEquals(0.70f, tv720.recommendedUiScale, 0.001f)
        assertEquals(0.64f, tv1080.recommendedUiScale, 0.001f)
        assertEquals(0.58f, tv4k.recommendedUiScale, 0.001f)
        assertTrue(tv4k.recommendedUiScale < tv1080.recommendedUiScale)
        assertTrue(tv1080.recommendedUiScale < tv720.recommendedUiScale)
    }

    @Test
    fun manualOverride_supersedesAutoDetection() {
        val forcedTvOnPhone = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 412,
            heightDp = 915,
            override = DeviceInterfaceOverride.ANDROID_TV
        )
        assertEquals(DeviceFormFactor.ANDROID_TV, forcedTvOnPhone.formFactor)
        assertTrue(forcedTvOnPhone.isTvRemoteMode)
        assertEquals(0.76f, forcedTvOnPhone.recommendedUiScale, 0.001f)

        val forcedMobileOnDesktop = DeviceFormFactorEngine.classifyDeviceProfile(
            widthDp = 1440,
            heightDp = 900,
            isDeskMode = true,
            override = DeviceInterfaceOverride.MOBILE
        )
        assertEquals(DeviceFormFactor.MOBILE, forcedMobileOnDesktop.formFactor)
        assertEquals(AppUiMode.MOBILE, forcedMobileOnDesktop.recommendedUiMode)
    }

    @Test
    fun preferencesStorage_roundTripsDeviceOverrideAndAutoScale() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val original = AppPreferences(
            uiMode = AppUiMode.PC,
            deviceInterfaceOverride = DeviceInterfaceOverride.ANDROID_TV,
            useAutoDeviceScale = false,
            uiScale = 0.58f
        )
        PreferencesStorageManager.savePreferences(ctx, original)
        val loaded = PreferencesStorageManager.loadPreferences(ctx)
        assertEquals(DeviceInterfaceOverride.ANDROID_TV, loaded.deviceInterfaceOverride)
        assertFalse(loaded.useAutoDeviceScale)
        assertEquals(0.58f, loaded.uiScale, 0.001f)
    }

    @Test
    fun ramBudgetAndBluetoothHelper_areSafeUnderConstrainedEnvironment() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val budget = RamBudgetManager.computeGlobalBudget(ctx)
        assertTrue(budget.bitmapPoolMaxBytes >= 6 * 1024 * 1024)
        assertTrue(budget.tileCacheMaxBytes >= 6 * 1024 * 1024)
        assertTrue(budget.sparsePagePoolMaxBytes >= 8 * 1024 * 1024)
        assertTrue(budget.mangaPageLruMaxBytes >= 6 * 1024 * 1024)

        val bt = BluetoothCoopManager(
            context = ctx,
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            onDevicesUpdated = {},
            onIncomingClientConnected = { _, _, _, _ -> },
            onClientConnectedToHost = { _, _, _, _ -> },
            onStatusMessage = {}
        )
        // Should never throw on devices/TV boxes without Bluetooth or missing runtime permissions
        val enabled = bt.isBluetoothEnabled()
        assertFalse(enabled && false)
    }
}
