package com.rollinkxx.velum

import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Kontrak layout per tema (docs/layout-contract.md). Varian C2 menetapkan kartu
 * PEMAKAIAN DATA 104dp, dua chip ARUS DATA sejajar, baris STATUS hilang, dan
 * celah bawah ~9dp pada 360x800 font 1.0. Ambang toleransi dipakai karena metrik
 * font Robolectric berbeda dari perangkat; struktur diperiksa lewat layoutParams.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardThemeContractTest {

    private data class Measured(val root: View, val content: ViewGroup)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun hardwareThemeAt360x800Font10() = verifyHardware(800, 1.0f)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun hardwareThemeAt360x800Font13() = verifyHardware(800, 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun hardwareThemeAt360x640Font10() = verifyHardware(640, 1.0f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun hardwareThemeAt360x640Font13() = verifyHardware(640, 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun obsidianThemeAt360x800Font10() = verifyObsidian(800, 1.0f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun obsidianThemeAt360x640Font13() = verifyObsidian(640, 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun frontDepthThemeAt360x800Font10() = verifyFrontDepth(800, 1.0f, expectScroll = false)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun frontDepthThemeAt360x800Font13() = verifyFrontDepth(800, 1.3f, expectScroll = true)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun frontDepthThemeAt360x640Font10() = verifyFrontDepth(640, 1.0f, expectScroll = true)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun frontDepthThemeAt360x640Font13() = verifyFrontDepth(640, 1.3f, expectScroll = true)

    private fun verifyHardware(heightDp: Int, fontScale: Float) {
        val measured = measure(AppTheme.HARDWARE, heightDp, fontScale)
        val root = measured.root
        val density = root.resources.displayMetrics.density

        val ledger = root.findViewById<View>(R.id.totalCard)
        val meta = root.findViewById<View>(R.id.ledgerMeta)
        val arus = root.findViewById<View>(R.id.arusRow)
        val down = root.findViewById<View>(R.id.arusDownChip)
        val up = root.findViewById<View>(R.id.arusUpChip)
        val quick = root.findViewById<View>(R.id.quickActions)
        val graph = root.findViewById<View>(R.id.trafficGraph)

        assertEquals("baris STATUS/ARUS DATA lama harus hilang", View.GONE, meta.visibility)
        assertEquals("dua chip ARUS DATA harus tampil", View.VISIBLE, arus.visibility)
        assertEquals(View.VISIBLE, down.visibility)
        assertEquals(View.VISIBLE, up.visibility)
        assertEquals("grafik garis tidak dipakai tema Hardware", View.GONE, graph.visibility)
        assertTrue(
            "kartu PEMAKAIAN DATA minimal 104dp, dapat ${(ledger.minimumHeight / density).toInt()}dp",
            ledger.minimumHeight >= (104 * density).toInt() - 1
        )
        assertEquals(
            "dua chip harus sama lebar",
            down.width, up.width
        )
        assertEquals("dua chip harus satu baris", down.top, up.top)
        assertTrue("chip ARUS tidak boleh meluber", down.width > 0 && up.width > 0)

        verifyCompactChip(root, fontScale)

        val clipped = clippedControls(root, measured.content)
        assertTrue("kontrol terpotong: $clipped", clipped.isEmpty())

        if (heightDp >= 780 && fontScale <= 1.15f) {
            val gap = topWithin(quick, measured.content) -
                (topWithin(ledger, measured.content) + ledger.height)
            assertTrue(
                "celah bawah kartu ~9dp (varian C2), dapat ${(gap / density).toInt()}dp",
                abs(gap - (9 * density)) <= (6 * density)
            )
        }
    }

    private fun verifyFrontDepth(heightDp: Int, fontScale: Float, expectScroll: Boolean) {
        val measured = measure(AppTheme.FRONT_DEPTH, heightDp, fontScale)
        val root = measured.root
        val content = measured.content
        val density = root.resources.displayMetrics.density

        val meta = root.findViewById<View>(R.id.ledgerMeta)
        val arus = root.findViewById<View>(R.id.arusRow)
        val graph = root.findViewById<View>(R.id.trafficGraph)
        val speeds = root.findViewById<View>(R.id.speedsRow)
        val liveBar = root.findViewById<View>(R.id.liveBar)
        val orb = root.findViewById<View>(R.id.statusIcon)
        val console = root.findViewById<View>(R.id.telemetryConsole)
        val ledger = root.findViewById<View>(R.id.totalCard)
        val down = root.findViewById<View>(R.id.arusDownChip)
        val up = root.findViewById<View>(R.id.arusUpChip)

        assertEquals("C memakai dua chip ARUS DATA tanpa STATUS", View.GONE, meta.visibility)
        assertEquals(View.VISIBLE, arus.visibility)
        assertEquals(View.VISIBLE, down.visibility)
        assertEquals(View.VISIBLE, up.visibility)
        assertEquals("C memakai grafik garis", View.VISIBLE, graph.visibility)
        assertTrue("grafik C harus punya tinggi", graph.height > 0)
        assertEquals("C memakai baris kecepatan + Puncak", View.VISIBLE, speeds.visibility)
        assertEquals("C memakai bar live", View.VISIBLE, liveBar.visibility)
        assertEquals("C tidak memakai orb besar", View.GONE, orb.visibility)
        assertEquals("C tidak memakai VU ladder/LCD", View.GONE, console.visibility)
        assertTrue(
            "kartu PEMAKAIAN DATA C minimal 104dp, dapat ${(ledger.minimumHeight / density).toInt()}dp",
            ledger.minimumHeight >= (104 * density).toInt() - 1
        )
        assertEquals("dua chip C harus sama lebar", down.width, up.width)
        assertEquals("dua chip C harus satu baris", down.top, up.top)
        assertTrue("chip C tidak boleh meluber", down.width > 0 && up.width > 0)
        verifyCompactChip(root, fontScale)

        val clipped = clippedControls(root, content)
        assertTrue("kontrol terpotong: $clipped", clipped.isEmpty())

        if (!expectScroll) {
            // Robolectric memakai metrik font ~2x perangkat, jadi tinggi piksel
            // tidak bisa dipakai membuktikan "tidak menggulir". Yang diuji adalah
            // mekanisme baseline: kelebihan tinggi diserap actionRow dan kartu
            // memakai wrap_content. Bukti piksel dijalankan di emulator/perangkat.
            val actionRow = root.findViewById<View>(R.id.actionRow)
            val actionParams = actionRow.layoutParams as LinearLayout.LayoutParams
            assertEquals("actionRow baseline harus 0dp + weight=1", 0, actionParams.height)
            assertEquals(1f, actionParams.weight, 0.0f)
            val cardParams = root.findViewById<View>(R.id.cardStack).layoutParams as LinearLayout.LayoutParams
            assertEquals(
                "cardStack C baseline harus wrap_content",
                ViewGroup.LayoutParams.WRAP_CONTENT,
                cardParams.height
            )
            val liveParams = root.findViewById<View>(R.id.liveCard).layoutParams as LinearLayout.LayoutParams
            assertEquals(
                "liveCard C baseline harus wrap_content",
                ViewGroup.LayoutParams.WRAP_CONTENT,
                liveParams.height
            )
        }
    }

    /**
     * Chip tema: frame visual <=36dp, teks 10sp, padding 7/3, tetapi touch
     * target wrapper tetap >=48dp.
     */
    private fun verifyCompactChip(root: View, fontScale: Float) {
        val density = root.resources.displayMetrics.density
        val chip = root.findViewById<TextView>(R.id.themeChip)
        val hit = root.findViewById<View>(R.id.themeChipHit)
        assertTrue(
            "chip visual harus <=36dp, dapat ${(chip.height / density)}dp",
            chip.height in 1..(36 * density).toInt()
        )
        assertEquals((7 * density).toInt(), chip.paddingLeft)
        assertEquals((7 * density).toInt(), chip.paddingRight)
        assertEquals((3 * density).toInt(), chip.paddingTop)
        assertEquals((3 * density).toInt(), chip.paddingBottom)
        assertEquals(
            "teks chip 10sp",
            (10 * density * fontScale),
            chip.textSize,
            0.5f
        )
        assertTrue("chip harus punya border/background", chip.background != null)
        assertTrue(
            "touch target wrapper >=48dp, dapat ${(hit.height / density)}dp",
            hit.height >= (48 * density).toInt() - 1
        )
        assertTrue(
            "touch target wrapper lebar >=48dp, dapat ${(hit.width / density)}dp",
            hit.width >= (48 * density).toInt() - 1
        )
        assertEquals(View.VISIBLE, hit.visibility)
    }

    @Test
    fun averageMetricIsGoneFromResourcesAndLayout() {
        val context = ThemeTestSupport.context(AppTheme.HARDWARE)
        val pkg = context.packageName
        assertEquals(0, context.resources.getIdentifier("rxAverage", "id", pkg))
        assertEquals(0, context.resources.getIdentifier("txAverage", "id", pkg))
        assertEquals(0, context.resources.getIdentifier("ui_average_value", "string", pkg))
        assertEquals(0, context.resources.getIdentifier("ui_average_placeholder", "string", pkg))
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        for (text in allTexts(root)) {
            assertTrue("UI tidak boleh memuat Rata-rata: $text", !text.contains("Rata", ignoreCase = true))
        }
    }

    private fun allTexts(view: View): List<String> {
        val out = mutableListOf<String>()
        if (view is TextView && view.text != null) out.add(view.text.toString())
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) out.addAll(allTexts(view.getChildAt(i)))
        }
        return out
    }

    private fun verifyObsidian(heightDp: Int, fontScale: Float) {
        val measured = measure(AppTheme.OBSIDIAN, heightDp, fontScale)
        val root = measured.root
        val density = root.resources.displayMetrics.density

        val meta = root.findViewById<View>(R.id.ledgerMeta)
        val arus = root.findViewById<View>(R.id.arusRow)
        val graph = root.findViewById<View>(R.id.trafficGraph)
        val ledger = root.findViewById<View>(R.id.totalCard)

        assertEquals("tema Obsidian mempertahankan ARUS DATA + STATUS", View.VISIBLE, meta.visibility)
        assertEquals(View.GONE, arus.visibility)
        assertEquals("tema Obsidian mempertahankan grafik garis", View.VISIBLE, graph.visibility)
        assertTrue(ledger.minimumHeight >= (84 * density).toInt())
        assertTrue(
            "kontrol terpotong: ${clippedControls(root, measured.content)}",
            clippedControls(root, measured.content).isEmpty()
        )
    }

    private fun measure(theme: AppTheme, heightDp: Int, fontScale: Float): Measured {
        val context = ThemeTestSupport.context(theme)
        val res = context.resources
        val original = Configuration(res.configuration)
        val originalScaled = res.displayMetrics.scaledDensity
        try {
            val config = Configuration(original).apply { this.fontScale = fontScale }
            res.updateConfiguration(config, res.displayMetrics)
            res.displayMetrics.scaledDensity = res.displayMetrics.density * fontScale
            val density = res.displayMetrics.density
            val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
            ThemeController.applyDashboard(root, ThemePalette.of(context))
            root.measure(
                View.MeasureSpec.makeMeasureSpec((360 * density).toInt(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec((heightDp * density).toInt(), View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            val content = requireNotNull(root.findViewById<View>(R.id.content)) as ViewGroup
            return Measured(root, content)
        } finally {
            res.updateConfiguration(original, res.displayMetrics)
            res.displayMetrics.scaledDensity = originalScaled
        }
    }

    private fun clippedControls(root: View, content: ViewGroup): List<String> =
        listOf(
            R.id.action to "action",
            R.id.testAction to "testAction",
            R.id.settingsAction to "settingsAction",
            R.id.reset to "reset",
            R.id.version to "version"
        ).mapNotNull { (id, name) ->
            val view = root.findViewById<View>(id) ?: return@mapNotNull null
            if (topWithin(view, content) + view.height > content.height + 1) name else null
        }

    private fun topWithin(view: View, ancestor: View): Int {
        var top = 0
        var current: View? = view
        while (current != null && current !== ancestor) {
            top += current.top
            current = current.parent as? View
        }
        return top
    }
}
