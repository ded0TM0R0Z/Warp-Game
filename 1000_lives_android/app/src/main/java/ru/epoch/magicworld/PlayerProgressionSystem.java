package ru.epoch.magicworld;

import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.RpgProfile;

/** Action-driven progression. Walking builds endurance, free strikes build strength, meditation builds wisdom. */
public final class PlayerProgressionSystem {
    public static final long ENDURANCE_INTERVAL_MS = 60_000L;
    public static final long STRENGTH_HIT_COOLDOWN_MS = 900L;
    private static final long MEDITATION_MANA_INTERVAL_MS = 2_000L;
    private static final long MEDITATION_WISDOM_INTERVAL_MS = 30_000L;
    private static final long MEDITATION_INTELLIGENCE_INTERVAL_MS = 180_000L;

    public static final class Update {
        public final boolean changed;
        public final boolean died;
        public final String message;
        private Update(boolean changed, boolean died, String message) {
            this.changed = changed; this.died = died; this.message = message == null ? "" : message;
        }
    }

    private long lastUpdateMs = Long.MIN_VALUE;
    private long enduranceProgressMs;
    private long manaProgressMs;
    private long wisdomProgressMs;
    private long intelligenceProgressMs;
    private long lastStrengthHitMs = Long.MIN_VALUE;
    private String currentZoneId = "";
    private int zoneVisitXp;
    private long restUntilMs;

    public Update advance(RpgProfile profile, AttributeTrainingZones.Zone zone,
                          boolean meditating, long nowMs) {
        return advance(profile, zone, meditating, false, nowMs);
    }

    /** moving must be true only when the player actually changed world position. */
    public Update advance(RpgProfile profile, AttributeTrainingZones.Zone zone,
                          boolean meditating, boolean moving, long nowMs) {
        if (profile == null || nowMs < 0L) return new Update(false, false, "");
        RpgCharacter character = profile.getCharacter();
        if (!character.isAlive()) return new Update(false, true, "Персонаж погиб.");
        if (lastUpdateMs == Long.MIN_VALUE) {
            lastUpdateMs = nowMs;
            currentZoneId = zone == null ? "" : zone.id;
            return new Update(false, false, "");
        }

        long elapsed = Math.max(0L, Math.min(2_000L, nowMs - lastUpdateMs));
        lastUpdateMs = nowMs;
        String nextZoneId = zone == null ? "" : zone.id;
        if (!currentZoneId.equals(nextZoneId)) {
            if (!currentZoneId.isEmpty()) restUntilMs = nowMs + AttributeTrainingZones.REST_INTERVAL_MS;
            currentZoneId = nextZoneId;
            zoneVisitXp = 0;
        }

        boolean changed = false;
        String message = "";
        boolean zoneReady = zone != null && nowMs >= restUntilMs;

        // The first endurance points come naturally from exploring on foot, not from a special site.
        if (moving && !meditating && character.isAlive()) {
            float multiplier = zoneReady && zone.attribute == AttributeTrainingZones.Attribute.ENDURANCE
                && zone.canTrain(character.getEndurance()) ? zone.multiplier : 1f;
            enduranceProgressMs += elapsed;
            long interval = Math.max(1_000L, Math.round(ENDURANCE_INTERVAL_MS / multiplier));
            while (enduranceProgressMs >= interval && character.isAlive()) {
                enduranceProgressMs -= interval;
                if (character.trainEndurance()) {
                    changed = true;
                    message = "Выносливость +1";
                    if (zoneReady && zone.attribute == AttributeTrainingZones.Attribute.ENDURANCE)
                        awardZoneExperience(character, zone, character.getEndurance());
                }
            }
        }

        if (meditating && character.isAlive()) {
            manaProgressMs += elapsed;
            while (manaProgressMs >= MEDITATION_MANA_INTERVAL_MS) {
                manaProgressMs -= MEDITATION_MANA_INTERVAL_MS;
                int before = character.getCurrentMana();
                character.restoreMana(3);
                changed |= character.getCurrentMana() > before;
            }
            float wisdomMultiplier = zoneReady && zone.attribute == AttributeTrainingZones.Attribute.WISDOM
                && zone.canTrain(character.getWisdom()) ? zone.multiplier : 1f;
            long wisdomInterval = Math.max(1_000L,
                Math.round(MEDITATION_WISDOM_INTERVAL_MS / wisdomMultiplier));
            wisdomProgressMs += elapsed;
            while (wisdomProgressMs >= wisdomInterval && character.isAlive()) {
                wisdomProgressMs -= wisdomInterval;
                if (character.trainWisdom()) {
                    changed = true;
                    message = "Мудрость +1";
                    if (zoneReady && zone.attribute == AttributeTrainingZones.Attribute.WISDOM)
                        awardZoneExperience(character, zone, character.getWisdom());
                }
            }
            long intelligenceInterval = Math.max(30_000L,
                Math.round(MEDITATION_INTELLIGENCE_INTERVAL_MS / wisdomMultiplier));
            intelligenceProgressMs += elapsed;
            while (intelligenceProgressMs >= intelligenceInterval && character.isAlive()) {
                intelligenceProgressMs -= intelligenceInterval;
                if (character.trainIntelligence()) {
                    changed = true;
                    message = "Интеллект +1";
                }
            }
        } else {
            manaProgressMs = 0L;
            wisdomProgressMs = 0L;
            intelligenceProgressMs = 0L;
        }

        return new Update(changed, !character.isAlive(), message);
    }

    /** Every deliberate air strike develops strength; advanced strength sites multiply the gain. */
    public Update recordPhysicalHit(RpgProfile profile, AttributeTrainingZones.Zone zone, long nowMs) {
        if (profile == null || !profile.getCharacter().isAlive())
            return new Update(false, true, "Нельзя тренироваться в таком состоянии.");
        if (nowMs < 0L) return new Update(false, false, "");
        if (lastStrengthHitMs != Long.MIN_VALUE && nowMs - lastStrengthHitMs < STRENGTH_HIT_COOLDOWN_MS)
            return new Update(false, false, "");
        lastStrengthHitMs = nowMs;
        RpgCharacter character = profile.getCharacter();
        if (zone != null && zone.attribute == AttributeTrainingZones.Attribute.STRENGTH) {
            if (nowMs < restUntilMs)
                return new Update(false, false, zone.name + ": отдых после предыдущей тренировки");
            if (!zone.canTrain(character.getStrength()))
                return new Update(false, false, zone.name + ": требуется сила " + zone.requiredAttribute);
        }
        int gain = zone != null && zone.attribute == AttributeTrainingZones.Attribute.STRENGTH
            ? Math.max(1, Math.round(zone.multiplier)) : 1;
        int gained = 0;
        for (int i = 0; i < gain; i++) if (character.trainStrength()) gained++;
        if (gained > 0 && zone != null && zone.attribute == AttributeTrainingZones.Attribute.STRENGTH)
            awardZoneExperience(character, zone, character.getStrength());
        return new Update(gained > 0, false, gained > 0
            ? "Сила +" + gained : "Сила достигла предельного значения.");
    }

    private void awardZoneExperience(RpgCharacter character, AttributeTrainingZones.Zone zone,
                                     int currentAttribute) {
        int remaining = Math.max(0, AttributeTrainingZones.MAX_XP_PER_VISIT - zoneVisitXp);
        int reward = Math.min(remaining, AttributeTrainingZones.reward(zone, currentAttribute));
        if (reward > 0) { character.addExperience(reward); zoneVisitXp += reward; }
    }

    public void reset() {
        lastUpdateMs = Long.MIN_VALUE;
        enduranceProgressMs = 0L; manaProgressMs = 0L;
        wisdomProgressMs = 0L; intelligenceProgressMs = 0L;
        currentZoneId = ""; zoneVisitXp = 0;
    }
}
