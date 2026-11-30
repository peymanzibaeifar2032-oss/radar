package com.kasbokar.radar

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import android.os.Looper

/**
 * Renders the REAL app screens on the JVM (Robolectric native graphics) and saves PNGs.
 * Used because the box's KVM cannot run the Android emulator. Demo data is loaded only inside this test.
 * Enabled only with -Dradar.shots=<dir>.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val outDir: String? = System.getProperty("radar.shots")

    private fun settle(ms: Long = 1500) {
        repeat((ms / 100).toInt()) {
            Thread.sleep(40)
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(100)
        }
    }

    private fun shot(name: String) {
        settle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        File(outDir!!).mkdirs()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tab(label: String) { rule.onAllNodesWithText(label).onLast().performClick(); settle() }

    private fun scrollTo(text: String) {
        val visible = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        if (visible) runCatching { rule.onAllNodesWithText(text, substring = true).onFirst().performScrollTo() }
        settle(600)
    }

    private fun scrollIndex(i: Int) {
        runCatching { rule.onAllNodesWithTag("screenList").onFirst().performScrollToIndex(i) }
        settle(800)
    }

    private fun back() { rule.activity.onBackPressedDispatcher.onBackPressed(); settle() }

    @Test fun screens() {
        if (outDir == null) return
        rule.mainClock.autoAdvance = false
        val app = ApplicationProvider.getApplicationContext<RadarApp>()
        settle()
        shot("00-empty-home-dark")
        runBlocking {
            app.repo.loadDemo()
            // Test-only record so the balance is a long amount (checks the 1.0 "…" truncation fix). Flagged isDemo and removed below.
            app.repo.dao.upsertFinance(com.kasbokar.radar.data.FinanceRecord(kind = "INCOME", title = "نمونهٔ مبلغ بزرگ", amount = 987_654_321, category = "پروژه", isDemo = true))
        }
        settle(3000)
        shot("01-home-dark-long-balance")
        tab("پروژه‌ها"); shot("02-projects-dark")
        tab("رادار فرصت‌ها"); shot("03-radar-dark")
        tab("حافظه"); shot("04-memory-dark")
        tab("بیشتر"); shot("05-more-dark")
        rule.onAllNodesWithText("مالی شخصی").onFirst().performClick(); settle(); shot("06-finance-dark")
        scrollIndex(5); shot("10-finance-categories-dark")
        scrollIndex(6); shot("11-finance-budgets-dark")
        // v1.2: synthetic sample site file (test resource) imported to show the import card and the "از سایت" badge.
        runBlocking { app.repo.importSite(com.kasbokar.radar.core.SiteImport.parse(javaClass.classLoader!!.getResource("radar-finance-sample.json")!!.readText())) }
        settle(1500)
        scrollIndex(7); shot("18-finance-site-import-dark")
        scrollIndex(10); shot("19-finance-site-badge-dark")
        runBlocking { app.repo.undoLastSiteImport() }
        settle()
        back()
        rule.onAllNodesWithText("تقویم شمسی").onFirst().performClick(); settle(); shot("12-calendar-dark")
        back()
        scrollIndex(5)
        rule.onAllNodesWithText("پشتیبان‌گیری و بازیابی").onFirst().performClick(); settle()
        scrollTo("پشتیبان خودکار رمزدار"); shot("13-auto-backup-settings-dark")
        back()
        scrollIndex(9)
        rule.onAllNodesWithText("بررسی نسخهٔ جدید").onFirst().performClick(); settle(); shot("14-update-settings-dark")
        back()
        tab("خانه")
        rule.onAllNodesWithContentDescription("ثبت سریع").onFirst().performClick(); settle(); shot("15-quick-capture-voice-dark")
        back()
        app.repo.settings.update { it.copy(theme = "LIGHT") }
        settle()
        shot("08-home-light")
        rule.onAllNodesWithContentDescription("تقویم").onFirst().performClick(); settle(); shot("16-calendar-light")
        back()
        widgetShot(app)
        runBlocking { app.repo.clearDemo() }
    }

    /** Renders the real home-screen widget layout (RemoteViews) with real data into a PNG. */
    private fun widgetShot(app: RadarApp) {
        val content = runBlocking { com.kasbokar.radar.widget.WidgetData.build(app.repo) }
        val rv = com.kasbokar.radar.widget.RadarWidget.views(app, content)
        val dm = app.resources.displayMetrics
        val w = (360 * dm.density).toInt(); val h = (190 * dm.density).toInt()
        val frame = android.widget.FrameLayout(rule.activity)
        val v = rv.apply(rule.activity, frame)
        frame.addView(v)
        val pad = (16 * dm.density).toInt()
        val outer = android.widget.FrameLayout(rule.activity).apply { setBackgroundColor(0xFF2E3A59.toInt()); setPadding(pad, pad, pad, pad); addView(frame) }
        outer.measure(android.view.View.MeasureSpec.makeMeasureSpec(w + 2 * pad, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h + 2 * pad, android.view.View.MeasureSpec.EXACTLY))
        outer.layout(0, 0, outer.measuredWidth, outer.measuredHeight)
        val bmp = Bitmap.createBitmap(outer.measuredWidth, outer.measuredHeight, Bitmap.Config.ARGB_8888)
        outer.draw(android.graphics.Canvas(bmp))
        File(outDir!!).mkdirs()
        File(outDir, "17-widget-preview.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
