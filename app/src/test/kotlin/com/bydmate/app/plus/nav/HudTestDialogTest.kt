package com.bydmate.app.plus.nav

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.bydmate.app.hud.HudIconLoader
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "en-w600dp-h400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HudTestDialogTest {

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun View.tap(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            dispatchTouchEvent(MotionEvent.obtain(now, now, action, x, y, 0))
        }
        pass(50)
    }

    @Test fun `the answers wait for the glass, then one tap is one answer`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        HudIconLoader.init(activity)
        val said = mutableListOf<HudTestSession.Answer>()
        activity.setContent { HudTestQuestion(HudTurnTest.screens({ null }, { null })[4], 4) { said += it } }
        pass(200)
        val view = activity.window.decorView
        fun tapAnswers() = listOf(100f, 300f, 500f).forEach { x -> view.tap(x, view.answersY()) }
        tapAnswers()
        assertEquals("too early", emptyList<HudTestSession.Answer>(), said)
        Thread.sleep(1_300) // the wait runs on the real clock
        pass(200)
        File("build/hud-dialog.png").writeBytes(view.picture().png()) // to look at
        tapAnswers()
        assertEquals("the first one, the others are off again", listOf(HudTestSession.Answer.CORRECT), said)
    }

    /** The question, the picture and the name are above the buttons: 20 + 12 + 120 + 12 + 25 + 12. */
    private fun View.answersY(): Float = 230f * resources.displayMetrics.density

    private fun View.picture(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
}
