package ru.screenmirror.receiver

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class TvNotificationPanel(context: Context) : LinearLayout(context) {
    private val items = LinkedHashMap<String, TvNotification>()
    private var streaming = false
    private val list = LinearLayout(context)
    private val empty = TextView(context)
    private val deleteButtons = LinkedHashMap<String, Button>()
    private lateinit var clearButton: Button
    private var focusedNotificationId: String? = null
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    init {
        orientation = VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xF0153454.toInt(), 0xF00A1830.toInt(), 0xF0061226.toInt())).apply {
            cornerRadius = dp(18).toFloat()
            setStroke(dp(2), 0xFF38C8FF.toInt())
        }
        elevation = dp(14).toFloat()
        isFocusable = false
        val header = TextView(context).apply {
            text = "УВЕДОМЛЕНИЯ ТЕЛЕФОНА"
            setTextColor(0xFF8DE8FF.toInt())
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        addView(header, LayoutParams(-1, -2))
        clearButton = Button(context).apply {
            text = "Очистить все"
            isAllCaps = false
            isFocusable = true
            setOnClickListener {
                items.clear()
                focusedNotificationId = null
                render()
                requestFocus()
            }
        }
        addView(clearButton, LayoutParams(-1, -2))
        empty.apply {
            text = "Новых уведомлений пока нет"
            textSize = 13f
            setTextColor(0xFFD4E9F7.toInt())
            setPadding(0, dp(12), 0, dp(8))
        }
        addView(empty, LayoutParams(-1, -2))
        val scroll = ScrollView(context)
        scroll.isFillViewport = true
        scroll.addView(list)
        addView(scroll, LayoutParams(-1, 0, 1f))
        visibility = View.GONE
    }

    fun setStreaming(active: Boolean) {
        streaming = active
        visibility = if (streaming) View.VISIBLE else View.GONE
        render()
    }

    fun accept(item: TvNotification) {
        items[item.id] = item
        // Keep the most recent 30 entries to avoid unbounded growth.
        while (items.size > 30) items.remove(items.keys.first())
        render()
    }

    private fun render() {
        list.removeAllViews()
        deleteButtons.clear()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        visibility = if (streaming) View.VISIBLE else View.GONE
        items.values.toList().asReversed().forEach { item ->
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(dp(9), dp(8), dp(9), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0xDD0A1B31.toInt())
                    setStroke(dp(1), 0xFF287EAE.toInt())
                }
            }
            card.addView(TextView(context).apply {
                text = item.app
                setTextColor(0xFF8DE8FF.toInt())
                textSize = 11f
                maxLines = 1
            })
            if (item.title.isNotBlank()) card.addView(TextView(context).apply {
                text = item.title
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 2
            })
            if (item.text.isNotBlank()) card.addView(TextView(context).apply {
                text = item.text
                setTextColor(0xFFD4E9F7.toInt())
                textSize = 12f
                maxLines = 4
            })
            val delete = Button(context).apply {
                text = "Удалить"
                isAllCaps = false
                isFocusable = true
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) focusedNotificationId = item.id
                }
                setOnClickListener {
                    items.remove(item.id)
                    focusedNotificationId = null
                    render()
                    (deleteButtons.values.firstOrNull() ?: clearButton).requestFocus()
                }
            }
            deleteButtons[item.id] = delete
            card.addView(delete)
            list.addView(card, LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        focusedNotificationId?.let { deleteButtons[it]?.requestFocus() }
    }
}
