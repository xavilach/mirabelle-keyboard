package com.mirabelle.keyboard

import android.content.Context
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Emoji picker drawn over the keyboard body and the strip, so the keyboard keeps its height.
 * The mirabelle key (back to letters), ⌫ and Enter stay where they are on the keyboard; the
 * emoji grid fills the middle; category buttons fill the rest of the side columns and the row
 * where the strip was. "Recent" holds the last emoji you picked (kept on the phone, never
 * logged).
 */
class EmojiPanel(
    context: Context,
    private val recents: () -> List<String>,
    private val onEmoji: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onEnter: () -> Unit,
    private val enterLabel: () -> String,
    private val onClose: () -> Unit,
    private val haptic: (View) -> Unit
) : LinearLayout(context) {

    private val grid = GridView(context)
    private val leftColumn = LinearLayout(context)
    private val rightColumn = LinearLayout(context)
    private val bottomRow = LinearLayout(context)
    private val tabs = ArrayList<Button>()
    private var category = 0
    private var items: List<String> = emptyList()
    private lateinit var enterKey: Button

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                textSize = 24f
                setBackgroundResource(R.drawable.chip_bg)
                layoutParams =
                    android.widget.AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, (44 * resources.displayMetrics.density).toInt())
            }
            v.text = items[position]
            return v
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(context.getColor(R.color.kb_bg))
        isClickable = true
        val density = resources.displayMetrics.density
        grid.numColumns = 6
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = context.getDrawable(android.R.color.transparent)
        grid.adapter = adapter
        grid.setOnItemClickListener { _, view, position, _ ->
            haptic(view)
            onEmoji(items[position])
        }
        // The top part has the keys' height and padding (layout_qwerty_azerty.xml), so the
        // mirabelle key, ⌫ and Enter sit exactly where they are on the keyboard. Columns are
        // 1.5 keys wide; the emoji take the 7 keys of width in between.
        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding((3 * density).toInt(), (4 * density).toInt(), (3 * density).toInt(), 0)
        }
        leftColumn.orientation = VERTICAL
        rightColumn.orientation = VERTICAL
        top.addView(leftColumn, LayoutParams(0, LayoutParams.MATCH_PARENT, 1.5f))
        top.addView(grid, LayoutParams(0, LayoutParams.MATCH_PARENT, 7f))
        top.addView(rightColumn, LayoutParams(0, LayoutParams.MATCH_PARENT, 1.5f))
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, resources.getDimensionPixelSize(R.dimen.kb_body_height)))
        bottomRow.orientation = HORIZONTAL
        bottomRow.setPadding((3 * density).toInt(), 0, (3 * density).toInt(), 0)
        addView(bottomRow, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        buildKeys()
    }

    /** Opens on Recent if there is any, otherwise on smileys. */
    fun open() {
        enterKey.text = enterLabel()
        select(if (recents().isNotEmpty()) 0 else 1)
    }

    private fun buildKeys() {
        tabs.clear()
        fun key(style: Int, bg: Int, weight: Float, vertical: Boolean, onClick: (View) -> Unit) =
            KeyButton(context, null, 0, style).apply {
                // No margins: the gap is drawn by the inset background, as on the keys.
                background = inset(bg)
                insetX = BilingualImeService.KEY_GAP_X
                insetY = BilingualImeService.KEY_GAP_Y
                setOnClickListener { haptic(it); onClick(it) }
                layoutParams = if (vertical) {
                    LayoutParams(LayoutParams.MATCH_PARENT, 0, weight)
                } else {
                    LayoutParams(0, LayoutParams.MATCH_PARENT, weight)
                }
            }
        // Rows weigh 1, 1, 1 and 1.1 (the bottom row), as on the keyboard.
        val weights = floatArrayOf(1f, 1f, 1f, 1.1f)
        val sideSlots = (0 until 3).map { leftColumn to weights[it] } + (0 until 2).map { rightColumn to weights[it] }
        CATEGORIES.forEachIndexed { i, (icon, _) ->
            val slot = sideSlots.getOrNull(i)
            val b = key(R.style.QwertyModKey, R.drawable.key_mod_bg, slot?.second ?: 1f, vertical = slot != null) { select(i) }
                .apply { text = icon; tag = i; textSize = 24f }
            tabs.add(b)
            (slot?.first ?: bottomRow).addView(b)
        }
        leftColumn.addView(
            key(R.style.QwertyModKey, R.drawable.key_mod_bg, weights[3], vertical = true) { onClose() }.apply {
                centerIcon = context.getDrawable(R.drawable.ic_key_plum)
                cornerHint = "☺\uFE0E"
                contentDescription = "Back to letters"
            }
        )
        rightColumn.addView(
            key(R.style.QwertyModKey, R.drawable.key_mod_bg, weights[2], vertical = true) { onBackspace() }
                .apply { text = "⌫"; textSize = 26f }
        )
        enterKey = key(R.style.QwertyKey, R.drawable.key_enter_bg, weights[3], vertical = true) { onEnter() }.apply {
            setTextColor(context.getColor(R.color.kb_on_accent))
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        rightColumn.addView(enterKey)
    }

    private fun select(index: Int) {
        category = index
        items = if (index == 0) recents() else CATEGORIES[index].second.trim().split(Regex("\\s+"))
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
        for (b in tabs) {
            val selected = b.tag == index
            b.setTextColor(context.getColor(if (selected) R.color.kb_accent else R.color.kb_text))
            b.background = inset(if (selected) R.drawable.key_bg else R.drawable.key_mod_bg)
        }
    }

    private fun inset(res: Int) = InsetDrawable(
        context.getDrawable(res),
        BilingualImeService.KEY_GAP_X,
        BilingualImeService.KEY_GAP_Y,
        BilingualImeService.KEY_GAP_X,
        BilingualImeService.KEY_GAP_Y
    )

    companion object {
        /** (tab icon, emoji separated by spaces). Index 0 is Recent, filled at run time. Emoji 12 or older, so the Pixel 7 Pro font has them all. */
        val CATEGORIES: List<Pair<String, String>> = listOf(
            "🕘" to "",
            "😀" to """
                😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔
                🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓
                🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿
                💀 💩 🤡 👻 👽 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾
            """,
            "👋" to """
                👋 🤚 🖐 ✋ 🖖 👌 🤏 ✌ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍
                💪 🦵 🦶 👂 👃 🧠 👀 👁 👅 👄 💋 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 🙍 🙎 🙅 🙆 💁 🙋 🙇 🤦 🤷
                👮 🕵 💂 👷 🤴 👸 👳 👲 🧕 🤵 👰 🤰 🤱 👼 🎅 🤶 🧙 🧚 🧛 🧜 🧝 🧞 🧟 💆 💇 🚶 🏃 💃 🕺 👯
                👪 👫 👬 👭 💏 💑
            """,
            "❤" to """
                ❤ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣ 💕 💞 💓 💗 💖 💘 💝 💟 ☮ ✝ ☪ 🕉 ☸ ✡ 🔯 ☯ ☦ 🛐 ⛎
                ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ 🆔 ⚛ ☢ ☣ 📴 📳 ✴ 🆚 💮 🉐 ㊙ ㊗ 🅰 🅱 🆎 🆑 🅾 🆘
                ❌ ⭕ 🛑 ⛔ 📛 🚫 💯 💢 ♨ 🚷 🚯 🚳 🚱 🔞 📵 🚭 ❗ ❕ ❓ ❔ ‼ ⁉ 🔅 🔆 ⚠ 🚸 🔱 ⚜ 🔰 ♻
                ✅ ❇ ✳ ❎ 🌐 💠 Ⓜ 🌀 💤 🏧 🚾 ♿ 🅿 ➕ ➖ ➗ ✖ ♾ 💲 💱 ™ © ® 〰 ➰ ➿ 🔚 🔙 🔛 🔝
                🔜 ✔ ☑ 🔘 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🟤 🔺 🔻 🔸 🔹 🔶 🔷 🔳 🔲 ▪ ▫ ◾ ◽ ◼ ◻ ⬛ ⬜ 🔈
            """,
            "🐶" to """
                🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐽 🐸 🐵 🙈 🙉 🙊 🐒 🐔 🐧 🐦 🐤 🐣 🐥 🦆 🦅 🦉 🦇
                🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🦟 🦗 🕷 🦂 🐢 🐍 🦎 🦖 🦕 🐙 🦑 🦐 🦞 🦀 🐡 🐠 🐟 🐬 🐳 🐋
                🦈 🐊 🐅 🐆 🦓 🦍 🐘 🦛 🦏 🐪 🐫 🦒 🦘 🐃 🐂 🐄 🐎 🐖 🐏 🐑 🦙 🐐 🦌 🐕 🐩 🐈 🐓 🦃 🦚 🦜
                🦢 🕊 🐇 🦝 🦡 🐁 🐀 🐿 🦔 🐾 🐉 🐲 🌵 🎄 🌲 🌳 🌴 🌱 🌿 ☘ 🍀 🎍 🎋 🍃 🍂 🍁 🍄 🐚 🌾 💐
                🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌛 🌜 🌚 🌕 🌖 🌗 🌘 🌑 🌒 🌓 🌔 🌙 🌎 🌍 🌏 💫 ⭐ 🌟 ✨ ⚡ ☄
                💥 🔥 🌪 🌈 ☀ 🌤 ⛅ 🌥 ☁ 🌦 🌧 ⛈ 🌩 🌨 ❄ ☃ ⛄ 🌬 💨 💧 💦 ☔ ☂ 🌊 🌫
            """,
            "🍕" to """
                🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌶 🌽 🥕 🥔 🍠 🥐 🥯 🍞
                🥖 🥨 🧀 🥚 🍳 🥞 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🥙 🌮 🌯 🥗 🥘 🥫 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍤 🍙
                🍚 🍘 🍥 🥠 🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 🌰 🥜 🍯 🥛 🍼 ☕ 🍵 🥤 🍶 🍺
                🍻 🥂 🍷 🥃 🍸 🍹 🍾 🥄 🍴 🍽 🥣 🥡 🥢 🧂
            """,
            "⚽" to """
                ⚽ 🏀 🏈 ⚾ 🥎 🎾 🏐 🏉 🥏 🎱 🏓 🏸 🏒 🏑 🥍 🏏 🥅 ⛳ 🏹 🎣 🥊 🥋 🎽 🛹 🛷 ⛸ 🥌 🎿 ⛷ 🏂
                🏋 🤼 🤸 ⛹ 🤺 🤾 🏌 🏇 🧘 🏄 🏊 🤽 🚣 🧗 🚵 🚴 🏆 🥇 🥈 🥉 🏅 🎖 🏵 🎗 🎫 🎟 🎪 🤹 🎭 🎨
                🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🎻 🎲 🧩 ♟ 🎯 🎳 🎮 🎰 🚗 🚕 🚙 🚌 🚎 🏎 🚓 🚑 🚒 🚐 🚚 🚛 🚜
                🛴 🚲 🛵 🏍 🚨 🚔 🚍 🚘 🚖 🚡 🚠 🚟 🚃 🚋 🚞 🚝 🚄 🚅 🚈 🚂 🚆 🚇 🚊 🚉 ✈ 🛫 🛬 🛩 💺 🛰
                🚀 🛸 🚁 🛶 ⛵ 🚤 🛥 🛳 ⛴ 🚢 ⚓ ⛽ 🚧 🚦 🚥 🚏 🗺 🗿 🗽 🗼 🏰 🏯 🏟 🎡 🎢 🎠 ⛲ ⛱ 🏖 🏝
                🏜 🌋 ⛰ 🏔 🗻 🏕 ⛺ 🏠 🏡 🏘 🏚 🏗 🏭 🏢 🏬 🏣 🏤 🏥 🏦 🏨 🏪 🏫 🏩 💒 🏛 ⛪ 🕌 🕍 🕋 ⛩
            """,
            "💡" to """
                ⌚ 📱 📲 💻 ⌨ 🖥 🖨 🖱 🖲 🕹 🗜 💽 💾 💿 📀 📼 📷 📸 📹 🎥 📽 🎞 📞 ☎ 📟 📠 📺 📻 🎙 🎚
                🎛 🧭 ⏱ ⏲ ⏰ 🕰 ⌛ ⏳ 📡 🔋 🔌 💡 🔦 🕯 🧯 🛢 💸 💵 💴 💶 💷 💰 💳 🧾 💎 ⚖ 🔧 🔨 ⚒ 🛠
                ⛏ 🔩 ⚙ 🧱 ⛓ 🧲 🔫 💣 🧨 🔪 🗡 ⚔ 🛡 🚬 ⚰ ⚱ 🏺 🔮 📿 🧿 💈 ⚗ 🔭 🔬 🕳 💊 💉 🧬 🦠 🧫
                🧪 🌡 🧹 🧺 🧻 🚽 🚰 🚿 🛁 🛀 🧼 🧽 🧴 🛎 🔑 🗝 🚪 🛋 🛏 🛌 🧸 🖼 🛍 🛒 🎁 🎈 🎏 🎀 🎊 🎉
                🎎 🏮 🎐 🧧 ✉ 📩 📨 📧 💌 📥 📤 📦 🏷 📪 📫 📬 📭 📮 📯 📜 📃 📄 📑 🧾 📊 📈 📉 🗒 🗓 📆
                📅 🗑 📇 🗃 🗳 🗄 📋 📁 📂 🗂 🗞 📰 📓 📔 📒 📕 📗 📘 📙 📚 📖 🔖 🧷 🔗 📎 🖇 📐 📏 🧮 📌
                📍 ✂ 🖊 🖋 ✒ 🖌 🖍 📝 ✏ 🔍 🔎 🔏 🔐 🔒 🔓
            """
        )
    }
}
