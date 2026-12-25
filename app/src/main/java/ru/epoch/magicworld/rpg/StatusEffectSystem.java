package ru.epoch.magicworld.rpg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic timed effects. Time is supplied by the simulation, so pausing or
 * accelerating the world does not depend on wall-clock timers.
 */
public final class StatusEffectSystem {
    public enum Type {
        POISON, BURN, REGENERATION, MANA_REGENERATION,
        FOCUS, WEAKNESS, GUARD, EXPOSED
    }

    /** Read-only effect information for resident panels and combat previews. */
    public static final class EffectSnapshot {
        public final Type type;
        public final int magnitude;
        public final long remainingMs;

        private EffectSnapshot(Type type, int magnitude, long remainingMs) {
            this.type = type;
            this.magnitude = magnitude;
            this.remainingMs = remainingMs;
        }
    }

    public static final class TickResult {
        public final Type type;
        public final int ticksApplied;
        public final int amountApplied;
        public final boolean defeated;

        private TickResult(Type type, int ticksApplied, int amountApplied, boolean defeated) {
            this.type = type;
            this.ticksApplied = ticksApplied;
            this.amountApplied = amountApplied;
            this.defeated = defeated;
        }
    }

    private static final class ActiveEffect {
        final Type type;
        int magnitude;
        long expiresAt;
        long nextTickAt;
        final long intervalMs;

        ActiveEffect(Type type, int magnitude, long expiresAt, long nextTickAt, long intervalMs) {
            this.type = type;
            this.magnitude = magnitude;
            this.expiresAt = expiresAt;
            this.nextTickAt = nextTickAt;
            this.intervalMs = intervalMs;
        }
    }

    private final Map<RpgCharacter, Map<Type, ActiveEffect>> active = new LinkedHashMap<>();

    /**
     * Applies or refreshes an effect. Periodic effects require intervalMs > 0;
     * modifiers use intervalMs == 0. Reapplication extends duration and keeps
     * the stronger magnitude rather than creating duplicate stacks.
     */
    public boolean apply(RpgCharacter character, Type type, int magnitude,
                         long durationMs, long intervalMs, long nowMs) {
        if (character == null || !character.isAlive() || type == null || magnitude <= 0
                || durationMs <= 0 || intervalMs < 0 || nowMs < 0) return false;
        boolean periodic = isPeriodic(type);
        if (periodic != (intervalMs > 0)) return false;
        long expiresAt = saturatedAdd(nowMs, durationMs);
        long nextTickAt = periodic ? saturatedAdd(nowMs, intervalMs) : Long.MAX_VALUE;
        Map<Type, ActiveEffect> effects = active.get(character);
        if (effects == null) {
            effects = new LinkedHashMap<>();
            active.put(character, effects);
        }
        ActiveEffect existing = effects.get(type);
        if (existing == null) {
            effects.put(type, new ActiveEffect(type, magnitude, expiresAt, nextTickAt, intervalMs));
        } else {
            existing.magnitude = Math.max(existing.magnitude, magnitude);
            existing.expiresAt = Math.max(existing.expiresAt, expiresAt);
            if (periodic) existing.nextTickAt = Math.min(existing.nextTickAt, nextTickAt);
        }
        return true;
    }

    /** Advances all effects to the supplied simulation time and returns applied ticks. */
    public List<TickResult> advance(long nowMs) {
        if (nowMs < 0 || active.isEmpty()) return Collections.emptyList();
        List<TickResult> results = null;
        Iterator<Map.Entry<RpgCharacter, Map<Type, ActiveEffect>>> characters =
                active.entrySet().iterator();
        while (characters.hasNext()) {
            Map.Entry<RpgCharacter, Map<Type, ActiveEffect>> characterEntry = characters.next();
            RpgCharacter character = characterEntry.getKey();
            if (!character.isAlive()) {
                characters.remove();
                continue;
            }
            Iterator<ActiveEffect> effects = characterEntry.getValue().values().iterator();
            boolean defeatedDuringAdvance = false;
            while (effects.hasNext()) {
                ActiveEffect effect = effects.next();
                if (isPeriodic(effect.type) && effect.nextTickAt <= nowMs
                        && effect.nextTickAt <= effect.expiresAt) {
                    long lastTick = Math.min(nowMs, effect.expiresAt);
                    long ticksLong = 1L + (lastTick - effect.nextTickAt) / effect.intervalMs;
                    int ticks = (int) Math.min(Integer.MAX_VALUE, ticksLong);
                    long totalLong = Math.min(Integer.MAX_VALUE, (long) effect.magnitude * ticks);
                    int amount = (int) totalLong;
                    int beforeHealth = character.getCurrentHealth();
                    if (effect.type == Type.POISON || effect.type == Type.BURN) {
                        character.damage(amount);
                        amount = beforeHealth - character.getCurrentHealth();
                    } else if (effect.type == Type.REGENERATION) {
                        int before = character.getCurrentHealth();
                        character.heal(amount);
                        amount = character.getCurrentHealth() - before;
                    } else {
                        int before = character.getCurrentMana();
                        character.restoreMana(amount);
                        amount = character.getCurrentMana() - before;
                    }
                    boolean defeated = beforeHealth > 0 && !character.isAlive();
                    if (results == null) results = new ArrayList<>();
                    results.add(new TickResult(effect.type, ticks, amount, defeated));
                    effect.nextTickAt = saturatedAdd(effect.nextTickAt,
                            saturatedMultiply(effect.intervalMs, ticksLong));
                    if (!character.isAlive()) {
                        defeatedDuringAdvance = true;
                        break;
                    }
                }
                if (nowMs >= effect.expiresAt) effects.remove();
            }
            if (defeatedDuringAdvance || characterEntry.getValue().isEmpty()) characters.remove();
        }
        return results == null ? Collections.<TickResult>emptyList()
                : Collections.unmodifiableList(results);
    }

    /** Returns active effects in stable application order without exposing mutable state. */
    public List<EffectSnapshot> getActiveEffects(RpgCharacter character, long nowMs) {
        if (character == null || nowMs < 0) return Collections.emptyList();
        Map<Type, ActiveEffect> effects = active.get(character);
        if (effects == null || effects.isEmpty()) return Collections.emptyList();
        List<EffectSnapshot> snapshots = new ArrayList<>();
        for (ActiveEffect effect : effects.values()) {
            long remaining = effect.expiresAt <= nowMs ? 0 : effect.expiresAt - nowMs;
            if (remaining > 0) snapshots.add(new EffectSnapshot(effect.type, effect.magnitude, remaining));
        }
        return Collections.unmodifiableList(snapshots);
    }

    /**
     * Time-aware queries should be used by UI and simulation code that may inspect
     * effects between advance() calls. The legacy overloads below assume the caller
     * has already advanced the system to its current simulation time.
     */
    public int getMagnitude(RpgCharacter character, Type type, long nowMs) {
        return modifier(character, type, nowMs);
    }

    public boolean has(RpgCharacter character, Type type, long nowMs) {
        if (character == null || type == null || nowMs < 0) return false;
        Map<Type, ActiveEffect> effects = active.get(character);
        ActiveEffect effect = effects == null ? null : effects.get(type);
        return effect != null && effect.expiresAt > nowMs;
    }

    public int getAttackModifier(RpgCharacter character, long nowMs) {
        return modifier(character, Type.FOCUS, nowMs)
                - modifier(character, Type.WEAKNESS, nowMs);
    }

    public int getDefenseModifier(RpgCharacter character, long nowMs) {
        return modifier(character, Type.GUARD, nowMs);
    }

    /** Percentage increase to damage received, capped to prevent unbounded multipliers. */
    public int getDamageTakenPercent(RpgCharacter character, long nowMs) {
        return Math.min(100, modifier(character, Type.EXPOSED, nowMs));
    }

    /** Legacy query; call advance(nowMs) first or use the time-aware overload. */
    public int getMagnitude(RpgCharacter character, Type type) {
        return modifier(character, type);
    }

    /** Legacy query; call advance(nowMs) first or use the time-aware overload. */
    public boolean has(RpgCharacter character, Type type) {
        Map<Type, ActiveEffect> effects = active.get(character);
        return effects != null && effects.containsKey(type);
    }

    /** Legacy query; call advance(nowMs) first or use the time-aware overload. */
    public int getAttackModifier(RpgCharacter character) {
        return modifier(character, Type.FOCUS) - modifier(character, Type.WEAKNESS);
    }

    /** Legacy query; call advance(nowMs) first or use the time-aware overload. */
    public int getDefenseModifier(RpgCharacter character) {
        return modifier(character, Type.GUARD);
    }

    /** Legacy query; call advance(nowMs) first or use the time-aware overload. */
    public int getDamageTakenPercent(RpgCharacter character) {
        return Math.min(100, modifier(character, Type.EXPOSED));
    }

    public void clear(RpgCharacter character) {
        if (character != null) active.remove(character);
    }

    public void clearAll() {
        active.clear();
    }

    private int modifier(RpgCharacter character, Type type) {
        Map<Type, ActiveEffect> effects = active.get(character);
        ActiveEffect effect = effects == null ? null : effects.get(type);
        return effect == null ? 0 : effect.magnitude;
    }

    private int modifier(RpgCharacter character, Type type, long nowMs) {
        if (character == null || type == null || nowMs < 0) return 0;
        Map<Type, ActiveEffect> effects = active.get(character);
        ActiveEffect effect = effects == null ? null : effects.get(type);
        return effect == null || effect.expiresAt <= nowMs ? 0 : effect.magnitude;
    }

    private static boolean isPeriodic(Type type) {
        return type == Type.POISON || type == Type.BURN
                || type == Type.REGENERATION || type == Type.MANA_REGENERATION;
    }

    private static long saturatedAdd(long left, long right) {
        return left > Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right;
    }

    private static long saturatedMultiply(long left, long right) {
        if (left == 0 || right == 0) return 0;
        return left > Long.MAX_VALUE / right ? Long.MAX_VALUE : left * right;
    }
}
