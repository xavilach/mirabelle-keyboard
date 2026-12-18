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
 * to hit, the keyboard leaving room for the app, and screenshots of each (plain, and with the
 * accent row of "e") in `build/reports/screens/` for a look.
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
            val controller = Robolectric.buildService(BilingualImeService::class.java).create()
            try {
                val service = controller.get()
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

                // Hold "e" (auto language offers French accents on QWERTY too): the accent row.
                val e = row.getChildAt(2)
                val te = SystemClock.uptimeMillis()
                e.dispatchTouchEvent(MotionEvent.obtain(te, te, MotionEvent.ACTION_DOWN, e.width / 2f, e.height / 2f, 0))
                ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
                save(view, "${screen.name}-accents")
                e.dispatchTouchEvent(
                    MotionEvent.obtain(te, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, e.width / 2f, e.height / 2f, 0)
                )
            } finally {
                controller.destroy()
            }
        }
    }

    @Test
    fun numberPadFitsEveryPhone() {
        // Spec: K-17, K-25
        val variants = listOf(
            "pin" to (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD),
            "decimal" to (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED),
            "phone" to InputType.TYPE_CLASS_PHONE
        )
        for (screen in screens) {
            RuntimeEnvironment.setQualifiers(screen.qualifiers)
            val controller = Robolectric.buildService(BilingualImeService::class.java).create()
            try {
                val service = controller.get()
                val view = service.onCreateInputView()
                val density = service.resources.displayMetrics.density
                val w = (screen.widthDp * density).toInt()
                val h = (screen.heightDp * density).toInt()
                val most = if (screen.landscape) 0.62f else 0.5f
                val lowest = if (screen.landscape) 32f else 34f
                for ((tag, type) in variants) {
                    val info = EditorInfo().apply {
                        inputType = type
                        imeOptions = EditorInfo.IME_ACTION_DONE
                        packageName = "com.example"
                    }
                    service.onStartInput(info, false)
                    service.onStartInputView(info, false)
                    view.measure(
                        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST)
                    )
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                    val share = view.measuredHeight.toFloat() / h
                    assertTrue("${screen.name} $tag: keyboard is ${(share * 100).toInt()}% of the screen", share <= most)
                    val pad = view.findViewById<ViewGroup>(R.id.numberPadContainer)
                    fun checkKeys(group: ViewGroup) {
                        for (i in 0 until group.childCount) {
                            val child = group.getChildAt(i)
                            if (child is ViewGroup) {
                                checkKeys(child)
                            } else {
                                assertTrue("${screen.name} $tag: key ${child.width / density} dp wide", child.width / density >= 28f)
                                assertTrue("${screen.name} $tag: key ${child.height / density} dp tall", child.height / density >= lowest)
                            }
                        }
                    }
                    checkKeys(pad)
                    save(view, "${screen.name}-$tag")
                }
            } finally {
                controller.destroy()
            }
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
