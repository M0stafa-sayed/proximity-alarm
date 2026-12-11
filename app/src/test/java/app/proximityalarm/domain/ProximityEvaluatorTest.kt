package app.proximityalarm.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos

class ProximityEvaluatorTest {
    private val destLat = 30.0
    private val destLon = 31.0
    private val mPerDegLat = Math.toRadians(1.0) * GeoMath.EARTH_RADIUS_M
    private var clock = 0L

    /** A fix [north] metres north and [east] metres east of the destination. */
    private fun fix(north: Double, east: Double = 0.0, acc: Float = 10f, speed: Float? = 0f, age: Long = 0): Fix {
        clock += 5_000
        val lat = destLat + north / mPerDegLat
        val lon = destLon + east / (mPerDegLat * cos(Math.toRadians(destLat)))
        return Fix(lat, lon, acc, speed, age, clock)
    }

    private fun ProximityEvaluator.eval(status: AlarmStatus, f: Fix, radius: Double = 500.0) =
        evaluate(1L, status, destLat, destLon, radius, f).decision

    @Test fun haversineOneDegreeOfLatitude() {
        assertEquals(111_195.08, GeoMath.distanceMeters(0.0, 0.0, 1.0, 0.0), 0.5)
    }

    @Test fun haversineMatchesOffsetHelper() {
        val f = fix(500.0)
        assertEquals(500.0, GeoMath.distanceMeters(f.latitude, f.longitude, destLat, destLon), 0.5)
    }

    @Test fun clearlyInsideRingsImmediately() {
        assertEquals(Decision.TRIGGER, ProximityEvaluator().eval(AlarmStatus.ARMED, fix(400.0, acc = 20f)))
    }

    @Test fun borderlineWhileSlowNeedsTwoFixes() {
        val e = ProximityEvaluator()
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(480.0, acc = 40f, speed = 0.5f)))
        assertEquals(Decision.TRIGGER, e.eval(AlarmStatus.ARMED, fix(485.0, acc = 40f, speed = 0.5f)))
    }

    @Test fun singleDriftFixDoesNotRing() {
        val e = ProximityEvaluator()
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(480.0, acc = 40f, speed = 0f)))
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(530.0, acc = 40f, speed = 0f)))
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(490.0, acc = 40f, speed = 0f)))
    }

    @Test fun borderlineAtVehicleSpeedRingsOnFirstFix() {
        assertEquals(Decision.TRIGGER, ProximityEvaluator().eval(AlarmStatus.ARMED, fix(480.0, acc = 40f, speed = 14f)))
    }

    @Test fun inaccurateFixIsIgnored() {
        assertEquals(Decision.IGNORE_FIX, ProximityEvaluator().eval(AlarmStatus.ARMED, fix(0.0, acc = 400f)))
    }

    @Test fun staleFixIsIgnored() {
        assertEquals(Decision.IGNORE_FIX, ProximityEvaluator().eval(AlarmStatus.ARMED, fix(0.0, age = 60_000)))
    }

    @Test fun passingThroughBetweenFixesRings() {
        val e = ProximityEvaluator()
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(-800.0, speed = 25f)))
        // Next fix is already 800 m past the destination: the path crossed the zone.
        assertEquals(Decision.TRIGGER, e.eval(AlarmStatus.ARMED, fix(800.0, speed = 25f)))
    }

    @Test fun pathThatMissesTheZoneDoesNotRing() {
        val e = ProximityEvaluator()
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(-800.0, east = 900.0)))
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.ARMED, fix(800.0, east = 900.0)))
    }

    @Test fun activatedInsideWaitsForExitThenArmsThenRings() {
        val e = ProximityEvaluator()
        assertEquals(Decision.WAIT_FOR_EXIT, e.eval(AlarmStatus.ARMING, fix(100.0)))
        assertEquals(Decision.NO_CHANGE, e.eval(AlarmStatus.WAITING_TO_EXIT, fix(520.0)))  // just outside: still within margin
        assertEquals(Decision.ARM, e.eval(AlarmStatus.WAITING_TO_EXIT, fix(700.0)))
        assertEquals(Decision.TRIGGER, e.eval(AlarmStatus.ARMED, fix(300.0)))
    }

    @Test fun activatedOutsideArmsDirectly() {
        assertEquals(Decision.ARM, ProximityEvaluator().eval(AlarmStatus.ARMING, fix(3_000.0)))
    }

    @Test fun triggeredAlarmNeverRingsAgain() {
        assertEquals(Decision.NO_CHANGE, ProximityEvaluator().eval(AlarmStatus.TRIGGERED, fix(0.0)))
    }

    @Test fun samplingSpeedsUpNearTheBoundary() {
        assertEquals(60_000L, UpdatePolicy.plan(5_000.0, 10f, true).intervalMs)
        assertEquals(5_000L, UpdatePolicy.plan(500.0, 10f, true).intervalMs)
        assertEquals(2_000L, UpdatePolicy.plan(50.0, 10f, true).intervalMs)
        // A fast train shortens the interval for the same distance.
        assertEquals(2_000L, UpdatePolicy.plan(500.0, 40f, true).intervalMs)
        // No fix yet: sample fast with GPS.
        assertEquals(UpdatePolicy.Plan(2_000L, true), UpdatePolicy.plan(null, null, false))
        // Battery-saver preference only relaxes accuracy when far away.
        assertEquals(false, UpdatePolicy.plan(5_000.0, 10f, false).highAccuracy)
        assertEquals(true, UpdatePolicy.plan(300.0, 10f, false).highAccuracy)
    }
}
