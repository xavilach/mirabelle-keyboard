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
 * Emoji picker drawn in the keyboard body, so the keyboard keeps its height. A grid of emoji
 * in the middle, and a column of big category buttons on each side (keys 1.5 wide, like the
 * symbols key and Enter), ending with ABC (back to letters) on the left and ⌫ on the right. The
 * same gap as the keyboard is left under it for the system ⌄.
 * "Recent" holds the last emoji you picked (kept on the phone, never logged).
 */
class EmojiPanel(
    context: Context,
    private val recents: () -> List<String>,
    private val onEmoji: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onClose: () -> Unit,
    private val haptic: (View) -> Unit
) : LinearLayout(context) {

    private val grid = GridView(context)
    private val leftColumn = LinearLayout(context)
    private val rightColumn = LinearLayout(context)
    private val tabs = ArrayList<Button>()
    private var category = 0
    private var items: List<String> = emptyList()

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
        orientation = HORIZONTAL
        setBackgroundColor(context.getColor(R.color.kb_bg))
        val density = resources.displayMetrics.density
        // Same padding as the keys' container (layout_qwerty_azerty.xml).
        setPadding(
            (3 * density).toInt(),
            0,
            (3 * density).toInt(),
            resources.getDimensionPixelSize(R.dimen.kb_bottom_gap)
        )
        isClickable = true
        grid.numColumns = 6
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = context.getDrawable(android.R.color.transparent)
        grid.adapter = adapter
        grid.setOnItemClickListener { _, view, position, _ ->
            haptic(view)
            onEmoji(items[position])
        }
        // Columns 1.5 keys wide, like the symbols key and Enter below them on the keyboard;
        // the emoji take the 7 keys of width in between.
        leftColumn.orientation = VERTICAL
        rightColumn.orientation = VERTICAL
        addView(leftColumn, LayoutParams(0, LayoutParams.MATCH_PARENT, 1.5f))
        addView(grid, LayoutParams(0, LayoutParams.MATCH_PARENT, 7f))
        addView(rightColumn, LayoutParams(0, LayoutParams.MATCH_PARENT, 1.5f))
        buildTabs()
    }

    /** Opens on Recent if there is any, otherwise on smileys. */
    fun open() {
        select(if (recents().isNotEmpty()) 0 else 1)
    }

    private fun buildTabs() {
        leftColumn.removeAllViews()
        rightColumn.removeAllViews()
        tabs.clear()
        fun button(label: String, onClick: (View) -> Unit) =
            Button(context, null, 0, R.style.QwertyModKey).apply {
                text = label
                // No margins: the gap is drawn by the inset background, as on the keys.
                background = inset(R.drawable.key_mod_bg)
                setOnClickListener { haptic(it); onClick(it) }
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            }
        // Half the categories down each side, then ABC at bottom left and ⌫ at bottom right.
        val half = (CATEGORIES.size + 1) / 2
        CATEGORIES.forEachIndexed { i, (icon, _) ->
            val b = button(icon) { select(i) }.apply { tag = i; textSize = 24f }
            tabs.add(b)
            (if (i < half) leftColumn else rightColumn).addView(b)
        }
        leftColumn.addView(button("ABC") { onClose() })
        rightColumn.addView(button("⌫") { onBackspace() }.apply { textSize = 26f })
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
