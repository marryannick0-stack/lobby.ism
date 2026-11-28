package com.lobbyism.app.ui.workshop

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.TextView
import com.lobbyism.app.core.FieldReport
import com.lobbyism.app.core.FieldTests
import com.lobbyism.app.data.WorkshopStore
import com.lobbyism.app.net.SyncEngine
import com.lobbyism.app.ui.Dialogs
import com.lobbyism.app.ui.GameLoop
import com.lobbyism.app.ui.theme.Theme
import org.json.JSONObject
import java.util.Locale

/**
 * State holder of the workshop: the test list, the running test, value tuning
 * and change requests to Claude.
 *
 * Flow:
 *   start screen ─▶ WERKSTATT list ─▶ pick a test ─▶ mode starts (DRAUSSEN / DRINNEN)
 *        ▲                ▲                              │ card guides step by step
 *        │                └──── ✕ or rating ◀────────────┘
 *        └──── ZURÜCK
 *
 * New values need a restart because every part reads [com.lobbyism.app.core.Config]
 * once when it is built. The running test and its step are stored first, so the
 * restart lands back in the same step.
 */
class WorkshopController(
    private val activity: Activity,
    private val store: WorkshopStore,
    private val dialogs: Dialogs,
    private val host: Host,
) {
    /** What the workshop needs from the screen around it. */
    interface Host {
        fun startOutdoor(withTutorial: Boolean)
        fun startHome()
        fun showStartScreen()
        fun diagnostics(): GameLoop.Diagnostics?
        fun buildLabel(): String
        /** GitHub repository "owner/name" for change requests. */
        val feedbackRepo: String
    }

    val screen = WorkshopScreen(activity, ::pick, ::backToStart, ::resetAllValues)
    val card = FieldTestCard(activity, ::prevStep, ::nextStep, ::showValues, { requestChange(null) }, ::closeTest)

    /** True while the player is inside the workshop (list open or a test running). */
    var isOpen = false
        private set

    private val defaults: JSONObject = com.lobbyism.app.data.ConfigLoader.assetJson(activity) ?: JSONObject()
    private val main = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            val t = activeTest() ?: return
            card.setReadouts(readouts(t, forReport = false))
            main.postDelayed(this, READOUT_PERIOD_MS)
        }
    }

    init {
        screen.visibility = View.GONE
        card.visibility = View.GONE
    }

    // ------------------------------------------------------------ navigation

    fun open() {
        isOpen = true
        showList()
    }

    /**
     * Called when the app returns to the menu (back key, ◂). Inside the workshop the
     * list replaces the start screen. Returns true if the workshop took over.
     */
    fun onMenu(): Boolean {
        hideCard()
        if (!isOpen) return false
        store.activeTestId = null
        showList()
        return true
    }

    /** Back key on the list: leave the workshop. Returns false if it was not open. */
    fun leave(): Boolean {
        if (!isOpen) return false
        backToStart()
        return true
    }

    /** Where the card sits: below the HUD status lines, where the tutorial card would be. */
    fun cardParams() = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        .apply { setMargins(dp(Theme.EDGE_DP), dp(CARD_TOP_DP), dp(Theme.EDGE_DP), 0) }

    /**
     * The tutorial test brings its own card at the top, so the test card moves down
     * above the action buttons for it.
     */
    private fun placeCard(belowTutorial: Boolean) {
        val p = card.layoutParams as? FrameLayout.LayoutParams ?: return
        p.gravity = if (belowTutorial) Gravity.BOTTOM else Gravity.TOP
        p.topMargin = if (belowTutorial) 0 else dp(CARD_TOP_DP)
        p.bottomMargin = if (belowTutorial) dp(CARD_BOTTOM_DP) else 0
        card.layoutParams = p
    }

    private fun dp(v: Int) = Theme.dp(activity, v)

    /** After a restart that applied new values: back into the running test, same step. */
    fun resumeIfRunning() {
        val t = activeTest() ?: return
        isOpen = true
        launch(t, store.activeStep)
        dialogs.toast("Neue Werte aktiv. Weiter mit Schritt ${store.activeStep + 1}.")
    }

    private fun showList() {
        screen.render(results(), changedKeys())
        screen.visibility = View.VISIBLE
    }

    private fun backToStart() {
        isOpen = false
        screen.visibility = View.GONE
        host.showStartScreen()
    }

    private fun pick(t: FieldTests.Test) {
        store.activeTestId = t.id
        launch(t, 0)
    }

    private fun launch(t: FieldTests.Test, step: Int) {
        store.activeStep = step
        screen.visibility = View.GONE
        when (t.area) {
            FieldTests.Area.HOME -> host.startHome()
            FieldTests.Area.OUTDOOR -> host.startOutdoor(withTutorial = t.runsTutorial)
        }
        // The tutorial brings its own card: start folded and out of its way.
        placeCard(belowTutorial = t.runsTutorial)
        card.render(t, step, startCollapsed = t.runsTutorial)
        card.visibility = View.VISIBLE
        main.removeCallbacks(refresh)
        main.post(refresh)
    }

    private fun hideCard() {
        main.removeCallbacks(refresh)
        card.visibility = View.GONE
    }

    private fun closeTest() {
        store.activeTestId = null
        hideCard()
        host.showStartScreen() // leaves the mode; onMenu() then shows the list
    }

    private fun prevStep() {
        val t = activeTest() ?: return
        store.activeStep = (store.activeStep - 1).coerceAtLeast(0)
        card.render(t, store.activeStep)
    }

    private fun nextStep() {
        val t = activeTest() ?: return
        if (store.activeStep >= t.steps.size - 1) {
            rate(t)
            return
        }
        store.activeStep += 1
        card.render(t, store.activeStep)
    }

    // ----------------------------------------------------------------- rating

    private fun rate(t: FieldTests.Test) {
        dialogs.choose(
            "Wie war's? · ${t.title}",
            listOf(
                "✓  Passt so",
                "✗  Problem: beschreiben und an Claude",
                "○  Später weiter",
            ),
        ) { which ->
            when (which) {
                0 -> {
                    save(t, FieldReport.Status.OK, store.result(t.id)?.note.orEmpty())
                    closeTest()
                }
                1 -> requestChange(FieldReport.Status.PROBLEM)
                else -> closeTest()
            }
        }
    }

    // ------------------------------------------------- change request to Claude

    /**
     * The "context window": the player writes what should change in plain words.
     * It is sent as a GitHub issue that starts with "@claude"; the repository's
     * Claude workflow then implements it on a branch and opens a pull request.
     */
    private fun requestChange(status: FieldReport.Status?) {
        val t = activeTest() ?: return
        dialogs.textInput(
            title = "ÄNDERN · ${t.title}",
            message = "Schreib einfach, was anders sein soll. Schritt, Werte und Messwerte hänge ich automatisch an." +
                "\n\n" + t.check.joinToString("\n") { "\u2022 $it" },
            hint = "z. B. Rastet zu schnell ein, die Ticks spürt man kaum",
            maxChars = NOTE_MAX_CHARS,
            confirm = "Weiter",
        ) { note ->
            if (note.isEmpty()) return@textInput
            val finalStatus = status ?: store.result(t.id)?.status?.takeIf { it != FieldReport.Status.OK } ?: FieldReport.Status.PROBLEM
            save(t, finalStatus, note)
            dialogs.choose(
                "Wohin damit?",
                listOf("An Claude senden (GitHub, öffentlich lesbar)", "Nur auf dem Handy speichern"),
            ) { which -> if (which == 0) sendToClaude(t, finalStatus, note) }
        }
    }

    private fun sendToClaude(t: FieldTests.Test, status: FieldReport.Status, note: String) {
        val input = FieldReport.Input(
            test = t,
            stepIndex = store.activeStep,
            status = status,
            note = note,
            values = currentValues(t),
            defaults = defaultValues(t),
            readouts = readouts(t, forReport = true),
            build = host.buildLabel(),
            device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
        )
        val body = FieldReport.body(input, mentionClaude = true)
        // Clipboard as fallback, e.g. if the browser is not signed in to GitHub.
        (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("LOBBYISM Feldtest", body))
        val uri = Uri.parse("https://github.com/${host.feedbackRepo}/issues/new").buildUpon()
            .appendQueryParameter("title", FieldReport.title(input))
            .appendQueryParameter("body", body.take(ISSUE_BODY_MAX_CHARS))
            .build()
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
            dialogs.toast("Im Browser auf „Create“ tippen. Claude baut es dann und meldet sich im Issue.")
        } catch (e: Exception) {
            dialogs.toast("Kein Browser gefunden. Bericht ist in der Zwischenablage.")
        }
    }

    // ------------------------------------------------------------------ values

    private fun showValues() {
        val t = activeTest() ?: return
        if (t.tunables.isEmpty()) return
        val now = currentValues(t)
        val chosen = HashMap(now)
        val views = ArrayList<View>()
        views.add(
            Theme.monoText(activity, 12f, color = 0xFF555555.toInt()).apply {
                text = "Schieben, dann ANWENDEN. Die App startet kurz neu und macht hier weiter."
            },
        )
        for (u in t.tunables) {
            val label = TextView(activity).apply { setPadding(0, Theme.dp(activity, 14), 0, 0) }
            fun show(v: Double) {
                val d = defaultValues(t)[u.key]
                label.text = "${u.label}: ${fmt(v)} ${u.unit}" + if (d != null && Math.abs(d - v) > 1e-9) "   (Standard ${fmt(d)})" else ""
            }
            show(chosen[u.key] ?: u.min)
            val bar = SeekBar(activity).apply {
                max = u.steps
                progress = u.positionOf(chosen[u.key] ?: u.min)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                        chosen[u.key] = u.valueAt(p)
                        show(u.valueAt(p))
                    }
                    override fun onStartTrackingTouch(s: SeekBar) = Unit
                    override fun onStopTrackingTouch(s: SeekBar) = Unit
                })
            }
            views.add(label)
            views.add(bar)
        }
        var dialog: android.app.AlertDialog? = null
        views.add(
            android.widget.Button(activity).apply {
                text = "Alle auf Standard"
                setOnClickListener {
                    dialog?.dismiss()
                    store.clearOverrides(t.tunables.map { it.key })
                    restart()
                }
            },
        )
        dialog = dialogs.form("WERTE · ${t.title}", views, confirm = "Anwenden", dismiss = "Abbrechen") {
            if (chosen == now) return@form
            store.setOverrides(chosen, defaultValues(t))
            restart()
        }
    }

    private fun resetAllValues() {
        dialogs.confirm(
            "Alle Werte zurücksetzen?",
            "Alle auf dem Handy geänderten Werte gehen zurück auf config.json. Die App startet neu.",
            "Zurücksetzen",
        ) {
            store.clearOverrides()
            store.activeTestId = null
            restart()
        }
    }

    /** Rebuilds every part with the new config; [resumeIfRunning] continues the test. */
    private fun restart() = activity.recreate()

    // ----------------------------------------------------------------- helpers

    private fun activeTest(): FieldTests.Test? = store.activeTestId?.let(FieldTests::byId)

    private fun defaultValues(t: FieldTests.Test): Map<String, Double> =
        t.tunables.mapNotNull { u -> defaults.optDouble(u.key, Double.NaN).takeIf { !it.isNaN() }?.let { u.key to it } }.toMap()

    private fun currentValues(t: FieldTests.Test): Map<String, Double> {
        val o = store.overrides()
        return defaultValues(t).mapValues { (k, d) -> o.optDouble(k, d) }
    }

    private fun changedKeys(): Set<String> {
        val o = store.overrides()
        return o.keys().asSequence().toSet()
    }

    private fun results(): Map<String, FieldReport.Status> =
        FieldTests.all.mapNotNull { t -> store.result(t.id)?.let { t.id to it.status } }.toMap()

    private fun save(t: FieldTests.Test, status: FieldReport.Status, note: String) =
        store.saveResult(t.id, WorkshopStore.Result(status, note, System.currentTimeMillis(), host.buildLabel()))

    /**
     * Live measurement lines. [forReport] leaves out home-base details (station
     * names are private and never leave the phone) and never contains a position.
     */
    private fun readouts(t: FieldTests.Test, forReport: Boolean): List<String> {
        val d = host.diagnostics()
        val h = d?.hud
        return t.readouts.map { r ->
            when (r) {
                FieldTests.Readout.FPS -> if (d == null) "FPS –" else "FPS ${d.fps.toInt()}"
                FieldTests.Readout.GPS -> when {
                    h == null -> "GPS –"
                    !h.gpsEnabled -> "GPS AUS"
                    !h.hasFix -> "GPS SUCHT"
                    else -> "GPS ±${h.accuracyM.toInt()} M"
                }
                FieldTests.Readout.HEADING -> when {
                    h == null -> "NORD –"
                    h.headingReady -> "NORD FIX · ${(h.headingConfidence * 100).toInt()} %"
                    else -> "NORD LERNT · ${(h.headingConfidence * 100).toInt()} %"
                }
                FieldTests.Readout.LOCK -> h?.focusLock?.let { "LOCK ${(it * 100).toInt()} %" } ?: "LOCK – NICHTS IM FADENKREUZ"
                FieldTests.Readout.NEAREST -> h?.nearestM?.let { "NÄCHSTER ${fmt1(it)} M · ${h.nodesInRange} IN REICHWEITE" } ?: "NÄCHSTER –"
                FieldTests.Readout.MARKER -> d?.markerLine ?: "MARKER – NUR IN DER HOME-BASE"
                FieldTests.Readout.STATION -> when {
                    forReport -> "STATION: ${if (h?.homeLines?.firstOrNull()?.contains("AUSGERICHTET") == true) "ausgerichtet" else "nicht ausgerichtet"}"
                    else -> h?.homeLines?.firstOrNull() ?: "STATION –"
                }
                FieldTests.Readout.BATTERY -> battery()
                FieldTests.Readout.SYNC -> when (h?.sync) {
                    null -> "SERVER –"
                    SyncEngine.Status.LOCAL_ONLY -> "SERVER: NUR LOKAL"
                    SyncEngine.Status.OK -> "SERVER OK · ${h.unsynced} WARTEN"
                    SyncEngine.Status.ERROR -> "SERVER NICHT ERREICHBAR · ${h.unsynced} WARTEN"
                }
            }
        }
    }

    /** Battery level and temperature from the sticky system broadcast; no receiver stays registered. */
    private fun battery(): String {
        val i = activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return "AKKU –"
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val tenthC = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val temp = if (tenthC == Int.MIN_VALUE) "" else " · ${fmt1(tenthC / 10.0)} °C"
        return "AKKU ${level * 100 / scale} %$temp"
    }

    private fun fmt(v: Double): String =
        if (v == Math.rint(v)) v.toLong().toString() else String.format(Locale.GERMANY, "%.4g", v).trimEnd('0').trimEnd(',')

    private fun fmt1(v: Double) = String.format(Locale.GERMANY, "%.1f", v)

    private companion object {
        const val READOUT_PERIOD_MS = 500L
        const val CARD_TOP_DP = 128
        const val CARD_BOTTOM_DP = 150
        const val NOTE_MAX_CHARS = 1500
        /** GitHub rejects very long URLs; the full report is in the clipboard anyway. */
        const val ISSUE_BODY_MAX_CHARS = 6000
    }
}
