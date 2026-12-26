package ru.epoch.magicworld;

/** Pure-Java resident state. Values are independent from rendering and Android lifecycle. */
public final class ResidentProfile {
    public enum Profession { NONE, GATHERER, FARMER, HUNTER, WOODCUTTER, STONECUTTER, MINER, CRAFTSMAN, BUILDER, GUARD, SCHOLAR }
    public enum Sex { FEMALE, MALE }
    /** Current simulation action; descriptive state only, with no animation dependency. */
    public enum Activity { IDLE, WALKING, FLEEING, EATING, DRINKING, COLLECTING_WATER, RESTING, SOCIALIZING,
        CHOPPING_TREE, GATHERING_BERRIES, MINING_STONE, MINING_ORE }

    private final long id;
    private final String name;
    private static final String[] MEN = {"Яр", "Радан", "Борис", "Глеб", "Лев", "Мирон", "Свят", "Влас", "Олег", "Дан", "Ивар", "Ратмир"};
    private static final String[] WOMEN = {"Злата", "Мира", "Лада", "Вера", "Яна", "Ася", "Рада", "Ника", "Ива", "Эля", "Лея", "Дарья"};
    public String name() { return name; }
    private final Sex sex;
    private final long motherId, fatherId;
    private final float sociability, diligence, curiosity, courage;
    private Profession profession;
    final long personalitySeed;
    private double ageDays;
    private float health = 100f, hunger, thirst, fatigue, socialNeed = 35f;
    private float x, z, previousX, previousZ, food, water, wood, stone, ore;
    private float headingRadians, previousHeadingRadians;
    private Activity activity = Activity.IDLE;
    private long partnerId = -1L;
    private boolean alive = true;
    private boolean deathRecorded;
    private final ru.epoch.magicworld.rpg.ResidentRpgProfile rpgProfile;

    public ResidentProfile(long id, Sex sex, float ageDays, Profession profession,
                           float x, float z, long personalitySeed) {
        this(id, sex, ageDays, profession, x, z, personalitySeed, -1L, -1L);
    }

    public ResidentProfile(long id, Sex sex, float ageDays, Profession profession,
                           float x, float z, long personalitySeed, long motherId, long fatherId) {
        if (id < 0L) throw new IllegalArgumentException("id must be non-negative");
        this.id = id;
        this.personalitySeed = personalitySeed;
        this.sex = sex == null ? Sex.FEMALE : sex;
        String[] names = this.sex == Sex.MALE ? MEN : WOMEN;
        this.name = names[(int)(id % names.length)] + " · " + id;
        this.motherId = motherId < 0L ? -1L : motherId;
        this.fatherId = fatherId < 0L ? -1L : fatherId;
        this.ageDays = Math.max(0f, finite(ageDays));
        this.profession = profession == null ? Profession.NONE : profession;
        this.x = finite(x);
        this.z = finite(z);
        this.previousX = this.x;
        this.previousZ = this.z;
        long seed = mix64(personalitySeed ^ id);
        sociability = unit(seed);
        diligence = unit(mix64(seed + 0x9e3779b97f4a7c15L));
        curiosity = unit(mix64(seed + 0x3c6ef372fe94f82aL));
        courage = unit(mix64(seed + 0xdaa66d2c7ddef743L));
        rpgProfile = new ru.epoch.magicworld.rpg.ResidentRpgProfile(
            "resident:" + id, sociability, diligence, curiosity, courage, profession);
    }

    public long id() { return id; }
    public long motherId() { return motherId; }
    public long fatherId() { return fatherId; }
    public boolean hasParents() { return motherId >= 0L && fatherId >= 0L; }
    public Sex sex() { return sex; }
    public Profession profession() { return profession; }
    public float ageDays() { return (float)ageDays; }
    public float ageYears() { return (float)ageDays / 365.25f; }
    public float health() { return health; }
    public float hunger() { return hunger; }
    public float thirst() { return thirst; }
    public float fatigue() { return fatigue; }
    public float socialNeed() { return socialNeed; }
    public float x() { return x; }
    public float z() { return z; }
    /** World-space model yaw in radians; zero faces forward along world +Z. */
    public float headingRadians() { return headingRadians; }
    /** Interpolated render position between the previous and current 30 Hz simulation steps. */
    public float renderX(float alpha) { float t = Math.max(0f, Math.min(1f, finite(alpha))); return previousX + (x - previousX) * t; }
    public float renderZ(float alpha) { float t = Math.max(0f, Math.min(1f, finite(alpha))); return previousZ + (z - previousZ) * t; }
    /** Smooth shortest-arc facing interpolation; renderers should rotate the model by this angle. */
    public float renderHeadingRadians(float alpha) {
        float t = Math.max(0f, Math.min(1f, finite(alpha)));
        float delta = (float)Math.atan2(Math.sin(headingRadians - previousHeadingRadians),
            Math.cos(headingRadians - previousHeadingRadians));
        return previousHeadingRadians + delta * t;
    }
    public float food() { return food; }
    public float water() { return water; }
    public float wood() { return wood; }
    public float stone() { return stone; }
    public float ore() { return ore; }
    public Activity activity() { return activity; }
    public float sociability() { return sociability; }
    public float diligence() { return diligence; }
    public float curiosity() { return curiosity; }
    public float courage() { return courage; }
    public long partnerId() { return partnerId; }
    public boolean isAlive() { return alive; }
    public ru.epoch.magicworld.rpg.ResidentRpgProfile rpgProfile() { return rpgProfile; }
    boolean markDeathRecorded() {
        if (deathRecorded) return false;
        deathRecorded = true;
        return true;
    }
    public boolean isAdult() { return ageDays >= 18f * 365.25f; }
    public boolean isChild() { return ageDays < 14f * 365.25f; }

    public void setProfession(Profession value) {
        profession = value == null ? Profession.NONE : value;
    }

    public void setActivity(Activity value) {
        activity = value == null ? Activity.IDLE : value;
    }

    public void setNeeds(float hunger, float thirst, float fatigue, float socialNeed) {
        this.hunger = clamp(hunger);
        this.thirst = clamp(thirst);
        this.fatigue = clamp(fatigue);
        this.socialNeed = clamp(socialNeed);
    }

    public void setHealth(float value) { health = clamp(value); }
    public void setPartnerId(long value) { partnerId = value < 0L ? -1L : value; }
    public void setPosition(float nextX, float nextZ) {
        float safeX = finite(nextX);
        float safeZ = finite(nextZ);
        float dx = safeX - x;
        float dz = safeZ - z;
        previousX = x;
        previousZ = z;
        previousHeadingRadians = headingRadians;
        if (dx * dx + dz * dz > 0.000001f) headingRadians = (float)Math.atan2(dx, dz);
        x = safeX;
        z = safeZ;
    }

    /** Backward-compatible inventory overload used by existing simulation callers. */
    public void addInventory(float food, float water, float wood, float ore) {
        addInventory(food, water, wood, 0f, ore);
    }

    public void addInventory(float food, float water, float wood, float stone, float ore) {
        this.food = Math.max(0f, this.food + finite(food));
        this.water = Math.max(0f, this.water + finite(water));
        this.wood = Math.max(0f, this.wood + finite(wood));
        this.stone = Math.max(0f, this.stone + finite(stone));
        this.ore = Math.max(0f, this.ore + finite(ore));
        rpgProfile.syncStock(this.food, this.water, this.wood, this.stone, this.ore);
    }

    void consumeFood(float amount) {
        food = Math.max(0f, food - Math.max(0f, amount));
        rpgProfile.syncStock(food, water, wood, stone, ore);
    }
    void consumeWater(float amount) {
        water = Math.max(0f, water - Math.max(0f, amount));
        rpgProfile.syncStock(food, water, wood, stone, ore);
    }
    void changeNeeds(float hungerDelta, float thirstDelta, float fatigueDelta, float socialDelta) {
        hunger = clamp(hunger + hungerDelta);
        thirst = clamp(thirst + thirstDelta);
        fatigue = clamp(fatigue + fatigueDelta);
        socialNeed = clamp(socialNeed + socialDelta);
    }
    void changeHealth(float delta) { health = clamp(health + delta); if (health <= 0f) alive = false; }
    void age(float seconds) { ageDays += Math.max(0f, seconds) * 365.25 / 180.0; }
    void die() { alive = false; health = 0f; }

    private static float finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }
    private static float clamp(float value) { return Math.max(0f, Math.min(100f, finite(value))); }
    private static float unit(long value) { return (float)((value >>> 40) & 0xffffffL) / 16777215f; }
    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
