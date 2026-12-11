package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.i18n.I18nManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Sururu", appName)
    }

    @Test
    fun `i18n loads all 11 locale catalogs and resolves tags`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val i18n = I18nManager(context)
        val avail = i18n.available()
        assertTrue(avail.containsKey("pt-BR"))
        assertTrue(avail.containsKey("en-US"))
        assertTrue(avail.containsKey("ar"))
        assertEquals(11, avail.size)

        i18n.setLanguage("pt-BR")
        assertFalse(i18n.isRtl)
        assertEquals("Atividades (12)", i18n.t("sidebar.count", mapOf("n" to 12)))
        assertEquals("3,5", i18n.fmtNum(3.5, 1))

        i18n.setLanguage("en-US")
        assertFalse(i18n.isRtl)
        assertEquals("Activities (12)", i18n.t("sidebar.count", mapOf("n" to 12)))
        assertEquals("3.5", i18n.fmtNum(3.5, 1))

        i18n.setLanguage("ar")
        assertTrue(i18n.isRtl)
    }

    @Test
    fun `scientific coach resolves localized insights and references in all 11 languages`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val i18n = I18nManager(context)
        val sample = com.example.analysis.SampleActivityFactory.createSampleRun()

        for (code in i18n.available().keys) {
            i18n.setLanguage(code)
            assertFalse("Missing coach.heading for $code", i18n.t("coach.heading").startsWith("coach."))
            assertFalse("Missing prefs.dynamic_color for $code", i18n.t("prefs.dynamic_color").startsWith("prefs."))

            val report = com.example.analysis.BiomechanicsCoachEngine.analyze(
                activity = sample,
                allActivities = listOf(sample),
                prefs = com.example.data.SururuPrefs(peso = 70.0, altura = 175.0),
                languageCode = i18n.currentCode,
                translator = { k, a -> i18n.t(k, a) }
            )
            assertTrue("Expected insights for $code", report.insights.isNotEmpty())
            for (insight in report.insights) {
                assertFalse("Unresolved key in title for $code: ${insight.title}", insight.title.startsWith("coach."))
                assertFalse("Unresolved key in finding for $code: ${insight.finding}", insight.finding.startsWith("coach."))
                assertFalse("Unresolved key in rec for $code: ${insight.recommendation}", insight.recommendation.startsWith("coach."))
                assertFalse("Unresolved key in mech for $code: ${insight.mechanism}", insight.mechanism.startsWith("coach."))
                for (ref in insight.citations) {
                    assertFalse("Unresolved ref takeaway for $code: ${ref.id}", i18n.t("coach.ref.${ref.id}").startsWith("coach."))
                }
            }
        }
    }

    @Test
    fun `all 11 locales contain keys for sharing scanner coach history comparison shoes pdf and health connect`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val i18n = I18nManager(context)
        val requiredKeys = listOf(
            "pdf.report_title",
            "task.writing_pdf",
            "toast.pdf_saved",
            "share.chooser_title",
            "share.btn",
            "menu.export_pdf",
            "menu.share_pdf",
            "menu.share_fit",
            "menu.share_tcx",
            "menu.share_png",
            "menu.compare",
            "menu.shoes",
            "menu.health_connect",
            "pod.scan_row_title",
            "pod.scan_auto",
            "pod.scan_btn",
            "pod.scan_title",
            "pod.selected_toast",
            "shoes.label",
            "shoes.title",
            "shoes.add_btn",
            "shoes.retire",
            "compare.title",
            "compare.need_two",
            "history.coach_score.label",
            "history.pillar_impact.label",
            "history.pillar_cadence.label",
            "history.pillar_economy.label",
            "history.pillar_fatigue.label",
            "hc.chip",
            "hc.synced_ok",
            "hc.rationale_title",
            "hc.rationale_body",
            "live.record_toggle",
            "live.record_desc",
            "live.recording_status",
            "live.record_empty",
            "live.save_title",
            "live.save_prompt",
            "live.save_fit_desc",
            "live.save_tcx_desc",
            "live.save_discard",
            "prefs.icon",
            "prefs.icon_adaptive",
            "prefs.icon_classic",
            "prefs.icon_tip",
            "prefs.icon_changed"
        )
        for (code in i18n.available().keys) {
            i18n.setLanguage(code)
            for (k in requiredKeys) {
                val resolved = i18n.t(k)
                assertFalse("Missing or unresolved key '$k' for locale '$code'", resolved == k || resolved.isBlank())
            }
        }
    }

    @Test
    fun `shoe config roundtrip and usage stats`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cfg = com.example.data.SururuConfig(context)
        val shoe = com.example.data.ShoeItem(
            id = "shoe_1",
            name = "Pegasus 41",
            brand = "Nike",
            initialKm = 42.5,
            maxKm = 700.0,
            retired = false
        )
        val sample = com.example.analysis.SampleActivityFactory.createSampleRun()
        val actKey = sample.nome
        val prefs = com.example.data.SururuPrefs(
            peso = 70.0,
            shoes = listOf(shoe),
            defaultShoeId = shoe.id,
            activityShoes = mapOf(actKey to shoe.id)
        )
        cfg.save(prefs)
        val loaded = cfg.load()
        assertEquals(1, loaded.shoes.size)
        assertEquals("Pegasus 41", loaded.shoes.first().name)
        assertEquals(42.5, loaded.shoes.first().initialKm, 0.01)
        assertEquals(shoe.id, loaded.defaultShoeId)
        assertEquals(shoe.id, loaded.activityShoes[actKey])

        val stat = com.example.ui.screens.computeShoeUsageStats(
            shoe = shoe,
            acts = listOf(sample),
            prefs = loaded
        )
        assertEquals(1, stat.runCount)
        assertEquals(42.5 + sample.distanciaM / 1000.0, stat.totalKm, 0.01)
    }

    @Test
    fun `history includes coach series and comparison resamples onto 0_100 percent axis`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val i18n = I18nManager(context)
        i18n.setLanguage("pt-BR")
        val a1 = com.example.analysis.SampleActivityFactory.createSampleRun()
        val a2 = a1.copy(inicioLocalSec = a1.inicioLocalSec + 86_400L)
        val (_, histSeries) = com.example.ui.charts.ChartCatalog.buildHistorySeries(
            listOf(a1, a2),
            com.example.data.SururuPrefs(peso = 70.0, altura = 175.0),
            i18n
        )
        assertTrue(histSeries.containsKey("coach_score"))
        assertTrue(histSeries.containsKey("pillar_impact"))
        assertTrue(histSeries.containsKey("pillar_cadence"))
        assertTrue(histSeries.containsKey("pillar_economy"))
        assertTrue(histSeries.containsKey("pillar_fatigue"))
        assertEquals(2, histSeries["coach_score"]!!.y.size)
        assertTrue(histSeries["coach_score"]!!.y.all { !it.isNaN() && it in 0.0..100.0 })

        val (pctAxis, cmpPair) = com.example.ui.charts.ChartCatalog.buildComparisonPair(a1, a2, "cad", i18n)
        assertEquals(60, pctAxis.size)
        assertEquals(0.0, pctAxis.first(), 0.01)
        assertEquals(100.0, pctAxis.last(), 0.01)
        assertEquals(2, cmpPair.size)
        assertEquals("cmp_a", cmpPair[0].key)
        assertEquals("cmp_b", cmpPair[1].key)
    }

    @Test
    fun `activity report bitmap renders cleanly for sharing and pdf embedding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val i18n = I18nManager(context)
        i18n.setLanguage("en-US")
        val sample = com.example.analysis.SampleActivityFactory.createSampleRun()
        val bmp = com.example.analysis.ActivityReportRenderer.renderPngBitmap(
            a = sample,
            tl = { k, a -> i18n.t(k, a) },
            fmtNum = { v, d -> i18n.fmtNum(v, d) },
            fmtInt = { v -> i18n.fmtInt(v) },
            fmtDatetime = { ts -> i18n.fmtDatetime(ts) }
        )
        assertTrue(bmp.width >= 1000)
        assertTrue(bmp.height >= 1000)
        val baos = java.io.ByteArrayOutputStream()
        assertTrue(bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, baos))
        bmp.recycle()
        assertTrue(baos.size() > 1000)
    }

    @Test
    fun `launcher icon preference defaults to adaptive and switches activity aliases`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cfg = com.example.data.SururuConfig(context)
        assertEquals(com.example.ui.AppIconManager.ICON_ADAPTIVE, com.example.data.SururuPrefs().icone)

        cfg.save(com.example.data.SururuPrefs(icone = com.example.ui.AppIconManager.ICON_CLASSIC))
        assertEquals(com.example.ui.AppIconManager.ICON_CLASSIC, cfg.load().icone)

        val pm = context.packageManager
        val adaptiveComp = android.content.ComponentName(context.packageName, com.example.ui.AppIconManager.ALIAS_ADAPTIVE)
        val classicComp = android.content.ComponentName(context.packageName, com.example.ui.AppIconManager.ALIAS_CLASSIC)

        // Default is adaptive, so applying adaptive initially is a no-op
        assertFalse(com.example.ui.AppIconManager.apply(context, com.example.ui.AppIconManager.ICON_ADAPTIVE))

        // Switch to classic
        assertTrue(com.example.ui.AppIconManager.apply(context, com.example.ui.AppIconManager.ICON_CLASSIC))
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(classicComp)
        )
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(adaptiveComp)
        )

        // Re-applying classic is a no-op
        assertFalse(com.example.ui.AppIconManager.apply(context, com.example.ui.AppIconManager.ICON_CLASSIC))

        // Switch back to adaptive
        assertTrue(com.example.ui.AppIconManager.apply(context, com.example.ui.AppIconManager.ICON_ADAPTIVE))
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(adaptiveComp)
        )
        assertEquals(
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(classicComp)
        )
    }
}
