package com.mirabelle.keyboard

import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.mirabelle.keyboard.engine.Commit
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** The personal dictionary's file, and Settings → Personal words that edits it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PersonalWordsStoreTest {

    private val app get() = RuntimeEnvironment.getApplication()
    private val file get() = DictionaryManager.personalFile(app)
    private val tmp get() = File(file.path + ".tmp")

    @Before
    fun setUp() {
        file.deleteRecursively()
        tmp.deleteRecursively()
    }

    private fun stored() = DictionaryManager.readPersonal(app).words

    private fun add(word: String) = DictionaryManager.editPersonal(app) { it.add(word) }

    /** A folder that is not empty where the temp file goes: nothing can be stored. */
    private fun breakWrites() = File(tmp, "x").mkdirs()

    /** A folder where the file is: it exists and cannot be read. */
    private fun breakReads() = File(file, "x").mkdirs()

    @Test
    fun anEditIsStoredAndLeavesNoTempFile() {
        // Spec: W-19
        assertTrue(add("aibo"))
        assertTrue(add("zibo"))
        assertEquals(listOf("aibo", "zibo"), stored())
        assertFalse(tmp.exists())
    }

    @Test
    fun editsAtTheSameTimeAreAllKept() {
        // Spec: W-19
        val words = ('a'..'z').map { "zib$it" }
        val pool = Executors.newFixedThreadPool(8)
        words.forEach { word -> pool.execute { add(word) } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertEquals(words, stored())
    }

    @Test
    fun aFailedWriteSaysSoAndKeepsTheFile() {
        // Spec: W-19
        assertTrue(add("aibo"))
        breakWrites()
        assertFalse(add("zibo"))
        assertEquals(listOf("aibo"), stored())
    }

    @Test
    fun aFileThatCannotBeReadIsNeverOverwritten() {
        // Spec: W-19
        breakReads()
        var called = false
        assertFalse(DictionaryManager.editPersonal(app) { called = true })
        assertFalse(called)
        assertNull(DictionaryManager(app).learn("aibo", Commit.TYPED_CHIP, 1L, elision = false))
        assertTrue(file.isDirectory)
    }

    private fun settings(): SettingsActivity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        .also { it.findViewById<View>(R.id.txtPersonalWords).performClick() }

    private fun SettingsActivity.list() = findViewById<ViewGroup>(R.id.listPersonalWords)

    private fun SettingsActivity.awaitWords(vararg words: String) = awaitMain("words ${words.toList()}") {
        val shown = (0 until list().childCount).mapNotNull { i ->
            (list().getChildAt(i) as? ViewGroup)?.let { (it.getChildAt(0) as TextView).text.toString() }
        }
        shown == words.toList()
    }

    private fun SettingsActivity.typeAndAdd(word: String) {
        findViewById<EditText>(R.id.etPersonalWord).setText(word)
        findViewById<Button>(R.id.btnAddPersonalWord).performClick()
    }

    private fun SettingsActivity.deleteFirst() = (list().getChildAt(0) as ViewGroup).getChildAt(1).performClick()

    private fun SettingsActivity.clearAll() {
        findViewById<Button>(R.id.btnClearPersonalWords).performClick()
        clickDialogButton(DialogInterface.BUTTON_POSITIVE)
    }

    private fun awaitToast(text: String) = awaitMain("toast \"$text\"") { ShadowToast.getTextOfLatestToast() == text }

    @Test
    fun settingsAddsDeletesAndClearsWords() {
        // Spec: W-18
        val settings = settings()
        settings.typeAndAdd("zibo")
        settings.awaitWords("zibo")
        settings.typeAndAdd("aibo")
        settings.awaitWords("aibo", "zibo")
        settings.typeAndAdd("aibo")
        awaitToast("Already in the list.")
        settings.typeAndAdd("4")
        awaitToast("Letters only, at least two.")
        settings.deleteFirst()
        settings.awaitWords("zibo")
        settings.clearAll()
        awaitMain("no words") { stored().isEmpty() }
    }

    @Test
    fun settingsSaysWhenAChangeCannotBeStored() {
        // Spec: W-18
        assertTrue(add("aibo"))
        val settings = settings()
        settings.awaitWords("aibo")
        breakWrites()

        settings.typeAndAdd("zibo")
        awaitToast("Could not save the word.")
        settings.deleteFirst()
        awaitToast("Could not delete the word.")
        settings.awaitWords("aibo")
        settings.clearAll()
        awaitToast("Could not clear the words.")

        assertEquals(listOf("aibo"), stored())
    }
}
