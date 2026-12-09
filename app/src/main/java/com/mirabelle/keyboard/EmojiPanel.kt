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
 * for the chosen category, and a bottom bar: ABC (back to letters), the categories, ⌫. The bar
 * is built like the keyboard's bottom row (same height, gaps and widths: ABC lines up with the
 * symbols key, ⌫ with Enter), and leaves the same gap under it for the system ⌄.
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
    private val tabs = LinearLayout(context)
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
        orientation = VERTICAL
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
        grid.numColumns = 8
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = context.getDrawable(android.R.color.transparent)
        grid.adapter = adapter
        grid.setOnItemClickListener { _, view, position, _ ->
            haptic(view)
            onEmoji(items[position])
        }
        // Weights as in layout_qwerty_azerty.xml: three letter rows (3) and the bottom row (1.1).
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 3f))

        tabs.orientation = HORIZONTAL
        tabs.gravity = Gravity.CENTER_VERTICAL
        addView(tabs, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.1f))
        buildTabs()
    }

    /** Opens on Recent if there is any, otherwise on smileys. */
    fun open() {
        select(if (recents().isNotEmpty()) 0 else 1)
    }

    private fun buildTabs() {
        tabs.removeAllViews()
        fun button(label: String, weight: Float, onClick: (View) -> Unit) =
            Button(context, null, 0, R.style.QwertyModKey).apply {
                text = label
                // No margins: the gap is drawn by the inset background, as on the keys.
                background = inset(R.drawable.key_mod_bg)
                setOnClickListener { haptic(it); onClick(it) }
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, weight)
            }
        // ABC 1.5 + the categories 7 + ⌫ 1.5 = 10, like 123 1.5 + , 1 + Space 5 + . 1 + Enter 1.5.
        tabs.addView(button("ABC", 1.5f) { onClose() })
        val tabWeight = 7f / CATEGORIES.size
        CATEGORIES.forEachIndexed { i, (icon, _) ->
            tabs.addView(button(icon, tabWeight) { select(i) }.apply { tag = i; textSize = 18f })
        }
        tabs.addView(button("⌫", 1.5f) { onBackspace() }.apply { textSize = 26f })
    }

    private fun select(index: Int) {
        category = index
        items = if (index == 0) recents() else CATEGORIES[index].second.trim().split(Regex("\\s+"))
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
        for (i in 0 until tabs.childCount) {
            val b = tabs.getChildAt(i) as? Button ?: continue
            val selected = b.tag == index
            b.setTextColor(context.getColor(if (selected) R.color.kb_accent else R.color.kb_text))
            if (b.tag != null) b.background = inset(if (selected) R.drawable.key_bg else R.drawable.key_mod_bg)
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
