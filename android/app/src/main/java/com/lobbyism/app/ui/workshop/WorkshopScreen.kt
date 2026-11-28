package com.lobbyism.app.ui.workshop

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.lobbyism.app.core.FieldReport
import com.lobbyism.app.core.FieldTests
import com.lobbyism.app.ui.theme.Theme

/**
 * The workshop: every field test as one entry, grouped by where it happens.
 * Status is a glyph AND a word (art constraint 12: never colour alone):
 *   ○ OFFEN   ✓ PASST   ✗ PROBLEM
 *
 * Stateless: [render] gets everything it shows; taps go back as callbacks.
 */
class WorkshopScreen(
    context: Context,
    private val onPick: (FieldTests.Test) -> Unit,
    private val onBack: () -> Unit,
    private val onResetValues: () -> Unit,
) : FrameLayout(context) {

    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val p = Theme.dp(context, 20)
        setPadding(p, Theme.dp(context, 28), p, Theme.dp(context, 28))
    }

    init {
        setBackgroundColor(Theme.INK)
        isClickable = true
        addView(ScrollView(context).apply { addView(list) }, Theme.matchParent())
    }

    /** [results]: last result per test id. [changedKeys]: values that differ from config.json on this phone. */
    fun render(results: Map<String, FieldReport.Status>, changedKeys: Set<String>) {
        list.removeAllViews()
        list.addView(Theme.monoText(context, 22f, bold = true).apply { text = "WERKSTATT"; letterSpacing = 0.12f })
        list.addView(
            Theme.monoText(context, 12.5f, color = Theme.PHOSPHOR_DIM).apply {
                text = "Wähle einen Punkt. Ich führe dich Schritt für Schritt durch, live vor Ort. " +
                    "Was dir auffällt, schreibst du mit ÄNDERN direkt an Claude."
                setLineSpacing(0f, 1.25f)
            },
            params(top = 6, bottom = 22),
        )
        val done = results.values.count { it == FieldReport.Status.OK }
        list.addView(
            Theme.monoText(context, 11f, bold = true, color = Theme.PHOSPHOR_DIM).apply {
                text = "$done VON ${FieldTests.all.size} PASSEN"
                letterSpacing = 0.2f
            },
            params(bottom = 14),
        )

        for (area in FieldTests.Area.values()) {
            list.addView(
                Theme.monoText(context, 11f, bold = true, color = Theme.AMBER).apply { text = "▸ ${area.label}"; letterSpacing = 0.25f },
                params(top = 10, bottom = 8),
            )
            FieldTests.all.filter { it.area == area }.forEach { t ->
                val changed = t.tunables.count { it.key in changedKeys }
                list.addView(entry(t, results[t.id] ?: FieldReport.Status.OPEN, changed), params(bottom = 10))
            }
        }

        if (changedKeys.isNotEmpty()) {
            list.addView(
                Theme.signalButton(context, "ALLE WERTE ZURÜCKSETZEN (${changedKeys.size})", 12f).apply { setOnClickListener { onResetValues() } },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 48)).apply { topMargin = Theme.dp(context, 18) },
            )
        }
        list.addView(
            Theme.signalButton(context, "◂  ZURÜCK ZUM START").apply { setOnClickListener { onBack() } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 52)).apply { topMargin = Theme.dp(context, 12) },
        )
    }

    private fun entry(t: FieldTests.Test, status: FieldReport.Status, changedValues: Int) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        background = Theme.panel(context)
        val p = Theme.dp(context, 14)
        setPadding(p, p, p, p)
        isClickable = true
        isFocusable = true
        setOnClickListener { onPick(t) }
        val (glyph, word) = when (status) {
            FieldReport.Status.OPEN -> "○" to "OFFEN"
            FieldReport.Status.OK -> "✓" to "PASST"
            FieldReport.Status.PROBLEM -> "✗" to "PROBLEM"
        }
        contentDescription = "${t.title}. $word."
        addView(
            Theme.monoText(context, 20f, bold = true, color = if (status == FieldReport.Status.PROBLEM) Theme.AMBER else Theme.PHOSPHOR)
                .apply { text = glyph; gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(Theme.dp(context, 30), ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(Theme.monoText(context, 15f, bold = true).apply { text = t.title })
        column.addView(Theme.monoText(context, 12f, color = Theme.PHOSPHOR_DIM).apply { text = t.goal; maxLines = 2 })
        val tags = buildList {
            add(word)
            add("${t.steps.size} SCHRITTE")
            if (t.tunables.isNotEmpty()) add("${t.tunables.size} WERTE")
            if (changedValues > 0) add("$changedValues GEÄNDERT")
        }
        column.addView(
            Theme.monoText(context, 10.5f, bold = true, color = Theme.PHOSPHOR_DIM).apply { text = tags.joinToString(" · "); letterSpacing = 0.1f },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Theme.dp(context, 6) },
        )
        addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun params(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Theme.dp(context, top)
            bottomMargin = Theme.dp(context, bottom)
        }
}
