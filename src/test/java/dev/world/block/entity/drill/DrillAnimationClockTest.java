package dev.world.block.entity.drill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DrillAnimationClockTest {
    @Test
    void startsAtRestAndSpinsUpSmoothly() {
        DrillAnimationClock clock = new DrillAnimationClock();
        assertEquals(0.0D, clock.advance(10.0D, true));
        assertEquals(0.0D, clock.speed());

        clock.advance(10.5D, true);
        double quarterTickSpeed = clock.speed();
        assertTrue(quarterTickSpeed > 0.0D && quarterTickSpeed < 1.0D);

        double previousSpeed = quarterTickSpeed;
        double previousTime = clock.advance(11.0D, true);
        assertTrue(clock.speed() > previousSpeed, "Working ticks must keep accelerating");
        double afterOneTick = clock.advance(11.0D, true);
        assertEquals(previousTime, afterOneTick, "Repeated seek time must not advance");
    }

    @Test
    void reachesFullSpeedAfterAFiniteSpinUp() {
        DrillAnimationClock clock = new DrillAnimationClock();
        clock.advance(0.0D, true);
        for (int tick = 0; tick < 20; tick++) {
            clock.advance(tick + 1.0D, true);
        }
        assertEquals(1.0D, clock.speed());
        double atFull = clock.advance(21.0D, true);
        double nextFull = clock.advance(22.0D, true);
        assertEquals(DrillAnimationClock.WORK_SPEED, nextFull - atFull, 1.0E-9D);
    }

    @Test
    void powerLossStopsQuicklyButNotInstantlyAndKeepsCoastingSmoothly() {
        DrillAnimationClock clock = new DrillAnimationClock();
        clock.advance(0.0D, true);
        for (int tick = 0; tick < 20; tick++) {
            clock.advance(tick + 1.0D, true);
        }
        double runningTime = clock.advance(21.0D, true);

        clock.advance(21.5D, false);
        double earlyStopSpeed = clock.speed();
        assertTrue(
                earlyStopSpeed > 0.0D && earlyStopSpeed < 1.0D,
                "The rotor should coast briefly, not snap to a stop");
        double coasting = clock.advance(22.0D, false);
        assertTrue(coasting > runningTime, "Coasting still advances the visible rotation");
        assertTrue(clock.speed() < earlyStopSpeed, "Coasting must slow down");

        for (int tick = 0; tick < 8; tick++) {
            clock.advance(23.0D + tick, false);
        }
        assertEquals(0.0D, clock.speed(), "Power loss must stop the visible rotor quickly");
        double stopped = clock.advance(40.0D, false);
        assertEquals(clock.advance(100.0D, false), stopped, "A stopped rotor must stay frozen");
    }

    @Test
    void restartFromPartialSpeedContinuesWithoutResetOrJump() {
        DrillAnimationClock clock = new DrillAnimationClock();
        clock.advance(0.0D, true);
        for (int tick = 0; tick < 20; tick++) {
            clock.advance(tick + 1.0D, true);
        }
        clock.advance(21.0D, false);
        clock.advance(21.5D, false);
        double beforeRestart = clock.advance(22.0D, false);
        double speedBeforeRestart = clock.speed();
        assertTrue(speedBeforeRestart > 0.0D && speedBeforeRestart < 1.0D);

        double afterHalfTick = clock.advance(22.5D, true);
        assertTrue(
                afterHalfTick > beforeRestart,
                "Restart continues advancing from the current phase");
        assertTrue(
                clock.speed() > speedBeforeRestart,
                "Restart must accelerate from the current speed instead of restarting at zero");
        assertTrue(clock.advance(23.0D, true) > afterHalfTick);
    }

    @Test
    void heavyOreLoadSlowsSpinUpAndBrakesFaster() {
        DrillAnimationClock light = new DrillAnimationClock();
        DrillAnimationClock heavy = new DrillAnimationClock();
        light.advance(0.0D, true, 0.0D);
        heavy.advance(0.0D, true, 1.0D);
        for (int tick = 0; tick < 3; tick++) {
            light.advance(tick + 1.0D, true, 0.0D);
            heavy.advance(tick + 1.0D, true, 1.0D);
        }
        assertTrue(light.speed() > heavy.speed(), "Harder ore load must slow the visual spin-up");

        DrillAnimationClock lightStop = new DrillAnimationClock();
        DrillAnimationClock heavyStop = new DrillAnimationClock();
        lightStop.advance(0.0D, true);
        heavyStop.advance(0.0D, true);
        for (int tick = 0; tick < 20; tick++) {
            lightStop.advance(tick + 1.0D, true);
            heavyStop.advance(tick + 1.0D, true);
        }
        lightStop.advance(21.0D, false, 0.0D);
        heavyStop.advance(21.0D, false, 1.0D);
        assertTrue(
                heavyStop.speed() < lightStop.speed(),
                "Ore resistance should help brake the visible rotor");
    }

    @Test
    void staysRestingWhenStartedIdle() {
        DrillAnimationClock clock = new DrillAnimationClock();
        assertEquals(0.0D, clock.advance(0.0D, false));
        assertEquals(0.0D, clock.advance(40.0D, false));
        assertEquals(0.0D, clock.speed());

        clock.advance(41.0D, true);
        assertTrue(clock.speed() > 0.0D, "Starting work must spin the rotor up from rest");
    }

    @Test
    void ignoresBackwardSeekTime() {
        DrillAnimationClock clock = new DrillAnimationClock();
        clock.advance(10.0D, true);
        double at12 = clock.advance(12.0D, true);
        assertTrue(at12 > 0.0D);
        assertEquals(at12, clock.advance(1.0D, true));
        assertTrue(clock.advance(2.0D, true) > at12);
    }

    @Test
    void hardnessMapsToBoundedResistance() {
        assertEquals(0.25D, DrillAnimationClock.resistanceFromHardness(0.0F));
        assertEquals(1.0D, DrillAnimationClock.resistanceFromHardness(3.0F));
        assertEquals(1.0D, DrillAnimationClock.resistanceFromHardness(50.0F));
        assertEquals(1.0D, DrillAnimationClock.resistanceFromHardness(-1.0F));
        assertEquals(
                DrillAnimationClock.defaultOreResistance(),
                DrillAnimationClock.resistanceFromHardness(Float.NaN));
    }
}
