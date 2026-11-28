# LOBBYISM — Decision Log: Native Runtime (Unity-Ablösung)

**Version:** 1.4
**Datum:** 28. November 2026 (Erstfassung 16. November 2026)
**Status:** Entschieden für Phase 0a. Offene Punkte am Ende.
**Autorität:** Überschreibt den Abschnitt „Tech Stack" und die Client-Struktur in `CLAUDE.md` sowie Engine-Angaben in GDD v2–v4. Gameplay-Regeln (R1–R6), Node-Datenmodell und Phasenplan bleiben unverändert gültig.

---

## ENTSCHIEDEN — N1: Keine Unity-Engine, eigene Mikro-Runtime

**Problem:** Unity ist proprietär, an einen Editor gebunden und für Coding-Agenten schlecht automatisierbar (Szenen, Prefabs). Ziel ist Unabhängigkeit von Firmen und ein vollständig offener Code.

**Entscheidung:**

- Der Client ist eine native Android-App in Kotlin. Kein Unity, kein AR Foundation.
- Rendering über eine eigene, kleine Runtime auf OpenGL ES 2.0. Sie kann genau drei Dinge: Kamerabild, Punktwolken, Signal-Degradations-Shader.
- Die App hat **keine** Bibliotheks-Abhängigkeiten. Nur Android-Framework und Kotlin-Standardbibliothek.
- Der bisherige Unity-Prototyp wird nicht weitergeführt.

**Konsequenz:** Das Projekt ist reiner Text-Code. Claude Code kann bauen, installieren, Logs lesen und korrigieren, ohne Editor.

---

## ENTSCHIEDEN — N2: Tracking in Stufen, hinter einer Schnittstelle

**Problem:** ARCore (Google, Closed Source) ist die eigentliche Fremdabhängigkeit, nicht die Engine.

**Entscheidung:**

- **Stufe 1 (umgesetzt):** 3DoF. Orientierung aus `GAME_ROTATION_VECTOR` (Gyro + Beschleunigung, ohne Magnetometer, R2). Position aus GPS direkt vom Empfänger (`GPS_PROVIDER`, ohne Google Play Services). Virtueller Boden aus Schwerkraft und angenommener Haltehöhe (Config: `cameraHeightM`).
- **Stufe 2 (geplant):** OpenVINS für echte Bodenverankerung, mit Kalibrier-Ritual und Community-Kalibrierdatenbank.
- ARCore höchstens als optionales Plugin, nie als Voraussetzung.

**Konsequenz:** In Stufe 1 gibt es keine Verdeckung durch echte Wände und keine Parallaxe beim Gehen im Nahbereich.

---

## ENTSCHIEDEN — N3: Norden ohne Kompass

**Problem:** R2 verbietet das Magnetometer. Der Gyro-Sensor hat aber keine absolute Nullrichtung.

**Entscheidung:**

- Die Nullrichtung wird aus dem GPS-Kurs beim Gehen geschätzt (`HeadingEstimator`, zirkulärer gleitender Mittelwert).
- Bis genug übereinstimmende Messungen vorliegen, zeigt das HUD „NORD SYNC" und ferne Nodes werden nicht gezeichnet.
- Nodes im Nahbereich brauchen keinen Norden (siehe N4).

**Konsequenz:** Fern-Anzeige funktioniert erst nach einigen Schritten geradeaus. Alle Schwellen stehen in `config.json`.

---

## ENTSCHIEDEN — N4: Materialisierung durch „Pinning"

**Problem:** GPS springt um 4–28 m. Ein Node in 2 m Entfernung würde direkt aus GPS-Daten um den Spieler herumspringen.

**Entscheidung:**

- Innerhalb des Materialisierungs-Radius wird der Node an einen festen Punkt im Sensor-Raum geheftet. Danach bewegt ihn nur noch der Gyro.
- Radius = `materializeRadiusM` + aktuelle GPS-Ungenauigkeit, gedeckelt durch `materializeRadiusMaxM`. Schlechtes GPS vergrößert den Radius, es sperrt niemanden aus (R1).
- Verlassen erst jenseits Radius × `materializeHysteresis`.

**Abweichung vom GDD v4:** Dort ist Stufe 4 mit ~0–3 m angegeben und in Phase 0a die einzige aktive Stufe. Umgesetzt sind 8 m plus GPS-Fehler sowie zusätzlich die Himmelssäule (Stufe 2).

- Regel: nur Stufe 4, 0–3 m.
- Wirkung des Bruchs: Nodes sind mit echtem GPS überhaupt erreichbar und aus der Ferne auffindbar.
- Passt zur Absicht: ja für die Testbarkeit. Die Zahlen sind Config-Werte und nach Feldtests anzupassen.

---

## ENTSCHIEDEN — N5: Offline-first, Server optional

**Entscheidung:**

- Ein Node wird sofort lokal gespeichert (SQLite) und später hochgeladen.
- Ohne eingetragene Server-Adresse arbeitet die App rein lokal.
- Server bleibt Nakama + PostGIS (wie bisher). Zugriff über die öffentliche REST-Schnittstelle, ohne SDK.
- Die Node-ID erzeugt der Client. Doppeltes Senden ist folgenlos.
- Die Geräte-ID ist ein Zufallswert, keine Hardware-ID.

**Konsequenz:** Phase 0a ist auf einem Handy ohne Server testbar. Sichtbarkeit auf einem zweiten Handy braucht einen erreichbaren Server.

---

## ENTSCHIEDEN — N6: Build-First-Systeme übernommen

| System aus `CLAUDE.md` | Umsetzung nativ |
|---|---|
| SensoryFeedback.cs | `feedback/SensoryFeedback.kt` — zentraler Dispatcher für Haptik, Ton, Glitch |
| GlitchController.cs | Composite-Shader in `render/Shaders.kt`, ausgelöst durch Feedback-Cues |
| Canvas-Hierarchie | noch offen — aktuell HUD, Content-Karte, Blocker als drei Ebenen |

---

## ENTSCHIEDEN — N7: Schichtenarchitektur und Arbeitsweise pro Feld

**Problem:** Der Hauptbildschirm war auf über 1000 Zeilen gewachsen. Jede Arbeit an einem Feld (Säule, Home-Base, Tutorial) hätte dieselbe Datei berührt und damit andere Felder gefährdet.

**Entscheidung:**

- Aufbau nach dem Android-Architekturleitfaden: UI-Schicht, Daten-Schicht mit Repositories, reine Logik in `core/`. Daten fließen nur in eine Richtung.
- Pro Feld ein eigener Zustandshalter (`HomeController`, `TutorialController`), dazu `GameLoop` für den Takt pro Frame und `MainActivity` nur noch als Verdrahtung.
- `NodeRepository` und `HomeRepository` sind der einzige Zugang zu Daten. Home-Daten haben keinen Netzwerkpfad.
- Das gesamte Aussehen der Bedienoberfläche liegt in `ui/theme/Theme.kt`.
- `CLAUDE.md` im Repository, pfadgebundene Regeln in `.claude/rules/`, Feld-Karte in `docs/ARCHITECTURE.md`.
- Build-Automatik prüft Kotlin-Tests, Android Lint und Server-Tests bei jedem Push.

**Bewusste Abweichungen vom Leitfaden:**

| Regel | Bruch | Wirkung | Passt zur Absicht |
|---|---|---|---|
| ViewModel als Zustandshalter (stark empfohlen) | einfache Kotlin-Klassen | keine Bibliothek nötig; Überleben bei Neuaufbau entfällt | ja: App ist hochkant fixiert und behandelt Konfigurationswechsel selbst |
| Coroutines/Flow für beobachtbaren Zustand | `@Volatile`-Schnappschüsse, pro Frame gelesen | keine zusätzlichen Threads oder Allokationen im Render-Takt | ja |
| Jetpack Compose | Android-Views im Code | keine Abhängigkeit | ja: die Oberfläche ist eine dünne Schicht über dem GL-Bild |

**Konsequenz:** Jede Fokus-Session nimmt sich ein Feld vor, liest dessen Zeile in `docs/ARCHITECTURE.md` und ändert nur die dort genannten Dateien.

---

## ENTSCHIEDEN — N8: Home-Base als begehbarer Stash

**Problem:** Die Home-Base konnte nur Textnotizen. Gewünscht ist eine Basis im Inneren, in der Rüstungen und weitere Objekte stehen. Loot gibt es noch nicht.

**Entscheidung:**

- Home-Objekte haben einen Typ: NOTIZ (hängt in Zielrichtung) oder GEAR (Rüstungsständer, steht auf dem Boden). Weitere Typen (Bild, Ton) docken am selben System an.
- Rüstungsständer werden durch Zielen auf den Boden platziert: Abstand aus Haltehöhe und Neigung (virtueller Boden). Sie drehen sich zum Spieler.
- Einheitliches Platzieren: Objekt wählen, es hängt am Fadenkreuz („Tragen“), „HIER ABSTELLEN“ setzt es. Verschieben nutzt denselben Weg.
- Stash mit 20 Plätzen nach Loot System v2.0, Datenmodell wie `gear_item` inklusive Memoria.
- **Testbestand:** Gear-Teile werden vorerst lokal als PROTOTYP erzeugt (alle 8 Teile, Tier frei wählbar) und überall als solche markiert.
- Gear-Formen folgen den Art Constraints: feste Körperzonen, Unterscheidung über Form statt Farbe, Tiers über Stabilität (Glitch), nur T4 mit Aura.

**Regelbruch, bewusst und befristet:**

| Regel | Bruch | Wirkung | Passt zur Absicht |
|---|---|---|---|
| R4 Server-Autorität: Gear entsteht nur auf dem Server | Prototyp-Gear entsteht lokal | Home-Base ist testbar, bevor Loot existiert | ja, solange es klar als PROTOTYP markiert bleibt und echtes Loot es ersetzt |

**Konsequenz:** Wenn Loot kommt, liefert der Server `gear_item`-Einträge; Home-Base, Ständer und Karte bleiben unverändert. Prototyp-Teile werden dann entfernt.

---

## ENTSCHIEDEN — N9: Startbildschirm und Raum-Marker (AprilTag)

**Problem 1:** Die App startete direkt mit der Kamera. Kein Überblick, Kamera und GPS liefen auch ohne Bedarf.

**Entscheidung 1:** Startbildschirm mit Modi DRAUSSEN, HOME-BASE, TUTORIAL, EINSTELLUNGEN. Kamera und Rendering laufen nur in einem Modus, GPS nur draußen. Zurück-Taste und ◂ führen zum Menü.

**Problem 2:** Base-Building drinnen braucht einen Raumbezug, der beim Herumgehen hält. Die Stationen (N8) gelten nur vom Standpunkt aus.

**Geprüfte Optionen:**

| Option | Ergebnis |
|---|---|
| Raum durch Zielen vermessen | einfach, aber weiter nur vom Standpunkt aus richtig |
| **Gedruckter Marker (AprilTag)** | **genaue 6DoF-Pose, frei begehbar, offen (BSD-2), läuft auf Handy-CPUs** |
| KI-Tiefenschätzung | braucht Googles LiteRT-Laufzeit, widerspricht N1 |
| Kamera-Tracking (OpenVINS) | Wochen Aufwand, Ausgang am Gerät ungewiss |

**Entscheidung 2:** AprilTag 3.4.5, Familie tag36h11, als Quellcode im Projekt (keine Paketabhängigkeit), dazu eine schlanke JNI-Brücke. Zweiter Kamerastrom in Graustufen (4:3, ~1280×960), Erkennung mit höchstens 12 Bildern pro Sekunde. Druckvorlage mit 16 cm Kantenlänge, nachgemessene Größe in den Einstellungen.

**Lokal geprüft:** Synthetischer Test mit bekannter Pose: 5 von 6 Fällen auf unter 2 cm und 0,5° genau. Grenzfall 3 m Abstand: Position 2,4 cm, Ausrichtung ~5° ungenau (bekannte Mehrdeutigkeit kleiner Marker). Folge für Stufe 2: Ausrichtung vom Gyro, vom Marker nur Position und Richtungsbezug.

**Regelbruch, bewusst:**

| Regel | Bruch | Wirkung | Passt zur Absicht |
|---|---|---|---|
| Keine Bibliotheken (N1) | AprilTag als Quellcode | erste fremde Codebasis, nativer Build nötig | ja: offen, keine Firma dahinter, keine Laufzeit-Abhängigkeit, austauschbar |

**Stufenplan:** 1) Erkennen und anzeigen ✅ · 2) Raum-Koordinaten aus dem Marker, eigene Position im Raum, Blöcke im Raster · 3) mehrere Marker pro Raum, Optik-Feinschliff.

---

## ENTSCHIEDEN — N10: Werkstatt — Feldtests, Live-Werte, Änderungswünsche an Claude

**Problem:** Alles ist gebaut, aber fast nichts ist am Gerät geprüft (O2). Zum Testen fehlte eine Anleitung vor Ort, Werte ließen sich nur im Code ändern, und Rückmeldungen gingen über den Chat verloren.

**Entscheidung:**

1. **Katalog** `core/FieldTests.kt`: jeder Prüfpunkt mit Ziel, Ort (draußen/drinnen), Schritten, Prüffragen, einstellbaren Werten und Messwerten. 13 Punkte zum Start.
2. **Werkstatt-Liste** im Startbildschirm, Status als Zeichen und Wort (○ OFFEN, ✓ PASST, ✗ PROBLEM; Art Constraint 12).
3. **Testkarte** über dem Kamerabild: Schritt für Schritt, Live-Messwerte (FPS, GPS-Genauigkeit, Norden, Lock, Abstand, Marker, Akku/Temperatur, Server), einklappbar.
4. **Live-Werte:** Schieberegler schreiben Overrides, die beim Start über `config.json` gelegt werden. Übernehmen = Neustart der Activity (jedes Teil liest die Config einmal), Test und Schritt laufen danach weiter.
5. **ÄNDERN = Kontextfenster:** Freitext + automatischer Bericht → GitHub-Issue mit `@claude`, vorausgefüllt im Browser, zusätzlich in der Zwischenablage. `claude.yml` (claude-code-action v1, Abo-Token) setzt es auf einem `claude/*`-Branch um; `build.yml` baut auch diese Branches als „Claude-Vorschlag N“.
6. Hartkodierte Renderwerte (Säule, Punktgröße, Farbversatz, Glitch-Stoß) nach `config.json` verschoben, damit sie einstellbar sind.

**Geprüfte Optionen für „Live ändern“:**

| Option | Ergebnis |
|---|---|
| Werte im laufenden Betrieb tauschen | jede Komponente bräuchte änderbaren Zustand; viele Stellen, Fehlerquelle |
| **Overrides + Neustart** | **eine Stelle (`ConfigLoader`), ~1 s Neustart, Test läuft weiter** |
| Chat mit Claude direkt in der App | bräuchte API-Schlüssel auf dem Handy und einen Dienst dazwischen; widerspricht N1/N5 |

**Regelbruch, bewusst:**

| Regel | Bruch | Wirkung | Passt zur Absicht |
|---|---|---|---|
| Keine Daten verlassen das Handy ungefragt | Bericht geht als öffentliches Issue raus | Notiz, Werte, Gerätemodell sind öffentlich lesbar | ja: nur auf Tippen, Dialog sagt „öffentlich“, keine Position, keine Home-Base-Namen |
| Änderungen nur geprüft auf `main` | Claude schreibt Code ohne Gerät | Vorschlag kann am Handy scheitern | ja: landet nur auf einem Branch, eigenes APK zum Testen, Merge entscheidet Yannick |

**Bekannte Grenze:** In Home-Tests muss nach „Anwenden“ die Station erneut gewählt und ausgerichtet werden (Gyro-Nullpunkt startet neu).

---

## Zusammenfassung

| # | Entscheidung | Status |
|---|---|---|
| N1 | Native Kotlin-App mit eigener Mikro-Runtime statt Unity | ✅ umgesetzt |
| N2 | Tracking Stufe 1 (3DoF + GPS + virtueller Boden) | ✅ umgesetzt, ungetestet am Gerät |
| N2 | Tracking Stufe 2 (OpenVINS) | geplant |
| N3 | Norden aus GPS-Kurs statt Kompass | ✅ umgesetzt, ungetestet am Gerät |
| N4 | Pinning + Himmelssäule | ✅ umgesetzt, ungetestet am Gerät |
| N5 | Offline-first, Nakama über REST | ✅ Client umgesetzt; Server nur gegen Attrappe getestet |
| N6 | SensoryFeedback + Glitch | ✅ umgesetzt |
| N7 | Schichtenarchitektur, Feld-Karte, CLAUDE.md, CI-Prüfungen | ✅ umgesetzt |
| N8 | Home-Base: Objekttypen, Rüstungsständer, Stash, Tragen/Abstellen | ✅ umgesetzt, ungetestet am Gerät |
| N9 | Startbildschirm; Raum-Marker Stufe 1 (erkennen, anzeigen) | ✅ umgesetzt, ungetestet am Gerät |
| N10 | Werkstatt: Feldtests, Live-Werte, Änderungswünsche als Issue an Claude | ✅ umgesetzt, ungetestet am Gerät |

## Offene Punkte

| # | Punkt | Nötig vor |
|---|---|---|
| O1 | Lizenz. OpenVINS (GPLv3) würde den Client zu GPLv3 machen. `CLAUDE.md` sieht bisher MIT/Apache (Client) und BSL 1.1 (Server) vor. BSL ist keine Open-Source-Lizenz nach OSI. | Veröffentlichung des Repos |
| O2 | Gerätetest Pixel 9 Pro und Galaxy A50: über die Werkstatt abarbeiten | nächster Schritt |
| O3 | Server live (Hetzner), TLS davor | Test mit zweitem Handy |
| O4 | Moderation und DSA-Meldeweg | Öffnung für fremde Creator |
| O5 | Parallaxe im Nahbereich (Schritterkennung oder Stufe 2) | Phase 0b |

---

*v1.0 — 16.11.2026 — Erstfassung nach Umstellung auf native Runtime.*
*v1.4 — 28.11.2026 — N10 ergänzt: Werkstatt mit Feldtests, Live-Werten und Änderungswünschen an Claude.*
*v1.3 — 24.11.2026 — N9 ergänzt: Startbildschirm und AprilTag-Raum-Marker.*
*v1.2 — 24.11.2026 — N8 ergänzt: Home-Base als begehbarer Stash mit Prototyp-Gear.*
*v1.1 — 24.11.2026 — N7 ergänzt: Schichtenarchitektur und Arbeitsweise pro Feld. Home-Base (Stationen) und Tutorial sind seit Build 2/3 umgesetzt.*
