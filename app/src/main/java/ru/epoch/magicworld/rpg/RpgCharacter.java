package ru.epoch.magicworld.rpg;

/** Persistent RPG progression and the seven attributes shown in the resident profile. */
public final class RpgCharacter {
    public static final int MAX_LEVEL = 100;
    private int level, experience, strength, intelligence, magic, wisdom, dexterity, endurance, charisma;
    private int unspentAttributePoints, unspentSkillPoints;
    private int currentHealth, currentMana;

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
    public int getCurrentHealth() { return currentHealth; }
    public int getCurrentMana() { return currentMana; }
    /** Endurance is the sole primary source of maximum health. */
    public int maxHealth() { return 100 + endurance * 15; }
    /** Wisdom is the main source of mana; intelligence and magic provide smaller bonuses. */
    public int maxMana() { return 40 + wisdom * 12 + intelligence * 2 + magic * 2; }
    /** Strength directly drives physical damage; dexterity is a secondary contribution. */
    public int physicalDamage() { return 5 + strength * 3 + dexterity / 4; }
    /** Wisdom and intelligence shape spell output; magic remains a focused bonus. */
    public int spellPower() { return 4 + wisdom * 2 + intelligence + magic * 2; }
    public int armor() { return endurance / 2 + dexterity / 4; }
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

    public boolean spendSkillPoint() {
        if (unspentSkillPoints <= 0) return false;
        unspentSkillPoints--;
        return true;
    }

    public boolean spendAttributePoint(String attribute) {
        if (unspentAttributePoints <= 0 || attribute == null) return false;
        int oldMaxHealth = maxHealth();
        int oldMaxMana = maxMana();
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
        if (isAlive()) currentHealth = Math.min(maxHealth(), currentHealth + (maxHealth() - oldMaxHealth));
        currentMana = Math.min(maxMana(), currentMana + (maxMana() - oldMaxMana));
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

    /** Action-based training does not consume level-up attribute points. */
    public boolean trainStrength() {
        if (!isAlive() || strength >= 9999) return false;
        strength++;
        return true;
    }

    public boolean trainEndurance() {
        if (!isAlive() || endurance >= 9999) return false;
        int oldMaximum = maxHealth();
        endurance++;
        currentHealth = Math.min(maxHealth(), currentHealth + (maxHealth() - oldMaximum));
        return true;
    }

    public boolean trainWisdom() {
        if (!isAlive() || wisdom >= 9999) return false;
        int oldMaximum = maxMana();
        wisdom++;
        currentMana = Math.min(maxMana(), currentMana + (maxMana() - oldMaximum));
        return true;
    }

    public boolean trainIntelligence() {
        if (!isAlive() || intelligence >= 9999) return false;
        int oldMaximum = maxMana();
        intelligence++;
        currentMana = Math.min(maxMana(), currentMana + (maxMana() - oldMaximum));
        return true;
    }

    public boolean isAlive() { return currentHealth > 0; }

    /** Death recovery restores vital resources without resetting earned progression. */
    public void respawn() {
        currentHealth = maxHealth();
        currentMana = maxMana();
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
}
