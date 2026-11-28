package com.lobbyism.app.core

import java.util.Locale

/**
 * Turns a field-test session into a report Claude can act on: which test,
 * which step, the result, the player's words, every tuned value against its
 * default, the live measurements, build and device. Pure, so it is tested.
 */
object FieldReport {

    enum class Status(val label: String) { OPEN("offen"), OK("passt"), PROBLEM("Problem") }

    data class Input(
        val test: FieldTests.Test,
        val stepIndex: Int,
        val status: Status,
        /** What the player wants changed or noticed, in their own words. */
        val note: String,
        /** Tunable key -> value currently used on the phone. */
        val values: Map<String, Double>,
        /** Tunable key -> value in config.json. */
        val defaults: Map<String, Double>,
        /** Live measurements, already formatted. */
        val readouts: List<String>,
        val build: String,
        val device: String,
    )

    fun title(i: Input): String {
        val note = i.note.lineSequence().firstOrNull()?.trim().orEmpty()
        val tail = if (note.isEmpty()) i.status.label else note.take(60)
        return "Feldtest ${i.test.title}: $tail"
    }

    /**
     * Markdown body. Starts with "@claude" so the repository's Claude workflow picks
     * it up when posted as a GitHub issue.
     */
    fun body(i: Input, mentionClaude: Boolean): String = buildString {
        if (mentionClaude) {
            append("@claude Bitte umsetzen. Lies zuerst CLAUDE.md und die Zeile dieses Feldes in docs/ARCHITECTURE.md.\n")
            append("Geänderte Werte, die sich bewährt haben, in android/app/src/main/assets/config.json übernehmen.\n\n")
        }
        append("## Feldtest: ${i.test.title}\n\n")
        append("**Bereich:** ${i.test.area.label} · **Schritt:** ${i.stepIndex + 1}/${i.test.steps.size} · **Ergebnis:** ${i.status.label}\n\n")
        append("**Ziel:** ${i.test.goal}\n\n")
        append("### Was geändert werden soll\n\n")
        append(if (i.note.isBlank()) "_(keine Notiz)_" else i.note.trim())
        append("\n\n")
        if (i.test.tunables.isNotEmpty()) {
            append("### Werte\n\n| Wert | Key | Handy | config.json |\n|---|---|---|---|\n")
            for (t in i.test.tunables) {
                val v = i.values[t.key]
                val d = i.defaults[t.key]
                val mark = if (v != null && d != null && Math.abs(v - d) > 1e-9) " **geändert**" else ""
                append("| ${t.label} | `${t.key}` | ${fmt(v)} ${t.unit}$mark | ${fmt(d)} ${t.unit} |\n")
            }
            append("\n")
        }
        if (i.readouts.isNotEmpty()) {
            append("### Messwerte im Moment des Berichts\n\n")
            i.readouts.forEach { append("- $it\n") }
            append("\n")
        }
        append("### Beurteilt\n\n")
        i.test.check.forEach { append("- $it\n") }
        append("\n---\nBuild ${i.build} · ${i.device}\n")
    }

    /** Up to four significant digits, no trailing zeros: 1.6, 0.0022, 1280. */
    private fun fmt(v: Double?): String {
        if (v == null) return "\u2013"
        if (v == Math.rint(v)) return v.toLong().toString()
        val s = String.format(Locale.ROOT, "%.4g", v)
        return if ('e' in s || '.' !in s) s else s.trimEnd('0').trimEnd('.')
    }
}
