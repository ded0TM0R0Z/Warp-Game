package ru.epoch.magicworld.rpg;

/** Persistent RPG progression and the seven attributes shown in the resident profile. */
public final class RpgCharacter {
    public static final int MAX_LEVEL = 100;
    private int level, experience, strength, intelligence, magic, wisdom, dexterity, endurance, charisma;
    private int unspentAttributePoints, unspentSkillPoints;
    private int currentHealth, currentMana;
    private int strengthTrainingExperience, enduranceTrainingExperience, wisdomTrainingExperience;

    public RpgCharacter() {
        level = 1; currentHealth = maxHealth(); currentMana = maxMana();
    }

    public int getLevel() { return level; }
    public int getExperience() { return experience; }
    public int getExperienceToNextLevel() { return level >= MAX_LEVEL ? 0 : experienceRequired(level); }
    public int getUnspentAttributePoints() { return unspentAttributePoints; }
    public int getUnspentSkillPoints() { return unspentSkillPoints; }
    public int getStrength() { return strength; }
    public int getIntelligence() { return intelligence; }
    public int getMagic() { return magic; }
    public int getWisdom() { return wisdom; }
    public int getDexterity() { return dexterity; }
    public int getEndurance() { return endurance; }
    public int getCharisma() { return charisma; }

    /** Meditation directly develops both mental attributes once per completed second. */
    public int gainMeditationAttributes() {
        int gained = 0;
        if (wisdom < 9999) { wisdom++; gained |= 1; }
        if (intelligence < 9999) { intelligence++; gained |= 2; }
        currentMana = Math.min(currentMana, maxMana());
        return gained;
    }
    public int getTrainingExperience(String attribute) {
        switch (attribute) {
            case "strength": return strengthTrainingExperience;
            case "endurance": return enduranceTrainingExperience;
            case "wisdom": return wisdomTrainingExperience;
            default: throw new IllegalArgumentException("Unsupported training attribute");
        }
    }
    public int getTrainingExperienceRequired(String attribute) {
        int value;
        switch (attribute) {
            case "strength": value = strength; break;
            case "endurance": value = endurance; break;
            case "wisdom": value = wisdom; break;
            default: throw new IllegalArgumentException("Unsupported training attribute");
        }
        return trainingExperienceRequired(value);
    }
    public int getCurrentHealth() { return currentHealth; }
    public int getCurrentMana() { return currentMana; }
    public int maxHealth() { return 100 + endurance * 12 + strength * 2; }
    public int maxMana() { return 40 + magic * 10 + wisdom * 4 + intelligence * 2; }
    public int physicalDamage() { return 5 + strength * 2 + dexterity / 3; }
    public int spellPower() { return 4 + magic * 2 + intelligence + wisdom / 2; }
    public int armor() { return endurance / 2 + strength / 4; }
    public int criticalChancePercent() { return Math.min(50, 5 + dexterity / 2); }
    public int evasionPercent() { return Math.min(35, dexterity / 3); }

    public int addExperience(int amount) {
        if (amount <= 0 || level >= MAX_LEVEL) return 0;
        boolean wasAlive = isAlive();
        experience = Math.min(Integer.MAX_VALUE - amount, experience) + amount;
        int gained = 0;
        while (level < MAX_LEVEL && experience >= experienceRequired(level)) {
            experience -= experienceRequired(level);
            level++;
            unspentAttributePoints += 3;
            unspentSkillPoints += 1;
            if (wasAlive) currentHealth = maxHealth();
            currentMana = maxMana();
            gained++;
        }
        if (level == MAX_LEVEL) experience = 0;
        return gained;
    }

    public static int experienceRequired(int currentLevel) {
        int safeLevel = Math.max(1, Math.min(MAX_LEVEL, currentLevel));
        return 50 + safeLevel * 35 + safeLevel * safeLevel * 8;
    }

    /** Training XP is separate from character level XP and free-point allocation. */
    public int addTrainingExperience(String attribute, int amount) {
        if (amount <= 0) return 0;
        if ("strength".equals(attribute) && strength >= 9999
                || "endurance".equals(attribute) && endurance >= 9999
                || "wisdom".equals(attribute) && wisdom >= 9999) return 0;
        int gained = 0;
        switch (attribute) {
            case "strength": {
                long total = (long) strengthTrainingExperience + amount;
                while (strength < 9999 && total >= trainingExperienceRequired(strength)) {
                    total -= trainingExperienceRequired(strength++); gained++;
                }
                strengthTrainingExperience = (int) Math.min(total, Integer.MAX_VALUE); break;
            }
            case "endurance": {
                long total = (long) enduranceTrainingExperience + amount;
                while (endurance < 9999 && total >= trainingExperienceRequired(endurance)) {
                    total -= trainingExperienceRequired(endurance++); gained++;
                }
                enduranceTrainingExperience = (int) Math.min(total, Integer.MAX_VALUE); break;
            }
            case "wisdom": {
                long total = (long) wisdomTrainingExperience + amount;
                while (wisdom < 9999 && total >= trainingExperienceRequired(wisdom)) {
                    total -= trainingExperienceRequired(wisdom++); gained++;
                }
                wisdomTrainingExperience = (int) Math.min(total, Integer.MAX_VALUE); break;
            }
            default: throw new IllegalArgumentException("Unsupported training attribute");
        }
        return gained;
    }

    public void restoreTrainingExperience(int strengthXp, int enduranceXp, int wisdomXp) {
        strengthTrainingExperience = clamp(strengthXp, 0, Math.max(0, trainingExperienceRequired(strength) - 1));
        enduranceTrainingExperience = clamp(enduranceXp, 0, Math.max(0, trainingExperienceRequired(endurance) - 1));
        wisdomTrainingExperience = clamp(wisdomXp, 0, Math.max(0, trainingExperienceRequired(wisdom) - 1));
    }

    public static int trainingExperienceRequired(int currentAttribute) {
        return (int) Math.min(5_000_000L, 1000L + Math.max(0, currentAttribute) * 500L);
    }

    public boolean spendSkillPoint() {
        if (unspentSkillPoints <= 0) return false;
        unspentSkillPoints--;
        return true;
    }

    public boolean spendAttributePoint(String attribute) {
        if (unspentAttributePoints <= 0 || attribute == null) return false;
        switch (attribute) {
            case "strength": strength++; break;
            case "intelligence": intelligence++; break;
            case "magic": magic++; break;
            case "wisdom": wisdom++; break;
            case "dexterity": dexterity++; break;
            case "endurance": endurance++; break;
            case "charisma": charisma++; break;
            default: return false;
        }
        unspentAttributePoints--;
        if ("endurance".equals(attribute) && isAlive()) currentHealth = Math.min(maxHealth(), currentHealth + 12);
        if ("magic".equals(attribute) || "wisdom".equals(attribute) || "intelligence".equals(attribute))
            currentMana = Math.min(maxMana(), currentMana + ("magic".equals(attribute) ? 10 : "wisdom".equals(attribute) ? 4 : 2));
        return true;
    }

    public void restoreProgress(int savedLevel, int savedExperience, int savedPoints, int savedStrength,
                               int savedIntelligence, int savedMagic, int savedWisdom, int savedDexterity, int savedSkillPoints,
                               int savedEndurance, int savedCharisma, int savedHealth, int savedMana) {
        level = clamp(savedLevel, 1, MAX_LEVEL);
        experience = level == MAX_LEVEL ? 0 : clamp(savedExperience, 0, experienceRequired(level) - 1);
        unspentAttributePoints = clamp(savedPoints, 0, 100000);
        unspentSkillPoints = clamp(savedSkillPoints, 0, 100000);
        strength = clamp(savedStrength, 0, 9999); intelligence = clamp(savedIntelligence, 0, 9999);
        magic = clamp(savedMagic, 0, 9999); wisdom = clamp(savedWisdom, 0, 9999);
        dexterity = clamp(savedDexterity, 0, 9999); endurance = clamp(savedEndurance, 0, 9999);
        charisma = clamp(savedCharisma, 0, 9999);
        restore(savedHealth, savedMana);
    }

    public void restore(int health, int mana) {
        currentHealth = clamp(health, 0, maxHealth());
        currentMana = clamp(mana, 0, maxMana());
    }
    public void damage(int amount) { currentHealth = Math.max(0, currentHealth - Math.max(0, amount)); }
    public void heal(int amount) { if (isAlive()) currentHealth = (int)Math.min(maxHealth(), (long)currentHealth + Math.max(0, amount)); }
    public boolean spendMana(int amount) {
        if (amount < 0 || currentMana < amount) return false;
        currentMana -= amount; return true;
    }
    public void restoreMana(int amount) { currentMana = (int)Math.min(maxMana(), (long)currentMana + Math.max(0, amount)); }
    public boolean isAlive() { return currentHealth > 0; }

    /** Restores a defeated player to a ready state without changing saved progression. */
    public void respawn() {
        currentHealth = maxHealth();
        currentMana = maxMana();
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
}
