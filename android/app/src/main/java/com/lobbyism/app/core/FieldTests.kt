package com.lobbyism.app.core

/**
 * The field-test catalogue: every part of LOBBYISM that has to be checked,
 * tuned or discussed on a real phone in a real place.
 *
 * Each test says WHAT we are building, WHERE to go, WHAT to do step by step,
 * WHAT to judge, which values can be tuned live, and which measurements the
 * test card shows. Adding a test = adding an entry here; the workshop screen
 * and the report pick it up automatically.
 */
object FieldTests {

    enum class Area(val label: String) { OUTDOOR("DRAUSSEN"), HOME("DRINNEN") }

    /** Live measurements a test card can show. */
    enum class Readout { FPS, GPS, HEADING, LOCK, NEAREST, MARKER, STATION, BATTERY, SYNC }

    /**
     * A value from config.json that can be changed on the phone.
     * [key] is the exact top-level key in config.json.
     */
    data class Tunable(
        val key: String,
        val label: String,
        val min: Double,
        val max: Double,
        val step: Double,
        val unit: String,
    ) {
        /** Number of slider positions. */
        val steps: Int get() = Math.round((max - min) / step).toInt()

        fun valueAt(position: Int): Double = min + position.coerceIn(0, steps) * step

        fun positionOf(value: Double): Int = Math.round((value - min) / step).toInt().coerceIn(0, steps)
    }

    data class Test(
        val id: String,
        val title: String,
        val area: Area,
        /** What this builds or proves, in one or two sentences. */
        val goal: String,
        val steps: List<String>,
        /** What to judge at the end. */
        val check: List<String>,
        val tunables: List<Tunable> = emptyList(),
        val readouts: List<Readout> = emptyList(),
        /** Starts the guided tutorial walk with the test. */
        val runsTutorial: Boolean = false,
    )

    val all: List<Test> = listOf(
        Test(
            id = "camera",
            title = "Kamerabild und Sichtfeld",
            area = Area.HOME,
            goal = "Virtuelles muss deckungsgleich auf der echten Welt liegen. Der Raum-Marker ist das genaueste Lineal dafür.",
            steps = listOf(
                "Seite 1 der Marker-Vorlage flach an die Wand kleben (Augenhöhe).",
                "Station wählen. Aus 1 m Abstand auf den Marker zielen.",
                "Der helle Rahmen muss genau auf der Kante des schwarzen Quadrats liegen.",
                "Handy langsam nach links, rechts, oben, unten schwenken: Der Rahmen muss kleben bleiben.",
                "Abstand mit dem Maßband prüfen und mit der Anzeige vergleichen.",
            ),
            check = listOf("Rahmen deckungsgleich?", "Rahmen verdreht oder gespiegelt?", "Abstand stimmt auf ±5 cm?"),
            readouts = listOf(Readout.MARKER, Readout.FPS),
        ),
        Test(
            id = "lock",
            title = "Gyro-Lock: das Gefühl",
            area = Area.HOME,
            goal = "Das binäre Gate aus dem GDD: Fühlt sich das Einrasten gut an? Ohne gutes Lock-Gefühl kein Spiel.",
            steps = listOf(
                "Station wählen, ausrichten, eine Notiz platzieren.",
                "Wegschauen, dann mit dem Fadenkreuz draufhalten, bis es einrastet.",
                "Zehnmal wiederholen, mal schnell, mal langsam, mal aus 45° schräg.",
                "Mit WERTE Winkel, Dauer und Abfall verändern und erneut testen.",
            ),
            check = listOf("Rastet es zu leicht oder zu schwer ein?", "Sind die vier Ticks klar spürbar?", "Fühlt es sich wie Zielen an oder wie Warten?"),
            tunables = listOf(
                Tunable("lockAngleDeg", "Zielkegel", 2.0, 20.0, 0.5, "°"),
                Tunable("lockTimeS", "Haltedauer bis Lock", 0.3, 3.0, 0.1, "s"),
                Tunable("lockDecayS", "Abfall beim Wegschauen", 0.1, 2.0, 0.1, "s"),
            ),
            readouts = listOf(Readout.LOCK, Readout.FPS),
        ),
        Test(
            id = "look",
            title = "Look: Punktwolken und Glitch",
            area = Area.HOME,
            goal = "Alles soll wirken, als wäre es nicht ganz in dieser Welt angekommen (Art Brief). Instabil, aber lesbar.",
            steps = listOf(
                "Station wählen, ausrichten, je eine Notiz und eine Rüstung platzieren.",
                "Aus 1 m, 2 m und 4 m anschauen, vor hellem und vor dunklem Hintergrund.",
                "Einmal locken: Der Glitch-Stoß beim Einrasten beurteilen.",
                "Mit WERTE Punktgröße, Dichte und Farbversatz verändern.",
            ),
            check = listOf("Zu clean, zu wild oder genau richtig?", "Bei Tageslicht noch sichtbar?", "Zu neon? (Art Brief: kein Cyberpunk)"),
            tunables = listOf(
                Tunable("nodeSizeM", "Größe Node", 0.2, 1.0, 0.05, "m"),
                Tunable("nodePointCount", "Punkte pro Node", 300.0, 2400.0, 100.0, ""),
                Tunable("nodePointSizeM", "Punktgröße", 0.006, 0.04, 0.002, "m"),
                Tunable("glitchAberration", "Farbversatz", 0.0, 0.01, 0.0005, ""),
                Tunable("glitchPulseDecayS", "Glitch-Stoß Dauer", 0.1, 1.5, 0.05, "s"),
                Tunable("layerScale", "Auflösung Effektschicht", 0.3, 1.0, 0.05, "×"),
            ),
            readouts = listOf(Readout.FPS),
        ),
        Test(
            id = "feedback",
            title = "Haptik und Sound",
            area = Area.HOME,
            goal = "Jedes Ereignis soll man fühlen und hören, ohne aufs Display zu schauen.",
            steps = listOf(
                "Ton an, Vibration an.",
                "Notiz platzieren, dann mit geschlossenen Augen annähern und locken.",
                "Achte auf: Materialisieren, vier Ticks, Einrasten, Lock verloren, Ablegen.",
            ),
            check = listOf("Ist jedes Ereignis ohne Hinsehen unterscheidbar?", "Klingt es nach Signal, nicht nach Spielautomat?"),
        ),
        Test(
            id = "gps",
            title = "Signal und Materialisieren",
            area = Area.OUTDOOR,
            goal = "Nodes müssen auch mit schlechtem GPS erreichbar sein (Regel R1), und sie dürfen nicht herumspringen.",
            steps = listOf(
                "Ins Freie, warten bis SIGNAL steht.",
                "Eine Nachricht hinterlassen, dann 30 m weggehen.",
                "Langsam zurückgehen: Wann erscheint die Punktwolke?",
                "Stehen bleiben und 30 s beobachten: Springt sie?",
                "Mit WERTE Radius und Abstand verändern und wiederholen.",
            ),
            check = listOf("Erscheint sie zur richtigen Zeit?", "Bleibt sie ruhig an ihrem Platz?", "Verschwindet sie beim Weggehen zu früh oder zu spät?"),
            tunables = listOf(
                Tunable("materializeRadiusM", "Erscheinen ab", 3.0, 25.0, 1.0, "m"),
                Tunable("materializeRadiusMaxM", "Obergrenze bei schlechtem GPS", 10.0, 50.0, 1.0, "m"),
                Tunable("materializeHysteresis", "Verschwinden ab ×", 1.1, 3.0, 0.1, "×"),
                Tunable("pinDistanceM", "Abstand vor dir", 1.0, 6.0, 0.25, "m"),
            ),
            readouts = listOf(Readout.GPS, Readout.NEAREST, Readout.FPS),
        ),
        Test(
            id = "north",
            title = "Norden ohne Kompass",
            area = Area.OUTDOOR,
            goal = "Die App lernt Norden aus dem GPS-Kurs beim Gehen (Regel R2). Ohne Norden keine Fern-Anzeige.",
            steps = listOf(
                "Ins Freie, warten bis SIGNAL steht.",
                "Z\u00fcgig geradeaus gehen, Handy aufrecht in Laufrichtung.",
                "Zähle die Schritte bis NORD FIX erscheint.",
                "App neu öffnen und wiederholen, einmal mit kurvigem Weg.",
            ),
            check = listOf("Wie viele Schritte bis NORD FIX?", "Stimmt die Richtung zu bekannten Nodes danach?"),
            tunables = listOf(
                Tunable("headingMinSpeedMps", "Mindesttempo", 0.4, 1.6, 0.1, "m/s"),
                Tunable("headingSamplesNeeded", "Messungen nötig", 3.0, 15.0, 1.0, ""),
                Tunable("headingSmoothing", "Glättung", 0.05, 0.5, 0.05, ""),
            ),
            readouts = listOf(Readout.HEADING, Readout.GPS),
        ),
        Test(
            id = "pillar",
            title = "Lichtsäule",
            area = Area.OUTDOOR,
            goal = "Die Säule führt dich aus der Ferne zum Node. Sie muss auffallen, ohne zu dominieren.",
            steps = listOf(
                "Norden lernen (bis NORD FIX).",
                "50 bis 100 m von einem Node entfernt stehen.",
                "Langsam drehen, Handy leicht nach oben: Wo steht die Säule?",
                "Mit WERTE Höhe, Punktgröße und Dichte verändern.",
            ),
            check = listOf("Sofort zu finden?", "Stimmt die Richtung?", "Passt sie zum Look oder wirkt sie wie ein Fremdkörper?"),
            tunables = listOf(
                Tunable("pillarHeightM", "Höhe", 10.0, 120.0, 5.0, "m"),
                Tunable("pillarPointSizeM", "Punktgröße", 0.02, 0.3, 0.01, "m"),
                Tunable("pillarPoints", "Punkte", 80.0, 1200.0, 40.0, ""),
                Tunable("pillarMaxDistanceM", "Sichtbar bis", 30.0, 300.0, 10.0, "m"),
            ),
            readouts = listOf(Readout.NEAREST, Readout.HEADING),
        ),
        Test(
            id = "station",
            title = "Home-Stationen und Ausrichten",
            area = Area.HOME,
            goal = "Objekte müssen nach jedem App-Start wieder genau an ihrem Platz hängen.",
            steps = listOf(
                "Station anlegen, Bezugspunkt wählen (Lichtschalter), ausrichten.",
                "Drei Notizen an markante Stellen hängen (Bilderrahmen, Türklinke, Lampe).",
                "App schließen, neu öffnen, Station wählen, ausrichten.",
                "2 Minuten herumschauen, dann prüfen, ob sie verrutscht sind.",
            ),
            check = listOf("Sitzen sie nach dem Neustart noch?", "Wie viel driften sie in 2 Minuten?"),
            tunables = listOf(
                Tunable("homePinDistanceM", "Abstand Notizen", 0.8, 4.0, 0.1, "m"),
                Tunable("homeNodeSizeM", "Größe Notizen", 0.1, 0.6, 0.02, "m"),
            ),
            readouts = listOf(Readout.STATION, Readout.FPS),
        ),
        Test(
            id = "stand",
            title = "Rüstungsständer und Boden",
            area = Area.HOME,
            goal = "Die Ständer sollen auf dem echten Boden stehen und als Rüstung lesbar sein (Art Constraints: Zonen, Tiers).",
            steps = listOf(
                "Im Stehen: Prototyp-Rüstung erzeugen und auf den Boden zielen.",
                "Steht sie auf dem Boden, schwebt sie oder steckt sie drin?",
                "Alle vier Tiers nebeneinander stellen: Sind sie ohne Farbe unterscheidbar?",
                "Mit WERTE Haltungshöhe und Figurgröße anpassen, bis es stimmt.",
            ),
            check = listOf("Steht sie auf dem Boden?", "Ist das Teil in seiner Zone erkennbar?", "T1 bis T4 auf 2 m unterscheidbar?"),
            tunables = listOf(
                Tunable("cameraHeightM", "Haltungshöhe Handy", 0.8, 1.9, 0.05, "m"),
                Tunable("gearStandHeightM", "Größe Figur", 1.0, 2.2, 0.05, "m"),
                Tunable("homeGearDefaultDistanceM", "Abstand ohne Bodentreffer", 1.0, 4.0, 0.1, "m"),
            ),
            readouts = listOf(Readout.STATION),
        ),
        Test(
            id = "marker",
            title = "Raum-Marker: Erkennung",
            area = Area.HOME,
            goal = "Grundlage fürs Base-Building: Der Marker muss zuverlässig und schnell erkannt werden.",
            steps = listOf(
                "Marker an die Wand, Station wählen.",
                "Abstände 0,5 m, 1 m, 2 m, 3 m testen: Ab wann verliert er ihn?",
                "Schräg von der Seite: ab welchem Winkel?",
                "Bei Licht aus, Lampe an, Gegenlicht.",
                "Mit WERTE Auflösung, Tempo und Strenge verändern.",
            ),
            check = listOf("Reichweite?", "Flackert die Erkennung?", "Falsche Erkennungen auf anderen Mustern?"),
            tunables = listOf(
                Tunable("markerDecimate", "Verkleinerung (schneller)", 1.0, 4.0, 0.5, "×"),
                Tunable("markerMaxFps", "Analysen pro Sekunde", 2.0, 30.0, 1.0, "/s"),
                Tunable("markerMinMargin", "Strenge", 10.0, 150.0, 5.0, ""),
                Tunable("markerAnalysisWidth", "Analyse-Auflösung", 640.0, 1920.0, 320.0, "px"),
            ),
            readouts = listOf(Readout.MARKER, Readout.FPS, Readout.BATTERY),
        ),
        Test(
            id = "thermal",
            title = "Akku und Hitze",
            area = Area.HOME,
            goal = "Alles muss auf einem Galaxy A50 bei 15 fps laufen, Drosselung ab ~8 Minuten (Art Constraints 13).",
            steps = listOf(
                "Akkustand notieren, Station wählen, Marker im Bild halten.",
                "10 Minuten laufen lassen, Handy normal halten.",
                "FPS und Akku-Temperatur alle 2 Minuten ablesen.",
            ),
            check = listOf("FPS nach 10 min?", "Temperatur nach 10 min?", "Akku-Verbrauch in Prozent?"),
            tunables = listOf(
                Tunable("markerMaxFps", "Marker-Analysen pro Sekunde", 2.0, 30.0, 1.0, "/s"),
                Tunable("layerScale", "Auflösung Effektschicht", 0.3, 1.0, 0.05, "×"),
            ),
            readouts = listOf(Readout.FPS, Readout.BATTERY, Readout.MARKER),
        ),
        Test(
            id = "tutorial",
            title = "Tutorial-Durchlauf",
            area = Area.OUTDOOR,
            goal = "Ein neuer Mensch muss ohne Hilfe durchkommen.",
            steps = listOf(
                "Ins Freie mit ca. 40 m freiem Weg.",
                "Das Tutorial startet mit diesem Test automatisch. Einfach folgen.",
                "Notiere, wo du gezögert hast oder was unklar war.",
            ),
            check = listOf("Ohne Hilfe durchgekommen?", "Welcher Schritt hakte?", "Wie lange insgesamt?"),
            readouts = listOf(Readout.GPS, Readout.HEADING),
            runsTutorial = true,
        ),
        Test(
            id = "sync",
            title = "Zwei Handys, ein Server",
            area = Area.OUTDOOR,
            goal = "Was du hinterlässt, sieht ein zweites Handy am selben Ort.",
            steps = listOf(
                "Server-Adresse und Key auf beiden Handys unter Einstellungen eintragen.",
                "Handy A: Nachricht hinterlassen, warten bis SERVER OK ohne WARTEN.",
                "Handy B: an denselben Ort gehen.",
            ),
            check = listOf("Sieht Handy B die Nachricht?", "Nach wie vielen Sekunden?"),
            readouts = listOf(Readout.SYNC, Readout.GPS, Readout.NEAREST),
        ),
    )

    fun byId(id: String): Test? = all.firstOrNull { it.id == id }
}
