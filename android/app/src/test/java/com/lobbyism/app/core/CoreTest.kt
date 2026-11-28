package com.lobbyism.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeoTest {
    // Schongau Marienplatz, used as a realistic origin.
    private val lat = 47.8125
    private val lon = 10.8960

    @Test fun distanceOfOneDegreeLatitudeIsAbout111Km() {
        assertEquals(111_195.0, Geo.distanceM(47.0, 10.0, 48.0, 10.0), 50.0)
    }

    @Test fun bearingsToCardinalDirections() {
        assertEquals(0.0, Geo.bearingDeg(lat, lon, lat + 0.001, lon), 0.01)
        assertEquals(90.0, Geo.bearingDeg(lat, lon, lat, lon + 0.001), 0.01)
        assertEquals(180.0, Geo.bearingDeg(lat, lon, lat - 0.001, lon), 0.01)
        assertEquals(270.0, Geo.bearingDeg(lat, lon, lat, lon - 0.001), 0.01)
    }

    @Test fun enuOffsetAgreesWithHaversine() {
        val o = Geo.enuOffsetM(lat, lon, lat + 0.0003, lon + 0.0004)
        val planar = Math.hypot(o[0], o[1])
        assertEquals(Geo.distanceM(lat, lon, lat + 0.0003, lon + 0.0004), planar, 0.05)
        assertTrue(o[0] > 0 && o[1] > 0)
    }

    @Test fun wrapping() {
        assertEquals(350.0, Geo.wrap360(-10.0), 1e-9)
        assertEquals(-10.0, Geo.wrap180(350.0), 1e-9)
        assertEquals(180.0, Geo.wrap180(180.0), 1e-9)
    }
}

class HeadingEstimatorTest {
    private fun estimator() = HeadingEstimator(0.9, 40.0, 6, 0.15)

    @Test fun rejectsSlowAndInaccurateSamples() {
        val h = estimator()
        assertFalse(h.addSample(90.0, 10.0, 0.3, 5.0))
        assertFalse(h.addSample(90.0, 10.0, 1.5, 80.0))
        assertFalse(h.isReady)
    }

    @Test fun convergesOnConstantOffset() {
        val h = estimator()
        repeat(8) { i -> h.addSample(100.0 + i, 20.0 + i, 1.4, 10.0) }
        assertTrue(h.isReady)
        assertEquals(80.0, h.offsetDeg, 0.5)
    }

    @Test fun averagesAcrossTheZeroCrossing() {
        val h = estimator()
        // True offset 0, samples scatter on both sides of 0/360.
        repeat(20) { i -> h.addSample(if (i % 2 == 0) 5.0 else 355.0, 0.0, 1.4, 10.0) }
        val off = Geo.wrap180(h.offsetDeg)
        assertTrue("offset was $off", abs(off) < 3.0)
    }

    @Test fun contradictorySamplesNeverBecomeReady() {
        val h = estimator()
        repeat(40) { i -> h.addSample((i * 97.0) % 360.0, 0.0, 1.4, 10.0) }
        assertFalse(h.isReady)
    }
}

class WorldTrackerTest {
    private val cfg = Config()
    private val lat = 47.8125
    private val lon = 10.8960
    private val north = floatArrayOf(0f, 1f, 0f)
    private val up = floatArrayOf(0f, 0f, 1f)

    private fun node(id: String, dNorthM: Double, dEastM: Double = 0.0) = Node(
        id, lat + dNorthM / 111_195.0, lon + dEastM / (111_195.0 * Math.cos(Math.toRadians(lat))),
        ContentType.TEXT, "hallo", null, ContentStatus.LIVE, 0L, true,
    )

    @Test fun nothingWithoutPosition() {
        val f = WorldTracker(cfg).update(0.016f, north, up, null, null, 5.0, 0.0, listOf(node("a", 1.0)))
        assertTrue(f.views.isEmpty())
    }

    @Test fun nodeAtOwnPositionMaterialisesStraightAheadEvenWithoutNorth() {
        val t = WorldTracker(cfg)
        // Player faces "east" of the sensor frame; north is unknown.
        val east = floatArrayOf(1f, 0f, 0f)
        val f = t.update(0.016f, east, up, lat, lon, 12.0, null, listOf(node("a", 0.0)))
        val v = f.views.single()
        assertEquals(WorldTracker.Stage.MATERIALIZED, v.stage)
        assertEquals(cfg.pinDistanceM.toFloat(), v.pos[0], 1e-3f)
        assertEquals(0f, v.pos[1], 1e-3f)
        assertTrue(f.events.any { it is WorldTracker.Event.Materialized })
    }

    @Test fun pinStaysPutWhenGpsJitters() {
        val t = WorldTracker(cfg)
        val n = listOf(node("a", 0.0))
        val first = t.update(0.016f, north, up, lat, lon, 8.0, null, n).views.single().pos.copyOf()
        // GPS jumps 6 m, still inside the radius: the node must not move.
        val second = t.update(0.016f, north, up, lat + 6.0 / 111_195.0, lon, 8.0, null, n).views.single().pos
        assertEquals(first[0], second[0], 1e-6f)
        assertEquals(first[1], second[1], 1e-6f)
    }

    @Test fun farNodeIsHiddenUntilNorthIsKnownThenBecomesPillarInRightDirection() {
        val t = WorldTracker(cfg)
        val n = listOf(node("a", 0.0, 80.0)) // 80 m east
        val blind = t.update(0.016f, north, up, lat, lon, 5.0, null, n)
        assertTrue(blind.views.isEmpty())
        assertEquals(1, blind.hiddenUntilHeading)

        // Sensor frame equals true frame (offset 0): east is +x.
        val seen = t.update(0.016f, north, up, lat, lon, 5.0, 0.0, n).views.single()
        assertEquals(WorldTracker.Stage.PILLAR, seen.stage)
        assertTrue(seen.pos[0] > 50f && abs(seen.pos[1]) < 1f)

        // Sensor frame rotated: true north lies at sensor azimuth 270, so east lies at sensor azimuth 0 (+y).
        val rotated = WorldTracker(cfg).update(0.016f, north, up, lat, lon, 5.0, 90.0, n).views.single()
        assertTrue(rotated.pos[1] > 50f && abs(rotated.pos[0]) < 1f)
    }

    @Test fun lockChargesOnTargetCompletesAndDecays() {
        val t = WorldTracker(cfg)
        val n = listOf(node("a", 0.0))
        // Let it materialise while looking north.
        var f = t.update(2f, north, up, lat, lon, 5.0, null, n)
        val pos = f.views.single().pos
        val len = Math.sqrt((pos[0] * pos[0] + pos[1] * pos[1] + pos[2] * pos[2]).toDouble()).toFloat()
        val aim = floatArrayOf(pos[0] / len, pos[1] / len, pos[2] / len)

        var locked = false
        var ticks = 0
        repeat(120) {
            f = t.update(1f / 60f, aim, up, lat, lon, 5.0, null, n)
            if (f.events.any { it is WorldTracker.Event.Locked }) locked = true
            ticks += f.events.count { it is WorldTracker.Event.LockTick }
        }
        assertTrue(locked)
        assertEquals(3, ticks)
        assertNotNull(f.focus)
        assertTrue(f.views.single().revealed)
        assertTrue(f.views.single().glitch < 0.2f)

        // Look away: lock decays and is reported lost exactly once.
        val away = floatArrayOf(-aim[0], -aim[1], 0f)
        var lost = 0
        repeat(120) {
            f = t.update(1f / 60f, away, up, lat, lon, 5.0, null, n)
            lost += f.events.count { it is WorldTracker.Event.LockLost }
        }
        assertEquals(1, lost)
        assertNull(f.focus)
        assertEquals(0f, f.views.single().lock, 1e-6f)
    }

    @Test fun leavingTheRadiusUnpinsOnlyBeyondHysteresis() {
        val t = WorldTracker(cfg)
        val n = listOf(node("a", 0.0))
        t.update(0.016f, north, up, lat, lon, 0.0, 0.0, n)
        val radius = cfg.materializeRadiusM
        val inside = t.update(0.016f, north, up, lat + radius * 1.3 / 111_195.0, lon, 0.0, 0.0, n).views.single()
        assertEquals(WorldTracker.Stage.MATERIALIZED, inside.stage)
        val outside = t.update(0.016f, north, up, lat + radius * 2.0 / 111_195.0, lon, 0.0, 0.0, n).views.single()
        assertEquals(WorldTracker.Stage.PILLAR, outside.stage)
    }

    @Test fun nonLiveNodesAreNeverShown() {
        val flagged = node("a", 0.0).copy(status = ContentStatus.FLAGGED)
        assertTrue(WorldTracker(cfg).update(0.016f, north, up, lat, lon, 5.0, 0.0, listOf(flagged)).views.isEmpty())
    }

    @Test fun lookingDownUsesTopEdgeAsForward() {
        val down = floatArrayOf(0f, 0f, -1f)
        val topEast = floatArrayOf(1f, 0f, 0f)
        val dir = WorldTracker.horizontalForward(down, topEast)
        assertEquals(1f, dir[0], 1e-5f)
        assertEquals(0f, dir[1], 1e-5f)
    }
}

class TutorialTest {
    private fun snap(
        fix: Boolean = true,
        acc: Double = 5.0,
        speed: Double = 0.0,
        heading: Boolean = false,
        stage: WorldTracker.Stage? = null,
        dist: Double? = null,
        turn: Double? = null,
    ) = Tutorial.Snapshot(fix, acc, speed, heading, 0.0, stage, dist, turn)

    @Test fun fullWalkAdvancesOnlyOnRealEvidence() {
        val t = Tutorial()
        assertEquals(Tutorial.Step.WELCOME, t.update(0.1, snap()).step)
        t.onPrimary()
        assertEquals(Tutorial.Step.CAMERA_CHECK, t.step)
        assertTrue(t.onSecondary()) // rotate request keeps the step
        assertEquals(Tutorial.Step.CAMERA_CHECK, t.step)
        t.onPrimary()

        // GPS: bad accuracy holds, good accuracy advances.
        assertEquals(Tutorial.Step.GPS, t.update(1.0, snap(acc = 40.0)).step)
        t.update(1.0, snap(acc = 8.0))
        assertEquals(Tutorial.Step.NORTH, t.step)

        // North: buttons do nothing, only a ready heading advances.
        t.onPrimary()
        assertEquals(Tutorial.Step.NORTH, t.update(1.0, snap(speed = 1.4)).step)
        t.update(1.0, snap(heading = true))
        assertEquals(Tutorial.Step.PLACE, t.step)

        // Locking a foreign node before placing does nothing.
        t.onNodeLocked("other")
        t.onNodePlaced("n1")
        assertEquals(Tutorial.Step.LOCK, t.step)
        t.onNodeLocked("other")
        assertEquals(Tutorial.Step.LOCK, t.step)
        t.onNodeLocked("n1")
        assertEquals(Tutorial.Step.LEAVE, t.step)

        // Leave: pillar alone is not enough without real distance.
        t.update(1.0, snap(heading = true, stage = WorldTracker.Stage.PILLAR, dist = 5.0))
        assertEquals(Tutorial.Step.LEAVE, t.step)
        t.update(1.0, snap(heading = true, stage = WorldTracker.Stage.PILLAR, dist = 22.0))
        assertEquals(Tutorial.Step.FIND, t.step)

        // Find: must face the pillar.
        t.update(1.0, snap(heading = true, stage = WorldTracker.Stage.PILLAR, dist = 22.0, turn = 120.0))
        assertEquals(Tutorial.Step.FIND, t.step)
        t.update(1.0, snap(heading = true, stage = WorldTracker.Stage.PILLAR, dist = 22.0, turn = -8.0))
        assertEquals(Tutorial.Step.RETURN, t.step)

        t.onNodeLocked("n1")
        assertEquals(Tutorial.Step.DONE, t.step)
        assertFalse(t.isActive)
    }

    @Test fun completionIsReportedOnce() {
        val t = Tutorial()
        t.onPrimary()
        assertTrue(t.consumeCompletion())
        assertFalse(t.consumeCompletion())
    }

    @Test fun hintAppearsWhenStuckAndRestartResets() {
        val t = Tutorial()
        t.onPrimary(); t.onPrimary()
        assertNull(t.update(10.0, snap(fix = false)).hint)
        assertNotNull(t.update(40.0, snap(fix = false)).hint)
        t.restart()
        assertEquals(Tutorial.Step.WELCOME, t.step)
        assertNull(t.tutorialNodeId)
    }
}

class HomeTrackerTest {
    private val cfg = Config()
    private fun dir(azDeg: Double, elDeg: Double = 0.0): FloatArray {
        val a = Math.toRadians(azDeg); val e = Math.toRadians(elDeg)
        return floatArrayOf((Math.sin(a) * Math.cos(e)).toFloat(), (Math.cos(a) * Math.cos(e)).toFloat(), Math.sin(e).toFloat())
    }
    private val up = floatArrayOf(0f, 0f, 1f)
    private fun note(id: String, p: Placement) = HomeObject(id, "s", HomeObjectKind.NOTE, p, "x", null, 0)
    private val gear = GearItem("g", GearType.REACTIVE_ARMOR, GearTier.LOCKED, "Prototyp", true, 0)
    private fun stand(id: String, p: Placement) = HomeObject(id, "s", HomeObjectKind.GEAR, p, "", gear, 0)

    @Test fun nothingUntilAligned() {
        val h = HomeTracker(cfg)
        assertNull(h.placementFromAim(HomeObjectKind.NOTE, dir(10.0)))
        assertTrue(h.update(0.1f, dir(0.0), listOf(note("p", Placement(0.0, 0.0, 2.0))), null).views.isEmpty())
    }

    @Test fun noteReturnsToTheSameRealDirectionAfterTheGyroFrameRotated() {
        // Session 1: reference mark at sensor azimuth 30. Note aimed at sensor azimuth 120, 20 deg up.
        val h1 = HomeTracker(cfg)
        h1.align(dir(30.0), up)
        val p = h1.placementFromAim(HomeObjectKind.NOTE, dir(120.0, 20.0))!!
        assertEquals(90.0, p.relAzimuthDeg, 1e-3)
        assertEquals(20.0, p.elevationDeg, 1e-3)

        // Session 2: gyro frame rotated by -100 deg, the same mark now at sensor azimuth -70.
        val h2 = HomeTracker(cfg)
        h2.align(dir(-70.0), up)
        val pos = h2.update(0.1f, dir(0.0), listOf(note("p", p)), null).views.single().pos
        val expected = dir(20.0, 20.0)
        for (i in 0..2) assertEquals(expected[i] * cfg.homePinDistanceM.toFloat(), pos[i], 1e-3f)
    }

    @Test fun standGoesToTheFloorSpotTheCrosshairHits() {
        val h = HomeTracker(cfg)
        h.align(dir(0.0), up)
        // 45 deg down from 1.4 m height hits the floor 1.4 m away.
        val p = h.placementFromAim(HomeObjectKind.GEAR, dir(90.0, -45.0))!!
        assertEquals(90.0, p.relAzimuthDeg, 1e-3)
        assertEquals(cfg.cameraHeightM, p.distanceM, 1e-3)
        // Level or upward aim: default distance. Steep down: clamped to the minimum.
        assertEquals(cfg.homeGearDefaultDistanceM, h.floorDistance(5.0), 1e-9)
        assertEquals(cfg.homeGearMinDistanceM, h.floorDistance(-89.0), 1e-9)

        val v = h.update(0.1f, dir(0.0), listOf(stand("a", p)), null).views.single()
        // Centre of the figure: on the floor plus half its height.
        assertEquals((-cfg.cameraHeightM + cfg.gearStandHeightM / 2).toFloat(), v.pos[2], 1e-4f)
        assertEquals(cfg.cameraHeightM.toFloat(), v.pos[0], 1e-3f)
        // Faces the player: object at azimuth 90, front at 270.
        assertEquals(270f, v.yawDeg, 1e-3f)
        assertEquals(gear, v.gear)
        assertEquals(h.tierGlitch(GearTier.LOCKED), v.baseGlitch, 1e-6f)
    }

    @Test fun tiersGetMoreStableFromStaticToResonant() {
        val h = HomeTracker(cfg)
        val g = GearTier.values().map { h.tierGlitch(it) }
        assertTrue(g.zipWithNext().all { (a, b) -> a > b })
    }

    @Test fun carriedObjectFollowsTheCrosshairNeverLocksAndHidesItsStoredCopy() {
        val h = HomeTracker(cfg)
        h.align(dir(0.0), up)
        val stored = note("a", Placement(0.0, 0.0, 2.0))
        val carried = stored.copy() // moving "a"
        var locked = false
        var frame = h.update(0.1f, dir(60.0), listOf(stored), carried)
        repeat(180) {
            frame = h.update(1f / 60f, dir(60.0), listOf(stored), carried)
            if (frame.events.any { it is WorldTracker.Event.Locked }) locked = true
        }
        assertFalse(locked)
        val v = frame.views.single()
        assertFalse(v.lockable)
        val expected = dir(60.0)
        for (i in 0..2) assertEquals(expected[i] * cfg.homePinDistanceM.toFloat(), v.pos[i], 1e-3f)
    }

    @Test fun freshObjectDoesNotLockItselfUntilLookedAway() {
        val h = HomeTracker(cfg)
        h.align(dir(0.0), up)
        val o = note("p", Placement(0.0, 0.0, 2.0))
        h.suppressLock(o)
        var locked = false
        repeat(180) { if (h.update(1f / 60f, dir(0.0), listOf(o), null).events.any { it is WorldTracker.Event.Locked }) locked = true }
        assertFalse(locked)
        repeat(10) { h.update(1f / 60f, dir(90.0), listOf(o), null) }
        repeat(180) { if (h.update(1f / 60f, dir(0.0), listOf(o), null).events.any { it is WorldTracker.Event.Locked }) locked = true }
        assertTrue(locked)
    }

    @Test fun idsAreRecognisable() {
        val n = note("abc", Placement(0.0, 0.0, 2.0)).asNode()
        assertTrue(HomeObject.isHomeNodeId(n.id))
        assertEquals("abc", HomeObject.objectIdOf(n.id))
        assertFalse(HomeObject.isHomeNodeId("abc"))
    }
}

class GearTest {
    @Test fun catalogueMatchesTheLootSystem() {
        assertEquals(8, GearType.values().size)
        assertEquals(3, GearType.values().count { it.slot == GearSlot.OFFENSE })
        assertEquals(3, GearType.values().count { it.slot == GearSlot.DEFENSE })
        assertEquals(2, GearType.values().count { it.slot == GearSlot.UTILITY })
        assertEquals(listOf(1, 2, 3, 4), GearTier.values().map { it.number })
    }

    @Test fun stashHasTwentySlotsByDefault() {
        val slots = Config().stashSlots
        assertTrue(Stash.hasRoom(slots - 1, slots))
        assertFalse(Stash.hasRoom(slots, slots))
    }

    @Test fun lockSteadiesFromTheRestingGlitch() {
        assertEquals(1f, LockEngine.glitchFor(0f), 1e-6f)
        assertEquals(0.15f, LockEngine.glitchFor(1f), 1e-6f)
        // Never fully static: a trace of instability always remains (Art Constraints 6).
        assertEquals(0.05f, LockEngine.glitchFor(1f, 0.22f), 1e-6f)
        assertEquals(0.55f * 0.15f, LockEngine.glitchFor(1f, 0.55f), 1e-6f)
    }
}

class CameraGeometryTest {
    private fun det(m: DoubleArray) =
        m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6])

    @Test fun cameraToDeviceIsAProperRotationForEveryOrientation() {
        for (o in intArrayOf(0, 90, 180, 270)) assertEquals("orientation $o", 1.0, det(CameraGeometry.cameraToDevice(o)), 1e-12)
    }

    @Test fun typicalBackCameraAxes() {
        // SENSOR_ORIENTATION 90, the usual back camera.
        val m = CameraGeometry.cameraToDevice(90)
        // Straight ahead in the image = out of the phone's back.
        val ahead = CameraGeometry.apply(m, doubleArrayOf(0.0, 0.0, 1.0))
        assertEquals(-1.0, ahead[2], 1e-12)
        // Raw -x is "up" in the upright picture = device +y.
        val up = CameraGeometry.apply(m, doubleArrayOf(-1.0, 0.0, 0.0))
        assertEquals(1.0, up[1], 1e-12)
        // Raw +y (down in the raw image) points to the device's left on screen.
        val rawDown = CameraGeometry.apply(m, doubleArrayOf(0.0, 1.0, 0.0))
        assertEquals(-1.0, rawDown[0], 1e-12)
    }

    @Test fun markerAheadOfAnUprightPhoneLandsAheadInTheWorld() {
        // Phone upright, screen facing -y, camera looking along world +y.
        val deviceToWorld = doubleArrayOf(
            1.0, 0.0, 0.0,
            0.0, 0.0, -1.0,
            0.0, 1.0, 0.0,
        )
        val identity = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        val m = CameraGeometry.markerInWorld(0, identity, doubleArrayOf(0.0, 0.0, 2.0), deviceToWorld, CameraGeometry.cameraToDevice(90))
        assertEquals(0.0, m.position[0], 1e-9)
        assertEquals(2.0, m.position[1], 1e-9)
        assertEquals(0.0, m.position[2], 1e-9)
        assertEquals(2.0, m.distanceM, 1e-9)
        assertEquals(1.0, det(m.rotation), 1e-9)
    }

    @Test fun intrinsicsScaleFromTheActiveArray() {
        val cal = floatArrayOf(3000f, 3000f, 2000f, 1500f, 0f)
        val k = CameraGeometry.intrinsics(1280, 960, 4000, 3000, cal, 0f, 0f)
        assertEquals(960.0, k.fx, 1e-9)
        assertEquals(640.0, k.cx, 1e-9)
        assertEquals(480.0, k.cy, 1e-9)
        // 16:9 stream from a 4:3 sensor: top and bottom are cropped, cy shifts accordingly.
        val w = CameraGeometry.intrinsics(1280, 720, 4000, 3000, cal, 0f, 0f)
        assertEquals(360.0, w.cy, 1e-9)
        // No calibration: focal length over sensor width.
        val f = CameraGeometry.intrinsics(1280, 960, 4000, 3000, null, 4.0f, 5.0f)
        assertEquals(1024.0, f.fx, 1e-6)
        assertEquals(640.0, f.cx, 1e-9)
    }
}

class MarkerViewsTest {
    @Test fun rotationBecomesColumnMajorAndViewIsNotLockable() {
        // 90 deg about z: x -> y.
        val r = doubleArrayOf(0.0, -1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)
        val v = MarkerViews.view(CameraGeometry.MarkerPose(3, doubleArrayOf(0.0, 2.0, 0.0), r, 2.0), 0.16)
        val m = v.rotation!!
        // Column 0 (x axis image) must be (0, 1, 0).
        assertEquals(0f, m[0], 1e-6f)
        assertEquals(1f, m[1], 1e-6f)
        assertEquals(1f, m[15], 1e-6f)
        assertFalse(v.lockable)
        assertEquals(0.16f, v.markerSizeM, 1e-6f)
        assertEquals(2f, v.pos[1], 1e-6f)
    }
}

class FieldTestsTest {
    /** config.json, found from the module dir (Gradle) or the android dir (local runs). */
    private val configText: String = listOf("src/main/assets/config.json", "app/src/main/assets/config.json")
        .map { java.io.File(it) }.first { it.exists() }.readText()

    private fun configValue(key: String): Double? =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*(-?[0-9.]+)").find(configText)?.groupValues?.get(1)?.toDouble()

    @Test fun idsAreUniqueAndEveryTestIsComplete() {
        val ids = FieldTests.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (t in FieldTests.all) {
            assertTrue(t.id, t.steps.isNotEmpty() && t.check.isNotEmpty() && t.goal.isNotBlank())
        }
    }

    @Test fun everyTunableExistsInConfigAndItsDefaultFitsTheSlider() {
        for (t in FieldTests.all) for (u in t.tunables) {
            val v = configValue(u.key)
            assertNotNull("${t.id}: ${u.key} missing in config.json", v)
            assertTrue("${t.id}: ${u.key}=$v outside ${u.min}..${u.max}", v!! >= u.min - 1e-9 && v <= u.max + 1e-9)
            assertTrue("${u.key}: slider needs steps", u.steps > 0)
        }
    }

    @Test fun sliderPositionsRoundTrip() {
        val u = FieldTests.Tunable("lockTimeS", "x", 0.3, 3.0, 0.1, "s")
        assertEquals(27, u.steps)
        assertEquals(1.1, u.valueAt(u.positionOf(1.1)), 1e-9)
        assertEquals(0.3, u.valueAt(-5), 1e-9)
        assertEquals(3.0, u.valueAt(999), 1e-9)
    }

    @Test fun reportMentionsClaudeAndMarksChangedValues() {
        val test = FieldTests.byId("lock")!!
        val input = FieldReport.Input(
            test, 1, FieldReport.Status.PROBLEM, "Rastet zu schnell ein\nzweite Zeile",
            mapOf("lockAngleDeg" to 7.0, "lockTimeS" to 1.6, "lockDecayS" to 0.6),
            mapOf("lockAngleDeg" to 7.0, "lockTimeS" to 1.1, "lockDecayS" to 0.6),
            listOf("FPS 58"), "0.0a-11", "Pixel 9 Pro",
        )
        val body = FieldReport.body(input, mentionClaude = true)
        assertTrue(body.startsWith("@claude"))
        assertTrue(body.contains("`lockTimeS` | 1.6 s **ge\u00e4ndert** | 1.1 s"))
        assertFalse(body.contains("`lockAngleDeg` | 7 \u00b0 **ge\u00e4ndert**"))
        assertTrue(body.contains("Schritt:** 2/4"))
        assertEquals("Feldtest Gyro-Lock: das Gef\u00fchl: Rastet zu schnell ein", FieldReport.title(input))
        assertFalse(FieldReport.body(input, mentionClaude = false).contains("@claude"))
    }
}
