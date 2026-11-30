package com.kasbokar.radar

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kasbokar.radar.backup.SecretBox
import com.kasbokar.radar.data.*
import com.kasbokar.radar.research.ResearchDeps
import com.kasbokar.radar.research.ResearchRequestBuilder
import com.kasbokar.radar.ui.RadarViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * RADAR Research screens rendered on the JVM (emulator cannot run on this box). All data below is SYNTHETIC
 * (example.com / example.org links, clearly fake text) and exists only inside this test. Enabled with -Dradar.shots=<dir>.
 */
abstract class ResearchShotsBase(private val size: String) {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val outDir: String? = System.getProperty("radar.shots")

    @OptIn(ExperimentalEncodingApi::class)
    class FakeBox : SecretBox {
        override fun seal(plain: ByteArray) = Base64.encode(plain)
        override fun open(sealed: String) = Base64.decode(sealed)
    }
    companion object { init { ResearchDeps.boxFactory = { FakeBox() } } }

    private fun settle(ms: Long = 1500) {
        repeat((ms / 100).toInt()) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(100) }
    }

    private fun shot(name: String) {
        settle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread {
            val c = Canvas(bmp); v.draw(c)
            val d = ShadowDialog.getLatestDialog()
            if (d != null && d.isShowing) {
                c.drawColor(0x99000000.toInt())
                val dv = d.window!!.decorView
                if (dv.width == 0) { dv.measure(android.view.View.MeasureSpec.makeMeasureSpec(v.width, android.view.View.MeasureSpec.AT_MOST), android.view.View.MeasureSpec.makeMeasureSpec(v.height, android.view.View.MeasureSpec.AT_MOST)); dv.layout(0, 0, dv.measuredWidth, dv.measuredHeight) }
                c.save(); c.translate(((v.width - dv.width) / 2f), ((v.height - dv.height) / 2f)); dv.draw(c); c.restore()
            }
        }
        File(outDir!!).mkdirs()
        File(outDir, "$name-$size.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun click(text: String, exact: Boolean = false) { println("STEP click $text"); rule.onAllNodesWithText(text, substring = !exact).onFirst().performClick(); settle() }
    private fun tab(label: String) { println("STEP tab $label"); rule.onAllNodesWithText(label).onLast().performClick(); settle() }
    private fun scrollTo(text: String) { runCatching { rule.onAllNodesWithText(text, substring = true).onFirst().performScrollTo() }; settle(600) }
    private fun scrollIndex(i: Int) { runCatching { rule.onAllNodesWithTag("screenList").onFirst().performScrollToIndex(i) }; settle(800) }
    private fun pair(vm: RadarViewModel) { vm.researchTokens.set("rr1.eyJ2IjoxLCJzeW50aGV0aWMiOnRydWV9AAAAAA.c3ludGhldGljLXNpZ25hdHVyZS0wMDAwMDA"); vm.researchPaired.value = true }
    private fun unpair(vm: RadarViewModel) { vm.researchTokens.clear(); vm.researchPaired.value = false }
    private fun closeDialog() { println("STEP closeDialog"); rule.runOnUiThread { ShadowDialog.getLatestDialog()?.onBackPressed() }; settle() }
    private fun back() { rule.activity.onBackPressedDispatcher.onBackPressed(); settle() }

    private suspend fun seed(app: RadarApp) {
        app.repo.loadDemo()
        val p = app.repo.dao.allProjects().first { it.name.contains("آرایشگاه") }
        val rid = app.repo.dao.insertResearch(ResearchRun(
            projectId = p.id, type = "initial", status = ResearchStatus.DONE, sourceCount = 4, finishedAt = System.currentTimeMillis(),
            summary = "نمونهٔ آزمایشی: برای این پروژه، شروع با یک نسخهٔ ساده و تست با چند مشتری واقعی پیشنهاد می‌شود. (دادهٔ ساختگی برای عکس صفحه)",
            pathJson = ResearchRequestBuilder.encodeList(listOf("فهرست کردن نیاز ۵ آرایشگاه", "ساخت نسخهٔ ساده با رزرو و یادآوری", "تست دو هفته‌ای و جمع‌کردن بازخورد")),
            warningsJson = ResearchRequestBuilder.encodeList(listOf("این داده‌ها ساختگی‌اند و فقط برای نمایش ظاهر صفحه است.")),
            queriesJson = ResearchRequestBuilder.encodeList(listOf("salon booking app mvp", "اپ نوبت دهی آرایشگاه")),
        ))
        app.repo.dao.insertSources(listOf(
            ResearchSource(researchId = rid, projectId = p.id, ref = "S1", url = "https://example.com/booking-mvp-guide", title = "راهنمای نمونه: ساخت MVP رزرو", sourceType = "article", lang = "fa", date = "2026-05-01", category = "learning", relevance = 92, takeaway = "قدم‌های ساخت نسخهٔ اول را مرحله‌به‌مرحله توضیح می‌دهد.", why = "مستقیماً به مرحلهٔ فعلی پروژه مربوط است.", howToUse = "برای چک‌لیست نسخهٔ آزمایشی."),
            ResearchSource(researchId = rid, projectId = p.id, ref = "S2", url = "https://example.org/open-source-scheduler", title = "Example open-source scheduler", sourceType = "github", lang = "en", category = "github", relevance = 81, takeaway = "نمونهٔ کد باز برای تقویم و نوبت.", howToUse = "الگو گرفتن از ساختار داده."),
            ResearchSource(researchId = rid, projectId = p.id, ref = "S3", url = "https://example.net/forum/salon-owners", title = "تجربهٔ نمونهٔ صاحبان سالن", sourceType = "forum", lang = "fa", category = "experience", relevance = 74, takeaway = "مشکل اصلی، لغو نوبت در لحظهٔ آخر است.", favorite = true, saved = true),
            ResearchSource(researchId = rid, projectId = p.id, ref = "S4", url = "https://example.com/sms-cost", title = "هزینهٔ نمونهٔ پیامک یادآوری", sourceType = "website", lang = "fa", category = "costs", relevance = 60, takeaway = "هزینهٔ پیامک را از اول در قیمت‌گذاری حساب کن."),
        ))
        app.repo.dao.insertFindings(listOf(
            ResearchFinding(researchId = rid, projectId = p.id, category = "actions", title = "یادآوری خودکار قبل از نوبت", detail = "طبق منابع نمونه، یادآوری لغو نوبت را کم می‌کند.", action = "افزودن یادآوری ۲۴ ساعته", sourceUrlsJson = ResearchRequestBuilder.encodeList(listOf("https://example.net/forum/salon-owners"))),
            ResearchFinding(researchId = rid, projectId = p.id, category = "tools", title = "استفاده از تقویم آماده", detail = "به جای ساخت از صفر.", action = "بررسی کتابخانهٔ تقویم", sourceUrlsJson = ResearchRequestBuilder.encodeList(listOf("https://example.org/open-source-scheduler"))),
            ResearchFinding(researchId = rid, projectId = p.id, category = "risks", title = "هزینهٔ پیامک", detail = "در قیمت ماهانه لحاظ شود.", sourceUrlsJson = ResearchRequestBuilder.encodeList(listOf("https://example.com/sms-cost")), status = FindingStatus.TASKED),
            ResearchFinding(researchId = rid, projectId = p.id, category = "ideas", title = "پیشنهاد نوبت خالی به مشتریان منتظر", detail = "ایدهٔ نمونه.", action = ""),
        ))
    }

    @Test fun researchScreens() {
        if (outDir == null) return
        rule.mainClock.autoAdvance = false
        val app = ApplicationProvider.getApplicationContext<RadarApp>()
        val vm = ViewModelProvider(rule.activity)[RadarViewModel::class.java]
        unpair(vm)
        settle()
        runBlocking { seed(app) }
        settle(2500)
        for (theme in listOf("DARK", "LIGHT")) {
            val t = theme.lowercase()
            app.repo.settings.update { it.copy(theme = theme) }
            settle()
            tab("خانه"); tab("پروژه‌ها")
            click("اپ نوبت‌دهی آرایشگاه", exact = true)
            scrollTo("تحقیق رادار"); shot("r1-project-card-$t")
            if (theme == "DARK") {
                click("تحقیق کن", exact = true); shot("r2-needs-setup-$t"); closeDialog()
                pair(vm)
                settle()
            }
            click("تحقیق کن", exact = true); shot("r3-new-research-$t")
            click("ادامه", exact = true); settle(1500); shot("r4-send-preview-$t")
            closeDialog()
            click("نتیجه‌ها", exact = true); shot("r5-research-list-$t")
            click("تحقیق سریع"); shot("r6-results-top-$t")
            scrollIndex(5); shot("r7-findings-$t")
            scrollIndex(11); shot("r8-sources-$t")
            back(); back()
            if (theme == "DARK") {
                unpair(vm); settle()
                click("نتیجه‌ها", exact = true); shot("r9-needs-setup-banner-$t"); back()
                pair(vm); settle()
            }
            click("نتیجه‌ها", exact = true)
            rule.onAllNodesWithContentDescription("تنظیمات تحقیق").onFirst().performClick(); settle(); shot("r10-research-settings-$t")
            back(); back(); back()
        }
        unpair(vm)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xxhdpi")
class ResearchScreenshotSmallTest : ResearchShotsBase("small")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w600dp-h960dp-xhdpi")
class ResearchScreenshotLargeTest : ResearchShotsBase("large")
