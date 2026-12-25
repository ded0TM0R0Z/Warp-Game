package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WorldDangerZoneTest {
    @Test
    public void threatRangeIncludesRadiusAndAwareness() {
        WorldDangerZone danger = new WorldDangerZone(1L, 0f, 0f, 5f);
        assertTrue(danger.threatens(4f, 0f, 0f));
        assertTrue(danger.threatens(10f, 0f, 5f));
        assertFalse(danger.threatens(10.1f, 0f, 5f));
    }

    @Test
    public void inactiveDangerDoesNotThreaten() {
        WorldDangerZone danger = new WorldDangerZone(2L, 0f, 0f, 5f);
        danger.setActive(false);
        assertFalse(danger.threatens(0f, 0f, 100f));
    }

    @Test
    public void invalidCoordinatesAndRadiusAreSanitized() {
        WorldDangerZone danger = new WorldDangerZone(3L,
            Float.NaN, Float.POSITIVE_INFINITY, Float.NaN);
        assertEquals(0f, danger.x(), 0f);
        assertEquals(0f, danger.z(), 0f);
        assertEquals(0.5f, danger.radius(), 0f);
        assertTrue(danger.threatens(0f, 0f, 0f));
    }

    @Test
    public void dangerKindsHaveReadableLabels() {
        assertEquals("хищника",
            new WorldDangerZone(4L, 0f, 0f, 1f).label());
        assertEquals("монстра",
            new WorldDangerZone(5L, 0f, 0f, 1f, WorldDangerZone.Kind.MONSTER).label());
        assertEquals("огонь",
            new WorldDangerZone(6L, 0f, 0f, 1f, WorldDangerZone.Kind.FIRE).label());
        assertEquals("опасность",
            new WorldDangerZone(7L, 0f, 0f, 1f, WorldDangerZone.Kind.HAZARD).label());
    }
}
