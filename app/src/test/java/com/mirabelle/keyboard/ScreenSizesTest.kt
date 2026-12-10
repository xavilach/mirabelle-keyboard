package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The keyboard on phones of several sizes and densities, upright and sideways: keys big enough
 * to hit, the keyboard leaving room for the app, and screenshots of each (plain, with the
 * mirabelle tree open, and with the accent row of "e") in `build/reports/screens/` for a look.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenSizesTest {

    private class Screen(val name: String, val qualifiers: String, val widthDp: Int, val heightDp: Int, val landscape: Boolean)

    private val screens = listOf(
        Screen("small", "w320dp-h568dp-port-xhdpi", 320, 568, false),
        Screen("medium", "w360dp-h640dp-port-hdpi", 360, 640, false),
        Screen("pixel7pro", "w412dp-h892dp-port-xxxhdpi", 412, 892, false),
        Screen("large", "w480dp-h960dp-port-xxhdpi", 480, 960, false),
        Screen("small-land", "w568dp-h320dp-land-xhdpi", 568, 320, true),
        Screen("pixel7pro-land", "w892dp-h412dp-land-xxxhdpi", 892, 412, true)
    )

    @Test
    fun fitsEveryPhone() {
        // Spec: K-17
        for (screen in screens) {
            RuntimeEnvironment.setQualifiers(screen.qualifiers)
            val service = Robolectric.buildService(BilingualImeService::class.java).create().get()
            service.getSharedPreferences(UsageLogger.PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(BilingualImeService.KEY_AUTO_LANG, true).commit()
            val view = service.onCreateInputView()
            val info = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
                packageName = "com.example"
            }
            service.onStartInput(info, false)
            service.onStartInputView(info, false)
            val density = service.resources.displayMetrics.density
            val w = (screen.widthDp * density).toInt()
            val h = (screen.heightDp * density).toInt()
            view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST)
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)

            val share = view.measuredHeight.toFloat() / h
            val most = if (screen.landscape) 0.62f else 0.5f
            assertTrue("${screen.name}: keyboard is ${(share * 100).toInt()}% of the screen", share <= most)
            val lowest = if (screen.landscape) 32f else 34f
            val row = view.findViewById<ViewGroup>(R.id.row1)
            for (i in 0 until row.childCount) {
                val key = row.getChildAt(i)
                assertTrue("${screen.name}: key ${key.width / density} dp wide", key.width / density >= 28f)
                assertTrue("${screen.name}: key ${key.height / density} dp tall", key.height / density >= lowest)
            }

            save(view, screen.name)
            // Hold the mirabelle key until the tree has grown, then look again.
            val symbols = view.findViewById<View>(R.id.btnSymbols)
            val t = SystemClock.uptimeMillis()
            val x = symbols.width / 2f
            val y = symbols.height / 2f
            symbols.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
            // The tree grows from its first frame: draw it once, let it grow, then keep it.
            save(view, null)
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
            save(view, "${screen.name}-tree")
            symbols.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))

            // Hold "e" (auto language offers French accents on QWERTY too): the accent row.
            val e = row.getChildAt(2)
            val te = SystemClock.uptimeMillis()
            e.dispatchTouchEvent(MotionEvent.obtain(te, te, MotionEvent.ACTION_DOWN, e.width / 2f, e.height / 2f, 0))
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
            save(view, "${screen.name}-accents")
            e.dispatchTouchEvent(MotionEvent.obtain(te, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, e.width / 2f, e.height / 2f, 0))
        }
    }

    /** Draws [view]; saves it as [name].png, or only draws it when [name] is null. */
    private fun save(view: View, name: String?) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        if (name != null) {
            val dir = File("build/reports/screens").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        bitmap.recycle()
    }
}
