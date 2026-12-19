package dev.client.geology.lidar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LidarFrontMotionTest {
    @Test
    void interpolatesServerStepsWithoutJumpingOrPredictingUnreceivedPoints() {
        LidarFrontMotion motion = new LidarFrontMotion();
        motion.reset(20.0F);
        assertEquals(0.0D, motion.advance(12, 20.0F));
        assertEquals(2.0D, motion.advance(12, 20.5F), 1.0E-6D);
        assertEquals(4.0D, motion.advance(24, 21.0F), 1.0E-6D);
        double betweenPackets = motion.advance(24, 22.5F);
        assertTrue(betweenPackets > 4 && betweenPackets < 24);
        assertEquals(24.0D, motion.advance(24, 200.0F));
    }

    @Test
    void newScanStartsFromZero() {
        LidarFrontMotion motion = new LidarFrontMotion();
        motion.advance(200, 1.0F);
        assertEquals(200.0D, motion.advance(200, 4.0F));
        assertEquals(0.0D, motion.advance(3, 5.0F));
        assertEquals(3.0D, motion.advance(3, 8.0F));
    }
}
