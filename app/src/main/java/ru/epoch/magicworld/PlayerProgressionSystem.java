package ru.epoch.magicworld;

import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.RpgProfile;

/** Action-driven player progression. Zone geometry is owned by AttributeTrainingZones. */
public final class PlayerProgressionSystem {
    public static final long ENDURANCE_INTERVAL_MS = 10_000L;
    public static final long STRENGTH_HITS_PER_POINT = 5L;
    private static final long MEDITATION_MANA_INTERVAL_MS = 2_000L;
    private static final long MEDITATION_WISDOM_INTERVAL_MS = 60_000L;
    private static final long MEDITATION_INTELLIGENCE_INTERVAL_MS = 180_000L;

    public static final class Update {
        public final boolean changed;
        public final boolean died;
        public final String message;

        private Update(boolean changed, boolean died, String message) {
            this.changed = changed;
            this.died = died;
            this.message = message == null ? "" : message;
        }
    }

    private long lastUpdateMs = Long.MIN_VALUE;
    private long enduranceProgressMs;
    private long manaProgressMs;
    private long wisdomProgressMs;
    private long intelligenceProgressMs;
    private String currentZoneId = "";
    private int zoneVisitXp;
    private long restUntilMs;
    private int strengthHits;

    public Update advance(RpgProfile profile, AttributeTrainingZones.Zone zone,
                          boolean meditating, long nowMs) {
        if (profile == null || nowMs < 0L) return new Update(false, false, "");
        RpgCharacter character = profile.getCharacter();
        if (!character.isAlive()) return new Update(false, true, "Персонаж погиб.");
        if (lastUpdateMs == Long.MIN_VALUE) {
            lastUpdateMs = nowMs;
            currentZoneId = zone == null ? "" : zone.id;
            return new Update(false, false, zoneLabel(zone, meditating, character.getWisdom(),
                character.getStrength(), character.getEndurance()));
        }

        long elapsed = Math.max(0L, Math.min(2_000L, nowMs - lastUpdateMs));
        lastUpdateMs = nowMs;
        String nextZoneId = zone == null ? "" : zone.id;
        if (!currentZoneId.equals(nextZoneId)) {
            if (!currentZoneId.isEmpty())
                restUntilMs = nowMs + AttributeTrainingZones.REST_INTERVAL_MS;
            currentZoneId = nextZoneId;
            zoneVisitXp = 0;
            enduranceProgressMs = 0L;
            strengthHits = 0;
        }

        boolean changed = false;
        String message = zoneLabel(zone, meditating, character.getWisdom(),
            character.getStrength(), character.getEndurance());
        if (zone != null && nowMs < restUntilMs) {
            message = meditating ? "Медитация продолжается; тренировка зоны отдыхает"
                : zone.name + ": отдых после предыдущей тренировки";
        }

        if (zone != null && zone.attribute == AttributeTrainingZones.Attribute.ENDURANCE
                && nowMs >= restUntilMs) {
            enduranceProgressMs += elapsed;
            while (enduranceProgressMs >= ENDURANCE_INTERVAL_MS && character.isAlive()) {
                enduranceProgressMs -= ENDURANCE_INTERVAL_MS;
                if (zone.canTrain(character.getEndurance())) {
                    boolean gained = character.trainEndurance();
                    changed |= gained;
                    if (gained) awardZoneExperience(character, zone, character.getEndurance());
                    message = zone.name + ": выносливость +1";
                } else {
                    int damage = Math.max(1, zone.danger);
                    character.damage(damage);
                    changed = true;
                    message = zone.name + ": недостаточно выносливости, здоровье -" + damage;
                }
            }
        } else {
            enduranceProgressMs = 0L;
            if (zone != null && zone.attribute == AttributeTrainingZones.Attribute.ENDURANCE
                    && nowMs < restUntilMs)
                message = zone.name + ": отдых после предыдущей тренировки";
        }

        if (meditating && character.isAlive()) {
            manaProgressMs += elapsed;
            while (manaProgressMs >= MEDITATION_MANA_INTERVAL_MS) {
                manaProgressMs -= MEDITATION_MANA_INTERVAL_MS;
                int manaBefore = character.getCurrentMana();
                character.restoreMana(3);
                changed |= character.getCurrentMana() > manaBefore;
            }
            long wisdomInterval = MEDITATION_WISDOM_INTERVAL_MS;
            if (zone != null && zone.attribute == AttributeTrainingZones.Attribute.WISDOM
                    && zone.canTrain(character.getWisdom()) && nowMs >= restUntilMs) {
                wisdomInterval = Math.max(15_000L,
                    Math.round(MEDITATION_WISDOM_INTERVAL_MS / Math.max(1f, zone.multiplier)));
            }
            wisdomProgressMs += elapsed;
            while (wisdomProgressMs >= wisdomInterval && character.isAlive()) {
                wisdomProgressMs -= wisdomInterval;
                if (character.trainWisdom()) {
                    if (zone != null && zone.attribute == AttributeTrainingZones.Attribute.WISDOM
                            && zone.canTrain(character.getWisdom()) && nowMs >= restUntilMs) {
                        awardZoneExperience(character, zone, character.getWisdom());
                    } else {
                        character.addExperience(3);
                    }
                    changed = true;
                    message = zone != null
                        && zone.attribute == AttributeTrainingZones.Attribute.WISDOM
                        ? "Медитация у " + zone.name + ": мудрость +1, мана и магическая сила увеличены"
                        : "Медитация: мудрость +1, мана и магическая сила увеличены";
                }
            }
            long intelligenceInterval = MEDITATION_INTELLIGENCE_INTERVAL_MS;
            if (zone != null && zone.attribute == AttributeTrainingZones.Attribute.WISDOM
                    && zone.canTrain(character.getWisdom()) && nowMs >= restUntilMs) {
                intelligenceInterval = Math.max(90_000L,
                    Math.round(MEDITATION_INTELLIGENCE_INTERVAL_MS / Math.max(1f, zone.multiplier)));
            }
            intelligenceProgressMs += elapsed;
            while (intelligenceProgressMs >= intelligenceInterval && character.isAlive()) {
                intelligenceProgressMs -= intelligenceInterval;
                if (character.trainIntelligence()) {
                    character.addExperience(5);
                    changed = true;
                    message = "Медитация: интеллект +1, эффективность магии увеличена";
                }
            }
        } else {
            manaProgressMs = 0L;
            wisdomProgressMs = 0L;
            intelligenceProgressMs = 0L;
        }

        return new Update(changed, !character.isAlive(),
            !character.isAlive() ? "Персонаж погиб во время тренировки." : message);
    }

    /** Strength zones require deliberate physical strikes instead of passive standing. */
    public Update recordPhysicalHit(RpgProfile profile, AttributeTrainingZones.Zone zone, long nowMs) {
        if (profile == null || !profile.getCharacter().isAlive())
            return new Update(false, true, "Нельзя тренироваться в таком состоянии.");
        if (zone == null || zone.attribute != AttributeTrainingZones.Attribute.STRENGTH) {
            strengthHits = 0;
            return new Update(false, false, "Для развития силы нужны специальные тренировочные места.");
        }
        if (nowMs < 0L) return new Update(false, false, "Некорректное время тренировки.");
        if (!currentZoneId.equals(zone.id)) {
            if (!currentZoneId.isEmpty()) restUntilMs = nowMs + AttributeTrainingZones.REST_INTERVAL_MS;
            currentZoneId = zone.id;
            zoneVisitXp = 0;
            strengthHits = 0;
        }
        if (nowMs < restUntilMs)
            return new Update(false, false, zone.name + ": отдых после предыдущей тренировки");
        RpgCharacter character = profile.getCharacter();
        if (!zone.canTrain(character.getStrength())) {
            strengthHits = 0;
            return new Update(false, false, zone.name + ": требуется сила "
                + zone.requiredAttribute + ".");
        }
        strengthHits++;
        if (strengthHits < STRENGTH_HITS_PER_POINT) {
            return new Update(false, false, zone.name + ": удары " + strengthHits
                + " / " + STRENGTH_HITS_PER_POINT);
        }
        strengthHits = 0;
        boolean changed = character.trainStrength();
        if (changed) awardZoneExperience(character, zone, character.getStrength());
        return new Update(changed, false, changed
            ? zone.name + ": сила +1, физический урон увеличен"
            : "Сила достигла предельного значения.");
    }

    private void awardZoneExperience(RpgCharacter character, AttributeTrainingZones.Zone zone,
                                     int currentAttribute) {
        int remaining = Math.max(0, AttributeTrainingZones.MAX_XP_PER_VISIT - zoneVisitXp);
        int reward = Math.min(remaining, AttributeTrainingZones.reward(zone, currentAttribute));
        if (reward > 0) {
            character.addExperience(reward);
            zoneVisitXp += reward;
        }
    }

    public void reset() {
        if (!currentZoneId.isEmpty() && lastUpdateMs != Long.MIN_VALUE)
            restUntilMs = lastUpdateMs + AttributeTrainingZones.REST_INTERVAL_MS;
        lastUpdateMs = Long.MIN_VALUE;
        enduranceProgressMs = 0L;
        manaProgressMs = 0L;
        wisdomProgressMs = 0L;
        intelligenceProgressMs = 0L;
        currentZoneId = "";
        zoneVisitXp = 0;
        strengthHits = 0;
    }

    private static String zoneLabel(AttributeTrainingZones.Zone zone, boolean meditating,
                                    int currentWisdom, int currentStrength, int currentEndurance) {
        if (meditating) return zone != null
            && zone.attribute == AttributeTrainingZones.Attribute.WISDOM
            && zone.canTrain(currentWisdom)
            ? "Медитация в месте силы: ускоренное развитие мудрости"
            : "Медитация: восстановление маны";
        if (zone == null) return "";
        switch (zone.attribute) {
            case STRENGTH: return zone.canTrain(currentStrength)
                ? zone.name + ": выполняйте удары для развития силы"
                : zone.name + ": требуется сила " + zone.requiredAttribute;
            case ENDURANCE: return zone.canTrain(currentEndurance)
                ? zone.name + ": выносливость тренируется автоматически"
                : zone.name + ": недостаточно выносливости, здоровье будет снижаться";
            case WISDOM: return zone.canTrain(currentWisdom)
                ? zone.name + ": начните медитацию для развития мудрости"
                : zone.name + ": требуется мудрость " + zone.requiredAttribute;
            default: return zone.name;
        }
    }
}
