package com.rollinkxx.velum

import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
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

        verifyCompactChip(root, fontScale, AppTheme.HARDWARE)

        val clipped = clippedControls(root, measured.content)
        assertTrue("kontrol terpotong: $clipped", clipped.isEmpty())

        verifyPowerOrder(root, measured.content, density)

        if (heightDp >= 780 && fontScale <= 1.15f) {
            verifyBaselineFill(root, measured.content, AppTheme.HARDWARE)
            verifyActionCompact(root, density)
            verifyNoLargeGaps(root, measured.content, density)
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
        verifyCompactChip(root, fontScale, AppTheme.FRONT_DEPTH)

        val clipped = clippedControls(root, content)
        assertTrue("kontrol terpotong: $clipped", clipped.isEmpty())

        verifyPowerOrder(root, content, density)

        if (!expectScroll) {
            verifyBaselineFill(root, content, AppTheme.FRONT_DEPTH)
            verifyActionCompact(root, density)
            verifyNoLargeGaps(root, content, density)
        }
    }

    /** Baseline: kartu mengisi layar, aksi tetap kompak, grafik/console mengisi kartu. */
    private fun verifyBaselineFill(root: View, content: ViewGroup, theme: AppTheme) {
        val actionParams = root.findViewById<View>(R.id.actionRow).layoutParams as LinearLayout.LayoutParams
        assertEquals("actionRow $theme harus wrap_content", ViewGroup.LayoutParams.WRAP_CONTENT, actionParams.height)
        assertEquals("actionRow $theme tidak boleh weight", 0f, actionParams.weight, 0.0f)
        val cardParams = root.findViewById<View>(R.id.cardStack).layoutParams as LinearLayout.LayoutParams
        assertEquals("cardStack $theme harus 0dp", 0, cardParams.height)
        assertEquals("cardStack $theme harus weight=1", 1f, cardParams.weight, 0.0f)
        val liveParams = root.findViewById<View>(R.id.liveCard).layoutParams as LinearLayout.LayoutParams
        assertEquals("liveCard $theme harus 0dp", 0, liveParams.height)
        assertEquals("liveCard $theme harus weight=1", 1f, liveParams.weight, 0.0f)
        val graphParams = root.findViewById<View>(R.id.trafficGraph).layoutParams as LinearLayout.LayoutParams
        when (theme) {
            AppTheme.HARDWARE -> {
                assertEquals("grafik Hardware 60dp", 60 * root.resources.displayMetrics.density, graphParams.height.toFloat(), 1f)
                val console = root.findViewById<View>(R.id.telemetryConsole)
                    .layoutParams as LinearLayout.LayoutParams
                assertEquals("console Hardware 0dp", 0, console.height)
                assertEquals("console Hardware weight=1", 1f, console.weight, 0.0f)
            }
            else -> {
                assertEquals("grafik $theme 0dp", 0, graphParams.height)
                assertEquals("grafik $theme weight=1", 1f, graphParams.weight, 0.0f)
            }
        }
        assertTrue("kartu harus terlihat", content.height > 0)
    }

    private fun verifyActionCompact(root: View, density: Float) {
        val row = root.findViewById<View>(R.id.actionRow)
        val button = root.findViewById<View>(R.id.action)
        // Batas mengikuti velumActionMin (56/60/58dp) + margin 4dp; clamp kompak tetap 52dp.
        assertTrue(
            "baris aksi harus kompak <=64dp, dapat ${(row.height / density)}dp",
            row.height <= (64 * density).toInt()
        )
        assertTrue(
            "tombol Putuskan harus kompak <=64dp, dapat ${(button.height / density)}dp",
            button.height <= (64 * density).toInt()
        )
    }

    /**
     * Urutan wajib semua tema: kartu data -> tombol Putuskan (full width) ->
     * Uji koneksi/Pengaturan. Tombol power tidak boleh mengambang atau di atas kartu.
     */
    private fun verifyPowerOrder(root: View, content: ViewGroup, density: Float) {
        val card = root.findViewById<View>(R.id.cardStack)
        val action = root.findViewById<View>(R.id.actionRow)
        val button = root.findViewById<View>(R.id.action)
        val quick = root.findViewById<View>(R.id.quickActions)
        val actionTop = topWithin(action, content)
        val cardBottom = topWithin(card, content) + card.height
        val quickTop = topWithin(quick, content)
        assertTrue(
            "tombol power harus setelah kartu data, actionTop=${(actionTop / density).toInt()}dp cardBottom=${(cardBottom / density).toInt()}dp",
            actionTop >= cardBottom - 1
        )
        assertTrue(
            "quick actions harus tepat setelah tombol power, actionBottom=${((actionTop + action.height) / density).toInt()}dp quickTop=${(quickTop / density).toInt()}dp",
            quickTop >= actionTop + action.height - 1
        )
        assertEquals("tombol Putuskan harus full width", action.width, button.width)
    }

    /** Tidak ada celah >12dp antar blok utama pada 360x800 font 1.0. */
    private fun verifyNoLargeGaps(root: View, content: ViewGroup, density: Float) {
        val blocks = listOf(
            R.id.cardStack to "cardStack",
            R.id.actionRow to "actionRow",
            R.id.quickActions to "quickActions",
            R.id.reset to "reset"
        )
        for (index in 0 until blocks.size - 1) {
            val (firstId, firstName) = blocks[index]
            val (secondId, secondName) = blocks[index + 1]
            val first = root.findViewById<View>(firstId)
            val second = root.findViewById<View>(secondId)
            val gap = topWithin(second, content) - (topWithin(first, content) + first.height)
            assertTrue(
                "celah $firstName->$secondName harus <=12dp, dapat ${(gap / density).toInt()}dp",
                gap <= (12 * density).toInt() + 1
            )
        }
    }

    /**
     * Chip tema: frame visual <=32dp, teks 10sp, padding 5/2, tetapi touch
     * target wrapper tetap >=48dp. Label harus satu baris dan tidak terpotong.
     */
    private fun verifyCompactChip(root: View, fontScale: Float, theme: AppTheme) {
        val density = root.resources.displayMetrics.density
        val chip = root.findViewById<TextView>(R.id.themeChip)
        val hit = root.findViewById<View>(R.id.themeChipHit)
        assertTrue(
            "chip visual harus <=32dp, dapat ${(chip.height / density)}dp",
            chip.height in 1..(32 * density).toInt()
        )
        assertEquals((5 * density).toInt(), chip.paddingLeft)
        assertEquals((5 * density).toInt(), chip.paddingRight)
        assertEquals((2 * density).toInt(), chip.paddingTop)
        assertEquals((2 * density).toInt(), chip.paddingBottom)
        assertEquals(ThemeController.chipLabel(root.context, theme), chip.text.toString())
        assertEquals("label chip harus satu baris", 1, chip.lineCount)
        assertEquals("label chip tidak boleh ellipsis", 0, chip.layout.getEllipsisCount(0))
        val textWidth = chip.layout.getLineWidth(0)
        val available = (chip.width - chip.compoundPaddingLeft - chip.compoundPaddingRight).toFloat()
        assertTrue(
            "label chip terpotong: teks=${textWidth}dp tersedia=${available}dp",
            textWidth <= available + 1f
        )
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
        verifyCompactChip(root, fontScale, AppTheme.OBSIDIAN)
        assertTrue(
            "kontrol terpotong: ${clippedControls(root, measured.content)}",
            clippedControls(root, measured.content).isEmpty()
        )
        verifyPowerOrder(root, measured.content, density)

        if (heightDp >= 780 && fontScale <= 1.15f) {
            verifyBaselineFill(root, measured.content, AppTheme.OBSIDIAN)
            verifyActionCompact(root, density)
            verifyNoLargeGaps(root, measured.content, density)
        }
    }

    @Test
    fun softShadowHostsCoverAllThemesAndDisablePlatformFallback() {
        val shadowTargets = listOf(
            R.id.liveCard, R.id.totalCard, R.id.action, R.id.testAction,
            R.id.settingsAction, R.id.reset, R.id.arusDownChip, R.id.arusUpChip,
            R.id.rxLcdFrame, R.id.txLcdFrame, R.id.statePill, R.id.themeChip,
            R.id.endpointChip, R.id.statusIcon
        )
        for (theme in AppTheme.entries) {
            val context = ThemeTestSupport.context(theme)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
            assertTrue(
                "content $theme harus ShadowLinearLayout",
                root.findViewById<View>(R.id.content) is ShadowLinearLayout
            )
            assertTrue(
                "liveCard $theme harus ShadowLinearLayout",
                root.findViewById<View>(R.id.liveCard) is ShadowLinearLayout
            )
            ThemeController.applyDashboard(root, ThemePalette.of(context))
            for (id in shadowTargets) {
                val view = root.findViewById<View>(id) ?: continue
                assertEquals(
                    "bayangan platform untuk ${context.resources.getResourceEntryName(id)} ($theme) harus 0",
                    0f,
                    view.elevation,
                    0.01f
                )
            }
        }
    }

    @Test
    fun powerActionFollowsDataCardBeforeQuickActionsForAllThemes() {
        for (theme in AppTheme.entries) {
            val context = ThemeTestSupport.context(theme)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
            val content = requireNotNull(root.findViewById<View>(R.id.content)) as ViewGroup
            val card = content.indexOfChild(root.findViewById(R.id.cardStack))
            val action = content.indexOfChild(root.findViewById(R.id.actionRow))
            val quick = content.indexOfChild(root.findViewById(R.id.quickActions))
            val reset = content.indexOfChild(root.findViewById(R.id.reset))
            assertTrue("kartu $theme harus sebelum tombol power", card in 0 until action)
            assertTrue("tombol power $theme harus sebelum quick actions", action in 0 until quick)
            assertTrue("quick actions $theme harus sebelum reset", quick in 0 until reset)
        }
    }

    @Test
    fun extrudedControlsCompensateDepthInsets() {
        for (theme in AppTheme.entries) {
            val context = ThemeTestSupport.context(theme)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
            val before = listOf(R.id.action, R.id.testAction, R.id.settingsAction, R.id.reset)
                .associateWith { id ->
                    val view = root.findViewById<View>(id)
                    view.paddingRight to view.paddingBottom
                }
            val arusBefore = listOf(R.id.arusDownChip, R.id.arusUpChip).associateWith { id ->
                val view = root.findViewById<View>(id)
                view.paddingRight to view.paddingBottom
            }
            ThemeController.applyDashboard(root, ThemePalette.of(context))

            val actionInset = inset(context, R.attr.velumActionInsetRight, R.attr.velumActionInsetBottom)
            val action = root.findViewById<View>(R.id.action)
            assertEquals("action paddingEnd $theme", before.getValue(R.id.action).first + actionInset.first, action.paddingRight)
            assertEquals("action paddingBottom $theme", before.getValue(R.id.action).second + actionInset.second, action.paddingBottom)

            val quickInset = inset(context, R.attr.velumQuickInsetRight, R.attr.velumQuickInsetBottom)
            for (id in listOf(R.id.testAction, R.id.settingsAction)) {
                val view = root.findViewById<View>(id)
                assertEquals("quick $id paddingEnd $theme", before.getValue(id).first + quickInset.first, view.paddingRight)
                assertEquals("quick $id paddingBottom $theme", before.getValue(id).second + quickInset.second, view.paddingBottom)
            }

            val resetInset = inset(context, R.attr.velumResetInsetRight, R.attr.velumResetInsetBottom)
            val reset = root.findViewById<View>(R.id.reset)
            assertEquals("reset paddingEnd $theme", before.getValue(R.id.reset).first + resetInset.first, reset.paddingRight)
            assertEquals("reset paddingBottom $theme", before.getValue(R.id.reset).second + resetInset.second, reset.paddingBottom)

            val arusInset = inset(context, R.attr.velumArusInsetRight, R.attr.velumArusInsetBottom)
            for (id in listOf(R.id.arusDownChip, R.id.arusUpChip)) {
                val view = root.findViewById<View>(id)
                assertEquals("arus $id paddingEnd $theme", arusBefore.getValue(id).first + arusInset.first, view.paddingRight)
                assertEquals("arus $id paddingBottom $theme", arusBefore.getValue(id).second + arusInset.second, view.paddingBottom)
            }
        }
    }

    @Test
    fun centeredLabelsKeepCenterGravity() {
        for (theme in AppTheme.entries) {
            val context = ThemeTestSupport.context(theme)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
            ThemeController.applyDashboard(root, ThemePalette.of(context))
            val center = android.view.Gravity.CENTER
            for (id in listOf(R.id.action, R.id.testAction, R.id.settingsAction, R.id.reset)) {
                val view = root.findViewById<TextView>(id)
                assertTrue("$id harus center", view.gravity and center == center)
            }
            assertEquals(center, root.findViewById<TextView>(R.id.message).gravity)
            assertEquals(center, root.findViewById<TextView>(R.id.statePill).gravity)
            val statusRow = root.findViewById<View>(R.id.status).parent as ViewGroup
            assertEquals("status harus center", center, (statusRow as LinearLayout).gravity)
            val footer = root.findViewById<View>(R.id.version).parent as LinearLayout
            assertEquals("footer harus center", center, footer.gravity)
        }
    }

    private fun inset(context: android.content.Context, rightAttr: Int, bottomAttr: Int): Pair<Int, Int> {
        fun resolve(attr: Int): Int {
            val value = android.util.TypedValue()
            context.theme.resolveAttribute(attr, value, true)
            return android.util.TypedValue.complexToDimensionPixelSize(value.data, context.resources.displayMetrics)
        }
        return resolve(rightAttr) to resolve(bottomAttr)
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
