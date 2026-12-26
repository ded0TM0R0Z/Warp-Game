package ru.epoch.magicworld;

/** Accumulates world time independently from real time and supports pausing and speed changes. */
final class WorldClock {
    static final float MIN_SPEED = 0f, MAX_SPEED = 100f;
    private long worldTimeMs, lastRealtimeMs;
    private float speed = 1f;

    WorldClock(long realtimeNowMs, float initialPhase) {
        lastRealtimeMs = realtimeNowMs;
        float phase = (!Float.isNaN(initialPhase) && !Float.isInfinite(initialPhase)) ? initialPhase : 0f;
        phase -= (float)Math.floor(phase);
        worldTimeMs = Math.round(WorldLighting.CYCLE_DURATION_MS * phase);
    }

    synchronized void reanchor(long now) { lastRealtimeMs=now; }

    synchronized void restore(long time, long now) {
        worldTimeMs=Math.max(0,time);
        reanchor(now);
    }

    synchronized long getWorldTimeMs(long realtimeNowMs) {
        advance(realtimeNowMs);
        return worldTimeMs;
    }

    synchronized void setSpeed(float nextSpeed, long realtimeNowMs) {
        advance(realtimeNowMs);
        if (Float.isNaN(nextSpeed) || Float.isInfinite(nextSpeed)) nextSpeed = 1f;
        speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED, nextSpeed));
    }

    synchronized float getSpeed() { return speed; }

    private void advance(long realtimeNowMs) {
        long delta = realtimeNowMs - lastRealtimeMs;
        if (delta > 0L && speed > 0f) worldTimeMs += Math.round(delta * speed);
        if (realtimeNowMs > lastRealtimeMs) lastRealtimeMs = realtimeNowMs;
    }
}
