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
import com.mirabelle.keyboard.engine.CorrectionLevel
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.KeyboardSize
import com.mirabelle.keyboard.engine.LetterLayout
import com.mirabelle.keyboard.engine.SpaceRule

class SettingsActivity : AppCompatActivity() {

    private lateinit var txtLogSize: TextView
    private lateinit var switchLog: SwitchCompat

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
            if (hasFocus) scroll.postDelayed({ scroll.smoothScrollTo(0, topIn(scroll, trySection)) }, 300)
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
        switchLog = findViewById(R.id.switchLog)
        switchLog.isChecked = UsageLogger.isEnabled(prefs)
        switchLog.setOnCheckedChangeListener { _, checked ->
            UsageLogger.setEnabled(prefs, checked)
        }

        bindCorrection(prefs)

        fun bindSwitch(id: Int, key: String, default: Boolean = true) {
            val sw = findViewById<SwitchCompat>(id)
            sw.isChecked = prefs.getBoolean(key, default)
            sw.setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
        }
        bindSwitch(R.id.switchHaptics, BilingualImeService.KEY_HAPTICS)
        bindSwitch(R.id.switchNextLetters, BilingualImeService.KEY_NEXT_LETTERS)
        bindSwitch(R.id.switchSwipe, BilingualImeService.KEY_SWIPE)
        bindSwitch(R.id.switchSeries, BilingualImeService.KEY_SERIES, default = false)
        bindSwitch(R.id.switchContextAccents, BilingualImeService.KEY_CONTEXT_ACCENTS)
        bindSwitch(R.id.switchPunctAccepts, BilingualImeService.KEY_PUNCT_ACCEPTS)
        bindSwitch(R.id.switchLearnWords, BilingualImeService.KEY_LEARN_WORDS)
        bindPersonalWords()
        bindLayout(prefs)
        showReleaseNotes()
        bindSectionToggles(prefs)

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
        // The log turns itself off after a while (P-8): show it.
        switchLog.isChecked = UsageLogger.isEnabled(getSharedPreferences(UsageLogger.PREFS, Context.MODE_PRIVATE))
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
            active -> "Mirabelle is your keyboard."
            enabled -> "Mirabelle is enabled but not selected."
            else -> "Mirabelle is not enabled."
        }
        findViewById<Button>(R.id.btnEnableIme).visibility = if (enabled) View.GONE else View.VISIBLE
        findViewById<Button>(R.id.btnSelectIme).visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun refreshLogSize() {
        val kb = UsageLogger.totalBytes(this) / 1024
        val crash = UsageLogger.lastCrash(this)
        txtLogSize.text = (if (kb == 0L) "Empty" else "$kb KB") +
            (if (crash != null) "\n\nLast crash:\n$crash" else "")
    }

    private fun shareLog() {
        if (UsageLogger.totalBytes(this) == 0L) {
            Toast.makeText(this, "The log is empty.", Toast.LENGTH_SHORT).show()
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
        }.onSuccess { Toast.makeText(this, "Log saved", Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(this, "Could not save the log: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    private fun saveLog() {
        if (UsageLogger.totalBytes(this) == 0L) {
            Toast.makeText(this, "The log is empty.", Toast.LENGTH_SHORT).show()
            return
        }
        saveLogTo.launch(UsageLogger.exportName())
    }

    /** Copies the end of the log (newest events) as text, to paste into a chat. */
    private fun copyLog() {
        val text = UsageLogger.tail(this, COPY_LIMIT_CHARS)
        if (text.isEmpty()) {
            Toast.makeText(this, "The log is empty.", Toast.LENGTH_SHORT).show()
            return
        }
        val clip = android.content.ClipData.newPlainText("Mirabelle usage log", text)
        // Marked sensitive so clipboard previews skip it.
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(this, "Copied the last ${text.length / 1024} KB", Toast.LENGTH_SHORT).show()
    }

    /** Settings → Typing → Correction (W-13) and its Custom values (W-14). */
    private fun bindCorrection(prefs: android.content.SharedPreferences) {
        val levels = CorrectionLevel.entries
        val value = findViewById<TextView>(R.id.txtCorrectionValue)
        val seek = findViewById<android.widget.SeekBar>(R.id.seekCorrection)
        val custom = findViewById<View>(R.id.groupCustomCorrection)
        val current = CorrectionLevel.of(
            prefs.getString(BilingualImeService.KEY_CORRECTION, null),
            prefs.getBoolean(BilingualImeService.KEY_SPACE_ACCEPTS, true)
        )
        fun show(level: CorrectionLevel) {
            value.text = level.label
            custom.visibility = if (level == CorrectionLevel.CUSTOM) View.VISIBLE else View.GONE
        }
        seek.max = levels.size - 1
        seek.progress = current.ordinal
        show(current)
        seek.setOnSeekBarChangeListener(
            onSeek { progress ->
                val level = levels[progress]
                show(level)
                prefs.edit().putString(BilingualImeService.KEY_CORRECTION, level.name).apply()
            }
        )
        fun bindValue(seekId: Int, valueId: Int, key: String, max: Double, default: Double) {
            val bar = findViewById<android.widget.SeekBar>(seekId)
            val text = findViewById<TextView>(valueId)
            val steps = Math.round(max / SpaceRule.STEP).toInt()
            val start = SpaceRule.snap(prefs.getFloat(key, default.toFloat()).toDouble(), max)
            bar.max = steps
            bar.progress = Math.round(start / SpaceRule.STEP).toInt()
            text.text = "%.1f".format(start)
            bar.setOnSeekBarChangeListener(
                onSeek { progress ->
                    val v = SpaceRule.snap(progress * SpaceRule.STEP, max)
                    text.text = "%.1f".format(v)
                    prefs.edit().putFloat(key, v.toFloat()).apply()
                }
            )
        }
        bindValue(
            R.id.seekMargin,
            R.id.txtMarginValue,
            BilingualImeService.KEY_CUSTOM_MARGIN,
            SpaceRule.MARGIN_MAX,
            SpaceRule.NORMAL.margin
        )
        bindValue(
            R.id.seekSlack,
            R.id.txtSlackValue,
            BilingualImeService.KEY_CUSTOM_SLACK,
            SpaceRule.SLACK_MAX,
            SpaceRule.NORMAL.slack
        )
    }

    /**
     * Settings → Typing → Personal words (W-18): the learnt words A to Z, each with a delete
     * button, a field to add one, and Clear all. A tap on the title opens or closes the list.
     */
    private fun bindPersonalWords() {
        val title = findViewById<TextView>(R.id.txtPersonalWords)
        val group = findViewById<View>(R.id.groupPersonalWords)
        val list = findViewById<android.widget.LinearLayout>(R.id.listPersonalWords)
        val input = findViewById<android.widget.EditText>(R.id.etPersonalWord)
        val density = resources.displayMetrics.density
        fun render() {
            val words = DictionaryManager.readPersonal(this).words
            val open = group.visibility == View.VISIBLE
            title.text = (if (open) "▾  " else "▸  ") + "Personal words" + if (words.isEmpty()) "" else "  ${words.size}"
            list.removeAllViews()
            if (!open) return
            if (words.isEmpty()) {
                list.addView(
                    TextView(this).apply {
                        text = "No words yet."
                        setTextColor(getColor(R.color.kb_subtext))
                        textSize = 13f
                    }
                )
            }
            for (word in words) {
                val row = android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    minimumHeight = (40 * density).toInt()
                }
                row.addView(
                    TextView(this).apply {
                        text = word
                        setTextColor(getColor(R.color.kb_text))
                        textSize = 15f
                    },
                    android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(
                    Button(this, null, 0, R.style.SettingsTextButton).apply {
                        text = "Delete"
                        contentDescription = "Delete $word"
                        setOnClickListener {
                            val current = DictionaryManager.readPersonal(this@SettingsActivity)
                            current.forget(word)
                            DictionaryManager.writePersonal(this@SettingsActivity, current)
                            render()
                        }
                    }
                )
                list.addView(row)
            }
        }
        fun add() {
            val words = DictionaryManager.readPersonal(this)
            val typed = input.text.toString().trim()
            if (words.contains(typed)) {
                Toast.makeText(this, "Already in the list.", Toast.LENGTH_SHORT).show()
                return
            }
            if (words.add(typed) == null) {
                Toast.makeText(this, "Letters only, at least two.", Toast.LENGTH_SHORT).show()
                return
            }
            DictionaryManager.writePersonal(this, words)
            input.setText("")
            render()
        }
        title.setOnClickListener {
            group.visibility = if (group.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            render()
        }
        findViewById<Button>(R.id.btnAddPersonalWord).setOnClickListener { add() }
        input.setOnEditorActionListener { _, _, _ ->
            add()
            true
        }
        findViewById<Button>(R.id.btnClearPersonalWords).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Forget every personal word?")
                .setPositiveButton("Clear all") { _, _ ->
                    val words = DictionaryManager.readPersonal(this)
                    words.clear()
                    DictionaryManager.writePersonal(this, words)
                    render()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        render()
    }

    private fun onSeek(changed: (Int) -> Unit) = object : android.widget.SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: android.widget.SeekBar, progress: Int, fromUser: Boolean) = changed(progress)

        override fun onStartTrackingTouch(bar: android.widget.SeekBar) = Unit

        override fun onStopTrackingTouch(bar: android.widget.SeekBar) = Unit
    }

    /** Each language's layout (K-19), number row (K-20) and keyboard height (K-21). */
    private fun bindLayout(prefs: android.content.SharedPreferences) {
        fun bindGroup(group: Int, key: String, french: Boolean, radios: Map<LetterLayout, Int>) {
            val view = findViewById<android.widget.RadioGroup>(group)
            view.check(radios.getValue(KeyLayouts.layoutNamed(prefs.getString(key, null), french)))
            view.setOnCheckedChangeListener { _, id ->
                val layout = radios.entries.firstOrNull { it.value == id }?.key ?: return@setOnCheckedChangeListener
                prefs.edit().putString(key, layout.name).apply()
            }
        }
        bindGroup(
            R.id.groupLayoutEn,
            BilingualImeService.KEY_LAYOUT_EN,
            french = false,
            mapOf(
                LetterLayout.QWERTY to R.id.radioEnQwerty,
                LetterLayout.AZERTY to R.id.radioEnAzerty,
                LetterLayout.BEPO to R.id.radioEnBepo
            )
        )
        bindGroup(
            R.id.groupLayoutFr,
            BilingualImeService.KEY_LAYOUT_FR,
            french = true,
            mapOf(
                LetterLayout.QWERTY to R.id.radioFrQwerty,
                LetterLayout.AZERTY to R.id.radioFrAzerty,
                LetterLayout.BEPO to R.id.radioFrBepo
            )
        )
        bindGroup(
            R.id.groupLayoutBoth,
            BilingualImeService.KEY_LAYOUT_BOTH,
            french = false,
            mapOf(
                LetterLayout.QWERTY to R.id.radioBothQwerty,
                LetterLayout.AZERTY to R.id.radioBothAzerty,
                LetterLayout.BEPO to R.id.radioBothBepo
            )
        )

        val numberRow = findViewById<SwitchCompat>(R.id.switchNumberRow)
        numberRow.isChecked = prefs.getBoolean(BilingualImeService.KEY_NUMBER_ROW, false)
        numberRow.setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(BilingualImeService.KEY_NUMBER_ROW, on).apply() }

        val sizes = KeyboardSize.PERCENTS
        val value = findViewById<TextView>(R.id.txtSizeValue)
        val seek = findViewById<android.widget.SeekBar>(R.id.seekSize)
        seek.max = sizes.size - 1
        val current = KeyboardSize.clamp(prefs.getInt(BilingualImeService.KEY_SIZE, KeyboardSize.DEFAULT_PERCENT))
        seek.progress = sizes.indexOf(current)
        value.text = "$current%"
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                val percent = sizes[progress]
                value.text = "$percent%"
                prefs.edit().putInt(BilingualImeService.KEY_SIZE, percent).apply()
            }

            override fun onStartTrackingTouch(bar: android.widget.SeekBar) = Unit

            override fun onStopTrackingTouch(bar: android.widget.SeekBar) = Unit
        })
    }

    /** Release notes (K-24): a row per release, newest first; a tap opens or closes its notes. */
    private fun showReleaseNotes() {
        val list = findViewById<android.widget.LinearLayout>(R.id.listReleases)
        val notes = resources.openRawResource(R.raw.release_notes).bufferedReader().use { it.readText() }
        val density = resources.displayMetrics.density
        for (release in WhatsNew.parse(notes)) {
            val body = TextView(this).apply {
                text = WhatsNew.text(release)
                setTextColor(getColor(R.color.kb_subtext))
                textSize = 14f
                setLineSpacing(3 * density, 1f)
                setPadding(0, 0, 0, (8 * density).toInt())
                visibility = View.GONE
            }
            val header = TextView(this).apply {
                text = "▸  ${release.version}"
                setTextColor(getColor(R.color.kb_text))
                textSize = 15f
                minHeight = (40 * density).toInt()
                gravity = android.view.Gravity.CENTER_VERTICAL
                setOnClickListener {
                    val open = body.visibility != View.VISIBLE
                    body.visibility = if (open) View.VISIBLE else View.GONE
                    text = (if (open) "▾  " else "▸  ") + release.version
                }
            }
            list.addView(header)
            list.addView(body)
        }
    }

    /** Each section header opens or closes the card after it; the choice is kept (K-22). */
    private fun bindSectionToggles(prefs: android.content.SharedPreferences) {
        val content = findViewById<android.view.ViewGroup>(R.id.settingsContent)
        for (i in 0 until content.childCount - 1) {
            val header = content.getChildAt(i) as? TextView ?: continue
            if (header.tag != "section") continue
            val card = content.getChildAt(i + 1)
            val title = header.text.toString()
            val key = "settings_open_" + resources.getResourceEntryName(header.id)
            val openByDefault = header.id in setOf(R.id.sectionSetup, R.id.sectionLayout, R.id.sectionTyping)
            fun show(open: Boolean) {
                card.visibility = if (open) View.VISIBLE else View.GONE
                header.text = (if (open) "▾  " else "▸  ") + title
            }
            show(prefs.getBoolean(key, openByDefault))
            header.setOnClickListener {
                val open = card.visibility != View.VISIBLE
                prefs.edit().putBoolean(key, open).apply()
                show(open)
            }
        }
    }

    companion object {
        /** Clipboard transfers above ~1 MB fail; keep well under. */
        private const val COPY_LIMIT_CHARS = 300_000
    }

    /** [view]'s top in [scroll]'s content. */
    private fun topIn(scroll: android.widget.ScrollView, view: View): Int {
        val r = android.graphics.Rect()
        view.getDrawingRect(r)
        scroll.offsetDescendantRectToMyCoords(view, r)
        return r.top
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
                if (hasFocus) scroll.postDelayed({ scroll.smoothScrollTo(0, topIn(scroll, v) - gap * 4) }, 300)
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
