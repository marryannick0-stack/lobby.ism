package com.lobbyism.app.ui.workshop

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import com.lobbyism.app.core.FieldTests
import com.lobbyism.app.ui.theme.Theme

/**
 * The layer that guides a field test while the camera runs: which step,
 * what to do now, live measurements, and the tools (values, change request).
 *
 * Tapping the header folds the card to one line so it never hides what is
 * being tested. Stateless: [render] shows a test and step, [setReadouts]
 * only rewrites the measurement lines (called twice per second).
 */
class FieldTestCard(
    context: Context,
    private val onPrev: () -> Unit,
    private val onNext: () -> Unit,
    private val onValues: () -> Unit,
    private val onChange: () -> Unit,
    private val onClose: () -> Unit,
) : LinearLayout(context) {

    private val header = Theme.monoText(context, 11f, bold = true, color = Theme.AMBER).apply { letterSpacing = 0.15f }
    private val title = Theme.monoText(context, 15f, bold = true)
    private val step = Theme.monoText(context, 15f).apply { setLineSpacing(0f, 1.3f) }
    private val readouts = Theme.monoText(context, 12f, bold = true, color = Theme.PHOSPHOR_DIM).apply { setLineSpacing(0f, 1.2f) }
    private val body = LinearLayout(context).apply { orientation = VERTICAL }

    private val prev = small("◂").apply { contentDescription = "Schritt zurück"; setOnClickListener { onPrev() } }
    private val next = small("WEITER ▸").apply { setOnClickListener { onNext() } }
    private val values = small("WERTE").apply { setOnClickListener { onValues() } }
    private val change = small("ÄNDERN").apply { contentDescription = "Änderungswunsch an Claude"; setOnClickListener { onChange() } }
    private val close = small("✕").apply { contentDescription = "Feldtest beenden"; setOnClickListener { onClose() } }

    private var collapsed = false

    init {
        orientation = VERTICAL
        background = Theme.panel(context, strong = true)
        val p = Theme.dp(context, 14)
        setPadding(p, Theme.dp(context, 10), p, Theme.dp(context, 10))
        isClickable = true // touches on the card do not reach the camera view

        val head = LinearLayout(context).apply {
            orientation = VERTICAL
            isClickable = true
            setOnClickListener { collapsed = !collapsed; applyCollapsed() }
            addView(header)
            addView(title)
        }
        addView(head)

        body.addView(step, gap(8))
        body.addView(readouts, gap(8))
        body.addView(row(prev to 0f, next to 1f), gap(10))
        body.addView(row(values to 1f, change to 1f, close to 0f), gap(6))
        addView(body)
    }

    fun render(test: FieldTests.Test, stepIndex: Int, startCollapsed: Boolean? = null) {
        if (startCollapsed != null) collapsed = startCollapsed
        val last = stepIndex >= test.steps.size - 1
        title.text = test.title
        step.text = test.steps[stepIndex.coerceIn(0, test.steps.size - 1)]
        next.text = if (last) "BEWERTEN ▸" else "WEITER ▸"
        prev.isEnabled = stepIndex > 0
        prev.alpha = if (stepIndex > 0) 1f else 0.35f
        values.visibility = if (test.tunables.isEmpty()) View.GONE else View.VISIBLE
        headerText = "FELDTEST · SCHRITT ${stepIndex + 1}/${test.steps.size} · ${test.area.label}"
        applyCollapsed()
    }

    fun setReadouts(lines: List<String>) {
        val t = lines.joinToString("\n")
        if (readouts.text.toString() != t) readouts.text = t
        readouts.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
    }

    private var headerText = ""

    private fun applyCollapsed() {
        body.visibility = if (collapsed) View.GONE else View.VISIBLE
        header.text = headerText + if (collapsed) "  ▾ ÖFFNEN" else "  ▴"
    }

    private fun small(label: String): Button = Theme.signalButton(context, label, 12.5f).apply {
        setPadding(Theme.dp(context, 12), 0, Theme.dp(context, 12), 0)
    }

    private fun row(vararg items: Pair<View, Float>) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        items.forEachIndexed { i, (v, weight) ->
            val w = if (weight > 0f) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
            addView(v, LayoutParams(w, Theme.dp(context, 44), weight).apply { if (i > 0) leftMargin = Theme.dp(context, 8) })
        }
    }

    private fun gap(topDp: Int) =
        LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Theme.dp(context, topDp) }
}
