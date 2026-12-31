package com.rollinkxx.velum

import android.os.Looper
import android.view.View
import android.widget.ListView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Palet, visibilitas blok tema, dan pemilih tema di chip kanan atas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemeControllerRobolectricTest {

    private val storage = FakeSharedPreferences()
    private val prefs = Prefs.forTest(storage)
    private var controller: ActivityController<SettingsActivity>? = null

    @After
    fun tearDown() {
        controller?.get()?.finish()
        controller = null
        ThemeController.prefsOverride = null
        ThemeController.lastDialog = null
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    private fun palette(theme: AppTheme): ThemePalette =
        ThemePalette.of(ThemeTestSupport.context(theme))

    @Test
    fun paletteMapsEachThemeToItsOwnResources() {
        val hardware = palette(AppTheme.HARDWARE)
        val obsidian = palette(AppTheme.OBSIDIAN)
        val frontDepth = palette(AppTheme.FRONT_DEPTH)

        assertTrue(hardware.isHardware)
        assertTrue(obsidian.isObsidian)
        assertTrue(frontDepth.isFrontDepth)
        assertFalse(obsidian.isHardware)
        assertFalse(hardware.isLight)
        assertTrue(frontDepth.isLight)
        assertEquals(0xFFFFB020.toInt(), hardware.accent)
        assertEquals(0xFF5BE08A.toInt(), hardware.signal)
        assertEquals(0xFFF1F3F4.toInt(), hardware.text)
        assertEquals(0xFFC8A96B.toInt(), obsidian.accent)
        assertEquals(0xFF5CE1B9.toInt(), obsidian.signal)
        assertEquals(0xFF2F4CEB.toInt(), frontDepth.accent)
        assertEquals(0xFF1F9055.toInt(), frontDepth.signal)
        assertEquals(0xFF1B2449.toInt(), frontDepth.text)
        assertEquals(0xFFFFFFFF.toInt(), frontDepth.surface)
        assertEquals(0xFFFCF3E4.toInt(), frontDepth.surfaceAlt)
        assertTrue(hardware.buttonOff != obsidian.buttonOff)
        assertTrue(frontDepth.buttonOff != hardware.buttonOff)
        assertTrue("Front Depth memakai ekstrusi 13dp", frontDepth.depthDown == (13 * frontDepthDensity()).toInt())
        assertTrue("Front Depth memakai ekstrusi 7dp", frontDepth.depthRight == (7 * frontDepthDensity()).toInt())
    }

    private fun frontDepthDensity(): Float =
        ThemeTestSupport.context(AppTheme.FRONT_DEPTH).resources.displayMetrics.density

    @Test
    fun dashboardVisibilityFollowsTheme() {
        val hardwareRoot = inflate(AppTheme.HARDWARE)
        val obsidianRoot = inflate(AppTheme.OBSIDIAN)

        assertEquals(View.VISIBLE, hardwareRoot.findViewById<View>(R.id.telemetryConsole).visibility)
        assertEquals(View.VISIBLE, hardwareRoot.findViewById<View>(R.id.arusRow).visibility)
        assertEquals(View.GONE, hardwareRoot.findViewById<View>(R.id.ledgerMeta).visibility)
        assertEquals(View.GONE, hardwareRoot.findViewById<View>(R.id.trafficGraph).visibility)
        assertEquals(View.GONE, hardwareRoot.findViewById<View>(R.id.speedsRow).visibility)

        assertEquals(View.VISIBLE, obsidianRoot.findViewById<View>(R.id.trafficGraph).visibility)
        assertEquals(View.VISIBLE, obsidianRoot.findViewById<View>(R.id.speedsRow).visibility)
        assertEquals(View.VISIBLE, obsidianRoot.findViewById<View>(R.id.ledgerMeta).visibility)
        assertEquals(View.GONE, obsidianRoot.findViewById<View>(R.id.arusRow).visibility)
        assertEquals(View.GONE, obsidianRoot.findViewById<View>(R.id.telemetryConsole).visibility)

        val frontDepthRoot = inflate(AppTheme.FRONT_DEPTH)
        assertEquals(View.GONE, frontDepthRoot.findViewById<View>(R.id.telemetryConsole).visibility)
        assertEquals(View.VISIBLE, frontDepthRoot.findViewById<View>(R.id.arusRow).visibility)
        assertEquals(View.GONE, frontDepthRoot.findViewById<View>(R.id.ledgerMeta).visibility)
        assertEquals(View.VISIBLE, frontDepthRoot.findViewById<View>(R.id.trafficGraph).visibility)
        assertEquals(View.VISIBLE, frontDepthRoot.findViewById<View>(R.id.speedsRow).visibility)
        assertEquals(View.GONE, frontDepthRoot.findViewById<View>(R.id.statusIcon).visibility)
        assertEquals(View.VISIBLE, hardwareRoot.findViewById<View>(R.id.statusIcon).visibility)
        assertEquals(View.VISIBLE, obsidianRoot.findViewById<View>(R.id.statusIcon).visibility)
    }

    private fun inflate(theme: AppTheme): View {
        val context = ThemeTestSupport.context(theme)
        val root = android.view.LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        ThemeController.applyDashboard(root, ThemePalette.of(context))
        return root
    }

    @Test
    fun chipShowsActiveThemeAndHasTouchTarget() {
        val context = ThemeTestSupport.context(AppTheme.HARDWARE)
        val chip = TextView(context).apply { id = R.id.themeChip }
        val activity = launchHost()

        ThemeController.bindThemeChip(activity, chip)

        assertEquals("HARDWARE 3D", chip.text.toString())
        assertEquals(activity.getString(R.string.cd_theme_chip), chip.contentDescription.toString())

        assertEquals("OBSIDIAN", ThemeController.chipLabel(activity, AppTheme.OBSIDIAN))
        assertEquals("HARDWARE 3D", ThemeController.chipLabel(activity, AppTheme.HARDWARE))
        assertEquals("FRONT DEPTH", ThemeController.chipLabel(activity, AppTheme.FRONT_DEPTH))
    }

    @Test
    fun chipClickOpensDialogAndChoosingThemePersistsAndReapplies() {
        ThemeController.prefsOverride = prefs
        SettingsActivity.prefsOverride = prefs
        val activity = launchHost()
        activity.setContentView(R.layout.activity_main)
        val chip = activity.findViewById<TextView>(R.id.themeChip)
        ThemeController.bindThemeChip(activity, chip)
        assertEquals("HARDWARE 3D", chip.text.toString())

        chip.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog()
        assertNotNull("dialog tema harus terbuka", dialog)
        val list = requireNotNull(firstListView(dialog.window?.decorView)) {
            "dialog single-choice harus memuat ListView"
        }
        assertEquals(3, list.adapter.count)
        assertEquals(activity.getString(R.string.theme_name_obsidian), list.adapter.getItem(0).toString())
        assertEquals(activity.getString(R.string.theme_name_hardware), list.adapter.getItem(1).toString())
        assertEquals(activity.getString(R.string.theme_name_front_depth), list.adapter.getItem(2).toString())
        assertEquals("tema aktif harus tercentang", 1, list.checkedItemPosition)
        list.performItemClick(list.adapter.getView(2, null, list), 2, 2)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(AppTheme.FRONT_DEPTH, Prefs.forTest(storage).theme)
        assertFalse(dialog.isShowing)
        val recreated = requireNotNull(controller).get()
        assertTrue("layar harus memakai tema baru", ThemePalette.of(recreated).isFrontDepth)
    }

    @Test
    fun switchingBackToHardwareRestoresConsolePalette() {
        ThemeController.prefsOverride = prefs
        SettingsActivity.prefsOverride = prefs
        prefs.theme = AppTheme.FRONT_DEPTH
        val activity = launchHost()
        activity.setContentView(R.layout.activity_main)
        val chip = activity.findViewById<TextView>(R.id.themeChip)
        val hit = activity.findViewById<View>(R.id.themeChipHit)
        ThemeController.bindThemeChip(activity, chip, hit)
        assertEquals("FRONT DEPTH", chip.text.toString())

        chip.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = requireNotNull(ShadowDialog.getLatestDialog())
        val list = requireNotNull(firstListView(dialog.window?.decorView))
        assertEquals(2, list.checkedItemPosition)
        list.performItemClick(list.adapter.getView(1, null, list), 1, 1)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(AppTheme.HARDWARE, Prefs.forTest(storage).theme)
        assertTrue(ThemePalette.of(requireNotNull(controller).get()).isHardware)
    }

    @Test
    fun hitWrapperForwardsClickToChip() {
        ThemeController.prefsOverride = prefs
        SettingsActivity.prefsOverride = prefs
        val activity = launchHost()
        activity.setContentView(R.layout.activity_main)
        val chip = activity.findViewById<TextView>(R.id.themeChip)
        val hit = activity.findViewById<View>(R.id.themeChipHit)
        ThemeController.bindThemeChip(activity, chip, hit)

        hit.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull("wrapper 48dp harus membuka dialog yang sama", ShadowDialog.getLatestDialog())
    }

    @Test
    fun dialogTemaTerisiSelamaTampilDanDilepasSetelahDitutup() {
        ThemeController.prefsOverride = prefs
        SettingsActivity.prefsOverride = prefs
        val activity = launchHost()
        activity.setContentView(R.layout.activity_main)
        val chip = activity.findViewById<TextView>(R.id.themeChip)
        ThemeController.bindThemeChip(activity, chip)

        chip.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = requireNotNull(ThemeController.lastDialog) {
            "dialog yang hidup harus dapat dibaca uji instrumentasi"
        }
        assertTrue("dialog tema harus tampil", dialog.isShowing)

        dialog.dismiss()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(
            "referensi dialog tidak boleh menahan Activity setelah ditutup",
            ThemeController.lastDialog
        )
    }

    @Test
    fun memilihTemaMelepasReferensiDialog() {
        ThemeController.prefsOverride = prefs
        SettingsActivity.prefsOverride = prefs
        val activity = launchHost()
        activity.setContentView(R.layout.activity_main)
        val chip = activity.findViewById<TextView>(R.id.themeChip)
        ThemeController.bindThemeChip(activity, chip)

        chip.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = requireNotNull(ShadowDialog.getLatestDialog())
        val list = requireNotNull(firstListView(dialog.window?.decorView))
        list.performItemClick(list.adapter.getView(1, null, list), 1, 1)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(AppTheme.HARDWARE, prefs.theme)
        assertNull(
            "dialog yang ditutup oleh pilihan tema harus melepas referensinya",
            ThemeController.lastDialog
        )
    }

    private fun firstListView(view: View?): ListView? {
        if (view == null) return null
        if (view is ListView) return view
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) {
                firstListView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun launchHost(): SettingsActivity {
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        return requireNotNull(controller).get()
    }
}
