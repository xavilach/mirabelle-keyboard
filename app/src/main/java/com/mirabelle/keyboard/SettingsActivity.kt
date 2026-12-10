package com.mirabelle.keyboard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider

class SettingsActivity : AppCompatActivity() {

    private lateinit var txtLogSize: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        findViewById<Button>(R.id.btnEnableIme).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        findViewById<Button>(R.id.btnSelectIme).setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        // The typing test lives in the "Try it" card. Edge to edge (target SDK 35+), the window
        // does not shrink for the keyboard: pad by it, and bring the card into view on focus.
        val scroll = findViewById<android.widget.ScrollView>(R.id.settingsScroll)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())
            v.setPadding(0, bars.top, 0, maxOf(bars.bottom, ime.bottom))
            insets
        }
        val trySection = findViewById<android.view.View>(R.id.txtTrySection)
        val testField = findViewById<android.widget.EditText>(R.id.etTestArea)
        testField.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) scroll.postDelayed({ scroll.smoothScrollTo(0, trySection.top) }, 300)
        }
        TypingTest(
            UsageLogger(this),
            findViewById(R.id.txtTarget),
            testField,
            findViewById(R.id.txtResult),
            findViewById(R.id.btnTestLang),
            findViewById(R.id.btnTestNext),
            findViewById(R.id.btnTestDone)
        )

        addTestFields(findViewById(R.id.testFields), scroll)

        val prefs = getSharedPreferences(UsageLogger.PREFS, Context.MODE_PRIVATE)
        val switchLog = findViewById<SwitchCompat>(R.id.switchLog)
        switchLog.isChecked = UsageLogger.isEnabled(prefs)
        switchLog.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(UsageLogger.KEY_LOG_ENABLED, checked).apply()
        }

        val switchSpace = findViewById<SwitchCompat>(R.id.switchSpaceAccepts)
        switchSpace.isChecked = prefs.getBoolean(BilingualImeService.KEY_SPACE_ACCEPTS, true)
        switchSpace.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(BilingualImeService.KEY_SPACE_ACCEPTS, checked).apply()
        }

        fun bindSwitch(id: Int, key: String) {
            val sw = findViewById<SwitchCompat>(id)
            sw.isChecked = prefs.getBoolean(key, true)
            sw.setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
        }
        bindSwitch(R.id.switchHaptics, BilingualImeService.KEY_HAPTICS)
        bindSwitch(R.id.switchNextLetters, BilingualImeService.KEY_NEXT_LETTERS)

        txtLogSize = findViewById(R.id.txtLogSize)
        findViewById<TextView>(R.id.txtVersion).text =
            "Version ${packageManager.getPackageInfo(packageName, 0).versionName}"

        findViewById<Button>(R.id.btnShareLog).setOnClickListener { shareLog() }
        findViewById<Button>(R.id.btnSaveLog).setOnClickListener { saveLog() }
        findViewById<Button>(R.id.btnCopyLog).setOnClickListener { copyLog() }
        findViewById<Button>(R.id.btnDeleteLog).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Delete the usage log?")
                .setPositiveButton("Delete") { _, _ ->
                    UsageLogger.deleteAll(this)
                    refreshLogSize()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLogSize()
        refreshImeStatus()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The keyboard picker is a dialog: the choice is known when focus comes back.
        if (hasFocus) refreshImeStatus()
    }

    /** Shows only the setup step that is still needed. */
    private fun refreshImeStatus() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val active = current.startsWith("$packageName/")
        findViewById<TextView>(R.id.txtImeStatus).text = when {
            active -> "Active."
            enabled -> "Enabled, not selected."
            else -> "Not enabled."
        }
        findViewById<Button>(R.id.btnEnableIme).visibility = if (enabled) View.GONE else View.VISIBLE
        findViewById<Button>(R.id.btnSelectIme).text = "Switch keyboard"
        findViewById<Button>(R.id.btnSelectIme).visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun refreshLogSize() {
        val kb = UsageLogger.totalBytes(this) / 1024
        val crash = UsageLogger.lastCrash(this)
        txtLogSize.text = (if (kb == 0L) "Empty." else "$kb KB") +
            (if (crash != null) "\n\nThe keyboard crashed. Copy or export the log to send it:\n$crash" else "")
    }

    private fun shareLog() {
        if (UsageLogger.totalBytes(this) == 0L) {
            Toast.makeText(this, "Empty.", Toast.LENGTH_SHORT).show()
            return
        }
        val file = UsageLogger.buildExport(this)
        val uri = FileProvider.getUriForFile(this, "com.mirabelle.keyboard.fileprovider", file)
        // Plain text: chat apps (Claude included) and Files accept it; a .jsonl/octet-stream share is often refused.
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = android.content.ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Share usage log"))
    }

    /** "Save to Files": the system file picker (Downloads, Drive...), no storage permission needed. */
    private val saveLogTo = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val file = UsageLogger.buildExport(this)
        runCatching {
            contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
        }.onSuccess { Toast.makeText(this, "Log saved.", Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(this, "Couldn't save: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    private fun saveLog() {
        if (UsageLogger.totalBytes(this) == 0L) {
            Toast.makeText(this, "Empty.", Toast.LENGTH_SHORT).show()
            return
        }
        saveLogTo.launch(UsageLogger.exportName())
    }

    /** Copies the end of the log (newest events) as text, to paste into a chat. */
    private fun copyLog() {
        val text = UsageLogger.tail(this, COPY_LIMIT_CHARS)
        if (text.isEmpty()) {
            Toast.makeText(this, "Empty.", Toast.LENGTH_SHORT).show()
            return
        }
        val clip = android.content.ClipData.newPlainText("Mirabelle usage log", text)
        // Marked sensitive so clipboard previews and our own clipboard history skip it.
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(this, "Copied the last ${text.length / 1024} KB.", Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** Clipboard transfers above ~1 MB fail; keep well under. */
        private const val COPY_LIMIT_CHARS = 300_000
    }

    /** The "Test fields" card (K-18): one field per kind, brought into view above the keyboard. */
    private fun addTestFields(card: android.widget.LinearLayout, scroll: android.widget.ScrollView) {
        val gap = (8 * resources.displayMetrics.density).toInt()
        for (field in TestFields.ALL) {
            val edit = android.widget.EditText(this)
            edit.hint = field.hint
            edit.inputType = field.inputType
            edit.imeOptions = field.imeOptions
            edit.setPadding(gap + gap / 2, gap, gap + gap / 2, gap)
            edit.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) scroll.postDelayed({ scroll.smoothScrollTo(0, card.top + v.top - gap * 4) }, 300)
            }
            val params = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = gap
            card.addView(edit, params)
        }
    }
}
