package com.mirabelle.keyboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var txtLogSize: TextView
    private lateinit var txtLastCrash: TextView
    private lateinit var typingTest: TypingTest
    private var refreshPersonalWords: () -> Unit = {}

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

        findViewById<Button>(R.id.btnUpdater).setOnClickListener { openUpdater() }

        // The typing test lives in its own card. Edge to edge (target SDK 35+), the window
        // does not shrink for the keyboard: pad by it, and bring the card into view on focus.
        val scroll = findViewById<android.widget.ScrollView>(R.id.settingsScroll)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        val testSection = findViewById<View>(R.id.sectionTypingTest)
        val testField = findViewById<android.widget.EditText>(R.id.etTestArea)
        testField.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                scroll.postDelayed({
                    if (!isDestroyed && testSection.isAttachedToWindow) {
                        scroll.smoothScrollTo(0, topIn(scroll, testSection))
                    }
                }, 300)
            }
        }
        txtLogSize = findViewById(R.id.txtLogSize)
        txtLastCrash = findViewById(R.id.txtLastCrash)
        typingTest = TypingTest(
            logger = UsageLogger(this),
            langGroup = findViewById(R.id.groupTestLang),
            langButtons = mapOf(
                TypingTest.SentenceSet.EN to R.id.radioTestEn,
                TypingTest.SentenceSet.FR to R.id.radioTestFr,
                TypingTest.SentenceSet.BOTH to R.id.radioTestBoth
            ),
            txtStats = findViewById(R.id.txtTestStats),
            txtTarget = findViewById(R.id.txtTarget),
            etTyped = testField,
            btnStart = findViewById(R.id.btnTestStart),
            btnPause = findViewById(R.id.btnTestPause),
            btnStop = findViewById(R.id.btnTestStop),
            txtResult = findViewById(R.id.txtResult),
            onLogChanged = { refreshLogSize() }
        )

        addTestFields(findViewById(R.id.testFields), scroll)

        val prefs = getSharedPreferences(UsageLogger.PREFS, Context.MODE_PRIVATE)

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

        findViewById<TextView>(R.id.txtVersion).text =
            "Version ${packageManager.getPackageInfo(packageName, 0).versionName}"

        findViewById<Button>(R.id.btnShareLog).setOnClickListener { shareLog() }
        findViewById<Button>(R.id.btnSaveLog).setOnClickListener { saveLog() }
        findViewById<Button>(R.id.btnCopyLog).setOnClickListener { copyLog() }
        findViewById<Button>(R.id.btnDeleteLog).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Delete the typing test log?")
                .setPositiveButton("Delete") { _, _ ->
                    scope.launch {
                        withContext(Dispatchers.IO) { UsageLogger.deleteAll(this@SettingsActivity) }
                        if (!isDestroyed) refreshLogSize()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLogSize()
        refreshLastCrash()
        refreshPersonalWords()
        refreshImeStatus()
        refreshUpdaterButton()
    }

    override fun onPause() {
        // Leaving Settings pauses the typing test and stops logging immediately (P-8).
        typingTest.pause()
        super.onPause()
    }

    override fun onDestroy() {
        typingTest.destroy()
        scope.cancel()
        super.onDestroy()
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

    /** Shows whether the separate updater app is installed, or offers to get it (D-8). */
    private fun refreshUpdaterButton() {
        val installed = packageManager.getLaunchIntentForPackage(UPDATER_PACKAGE) != null
        findViewById<Button>(R.id.btnUpdater).text = if (installed) "Open updater" else "Get updater"
    }

    /** Opens Mirabelle updater when installed, otherwise the repository's latest release page (D-8). */
    private fun openUpdater() {
        val launch = packageManager.getLaunchIntentForPackage(UPDATER_PACKAGE)
        if (launch != null) {
            runCatching { startActivity(launch) }.onFailure {
                Toast.makeText(this, "Could not open Mirabelle updater.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val browse = Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))
        runCatching { startActivity(browse) }.onFailure {
            Toast.makeText(this, "Could not open a browser.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshLogSize() {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { UsageLogger.totalBytes(this@SettingsActivity) }
            if (isDestroyed) return@launch
            txtLogSize.text = when {
                bytes == 0L -> "Session log: empty"
                bytes < 1024L -> "Session log: < 1 KB"
                else -> "Session log: ${bytes / 1024} KB"
            }
        }
    }

    private fun refreshLastCrash() {
        scope.launch {
            val crash = withContext(Dispatchers.IO) { UsageLogger.lastCrash(this@SettingsActivity) }
            if (isDestroyed) return@launch
            txtLastCrash.visibility = if (crash != null) View.VISIBLE else View.GONE
            if (crash != null) txtLastCrash.text = "Last crash:\n$crash"
        }
    }

    private fun shareLog() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                if (UsageLogger.totalBytes(this@SettingsActivity) == 0L) null else UsageLogger.buildExport(this@SettingsActivity)
            }
            if (isDestroyed) return@launch
            if (file == null) {
                Toast.makeText(this@SettingsActivity, "The log is empty.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val uri = FileProvider.getUriForFile(this@SettingsActivity, "com.mirabelle.keyboard.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                clipData = android.content.ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Share typing test log"))
        }
    }

    /** "Save to Files": the system file picker (Downloads, Drive...), no storage permission needed. */
    private val saveLogTo = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val file = UsageLogger.buildExport(this@SettingsActivity)
                try {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    }
                } finally {
                    file.delete()
                }
            }
            if (isDestroyed) return@launch
            result.onSuccess { Toast.makeText(this@SettingsActivity, "Log saved", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this@SettingsActivity, "Could not save the log: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun saveLog() {
        scope.launch {
            val empty = withContext(Dispatchers.IO) { UsageLogger.totalBytes(this@SettingsActivity) == 0L }
            if (isDestroyed) return@launch
            if (empty) {
                Toast.makeText(this@SettingsActivity, "The log is empty.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            saveLogTo.launch(UsageLogger.exportName())
        }
    }

    /** Copies the end of the log (newest events) as text, to paste into a chat. */
    private fun copyLog() {
        scope.launch {
            val text = withContext(Dispatchers.IO) { UsageLogger.tail(this@SettingsActivity, COPY_LIMIT_CHARS) }
            if (isDestroyed) return@launch
            if (text.isEmpty()) {
                Toast.makeText(this@SettingsActivity, "The log is empty.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val clip = android.content.ClipData.newPlainText("Mirabelle typing test log", text)
            // Marked sensitive so clipboard previews skip it.
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
            val kb = maxOf(1, text.length / 1024)
            Toast.makeText(this@SettingsActivity, "Copied the last $kb KB", Toast.LENGTH_SHORT).show()
        }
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
            scope.launch {
                val words = withContext(Dispatchers.IO) { DictionaryManager.readPersonal(this@SettingsActivity).words }
                if (isDestroyed) return@launch
                val open = group.visibility == View.VISIBLE
                title.text = (if (open) "▾  " else "▸  ") + "Personal words" + if (words.isEmpty()) "" else "  ${words.size}"
                list.removeAllViews()
                if (!open) return@launch
                if (words.isEmpty()) {
                    list.addView(
                        TextView(this@SettingsActivity).apply {
                            text = "No words yet."
                            setTextColor(getColor(R.color.kb_subtext))
                            textSize = 13f
                        }
                    )
                }
                for (word in words) {
                    val row = android.widget.LinearLayout(this@SettingsActivity).apply {
                        orientation = android.widget.LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        minimumHeight = (40 * density).toInt()
                    }
                    row.addView(
                        TextView(this@SettingsActivity).apply {
                            text = word
                            setTextColor(getColor(R.color.kb_text))
                            textSize = 15f
                        },
                        android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    row.addView(
                        Button(this@SettingsActivity, null, 0, R.style.SettingsTextButton).apply {
                            text = "Delete"
                            contentDescription = "Delete $word"
                            setOnClickListener {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        val current = DictionaryManager.readPersonal(this@SettingsActivity)
                                        current.forget(word)
                                        DictionaryManager.writePersonal(this@SettingsActivity, current)
                                    }
                                    if (!isDestroyed) render()
                                }
                            }
                        }
                    )
                    list.addView(row)
                }
            }
        }
        val btnAdd = findViewById<Button>(R.id.btnAddPersonalWord)
        fun add() {
            val typed = input.text.toString().trim()
            btnAdd.isEnabled = false
            scope.launch {
                val status = withContext(Dispatchers.IO) {
                    val words = DictionaryManager.readPersonal(this@SettingsActivity)
                    when {
                        words.contains(typed) -> "Already in the list."
                        words.add(typed) == null -> "Letters only, at least two."
                        else -> {
                            DictionaryManager.writePersonal(this@SettingsActivity, words)
                            null
                        }
                    }
                }
                if (isDestroyed) return@launch
                btnAdd.isEnabled = true
                if (status != null) {
                    Toast.makeText(this@SettingsActivity, status, Toast.LENGTH_SHORT).show()
                } else {
                    input.setText("")
                    render()
                }
            }
        }
        title.setOnClickListener {
            group.visibility = if (group.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            render()
        }
        btnAdd.setOnClickListener { add() }
        input.setOnEditorActionListener { _, _, event ->
            if (event != null && event.action != KeyEvent.ACTION_DOWN) return@setOnEditorActionListener true
            add()
            true
        }
        findViewById<Button>(R.id.btnClearPersonalWords).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Forget every personal word?")
                .setPositiveButton("Clear all") { _, _ ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val words = DictionaryManager.readPersonal(this@SettingsActivity)
                            words.clear()
                            DictionaryManager.writePersonal(this@SettingsActivity, words)
                        }
                        if (!isDestroyed) render()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        refreshPersonalWords = ::render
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
        seek.setOnSeekBarChangeListener(
            onSeek { progress ->
                val percent = sizes[progress]
                value.text = "$percent%"
                prefs.edit().putInt(BilingualImeService.KEY_SIZE, percent).apply()
            }
        )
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
        const val UPDATER_PACKAGE = "com.mirabelle.updater"
        const val RELEASES_URL = "https://github.com/xavilach/mirabelle-keyboard/releases/latest"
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
                if (hasFocus) {
                    scroll.postDelayed({
                        if (!isDestroyed && v.isAttachedToWindow) {
                            scroll.smoothScrollTo(0, topIn(scroll, v) - gap * 4)
                        }
                    }, 300)
                }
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
