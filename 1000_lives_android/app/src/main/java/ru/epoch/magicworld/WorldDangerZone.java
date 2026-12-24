package ru.epoch.magicworld;

/** Lightweight hazard volume shared by resident and wildlife perception. */
public final class WorldDangerZone {
    public static final int MAX_ZONES_PER_SIMULATION = 256;
    private final long id;
    private final float x;
    private final float z;
    private final float radius;
    private boolean active = true;

    public WorldDangerZone(long id, float x, float z, float radius) {
        if (id < 0L) throw new IllegalArgumentException("id must be non-negative");
        this.id = id;
        this.x = finite(x);
        this.z = finite(z);
        this.radius = Math.max(0.5f, Math.abs(finite(radius)));
    }

    public long id() { return id; }
    public float x() { return x; }
    public float z() { return z; }
    public float radius() { return radius; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }

    public boolean threatens(float pointX, float pointZ, float awarenessRange) {
        if (!active) return false;
        float dx = pointX - x;
        float dz = pointZ - z;
        float range = radius + Math.max(0f, finite(awarenessRange));
        return dx * dx + dz * dz <= range * range;
    }

    private static float finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }
}
