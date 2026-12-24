package ru.epoch.magicworld;

/** Harvestable world resource. Reservation prevents several residents targeting one node. */
public final class WorldResourceNode {
    public enum Type { FOOD, WATER, WOOD, STONE, ORE }

    private final long id;
    private final Type type;
    private final float x, z;
    private float amount;
    private final float maximumAmount;
    private final float regenerationPerSecond;
    private long reservedBy = -1L;

    public WorldResourceNode(long id, Type type, float x, float z, float amount) {
        this(id, type, x, z, amount, 0f);
    }

    /** Regenerating nodes model renewable forage, springs and other natural resources. */
    public WorldResourceNode(long id, Type type, float x, float z, float amount,
                             float regenerationPerSecond) {
        this(id, type, x, z, amount, amount, regenerationPerSecond);
    }

    /** Allows an exhausted natural node to recover toward a configured carrying capacity. */
    public WorldResourceNode(long id, Type type, float x, float z, float amount,
                             float maximumAmount, float regenerationPerSecond) {
        if (id < 0L) throw new IllegalArgumentException("id must be non-negative");
        if (type == null) throw new IllegalArgumentException("type is required");
        this.id = id;
        this.type = type;
        this.x = finite(x);
        this.z = finite(z);
        this.maximumAmount = Math.max(0f, finite(maximumAmount));
        this.amount = Math.min(this.maximumAmount, Math.max(0f, finite(amount)));
        this.regenerationPerSecond = Math.max(0f, finite(regenerationPerSecond));
    }

    public long id() { return id; }
    public Type type() { return type; }
    public float x() { return x; }
    public float z() { return z; }
    public float amount() { return amount; }
    public long reservedBy() { return reservedBy; }
    public float maximumAmount() { return maximumAmount; }
    public float regenerationPerSecond() { return regenerationPerSecond; }
    public boolean isRenewable() { return regenerationPerSecond > 0f; }
    public boolean isDepleted() { return amount <= 0.001f; }

    /** Returns the amount restored during this simulation step. */
    public float regenerate(float deltaSeconds) {
        if (regenerationPerSecond <= 0f || maximumAmount <= amount) return 0f;
        float delta = Math.max(0f, finite(deltaSeconds));
        float restored = Math.min(maximumAmount - amount, regenerationPerSecond * delta);
        amount += restored;
        return restored;
    }

    public boolean reserve(long residentId) {
        if (isDepleted() || (reservedBy != -1L && reservedBy != residentId)) return false;
        reservedBy = residentId;
        return true;
    }

    public void release(long residentId) {
        if (reservedBy == residentId) reservedBy = -1L;
    }

    public float harvest(long residentId, float requested) {
        if (reservedBy != residentId || requested <= 0f || Float.isNaN(requested)
            || Float.isInfinite(requested) || isDepleted()) return 0f;
        float taken = Math.min(amount, requested);
        amount -= taken;
        if (amount <= 0.001f) {
            amount = 0f;
            reservedBy = -1L;
        }
        return taken;
    }

    /** Restores harvested stock when an inventory transaction cannot be completed. */
    public float restoreHarvested(float restoredAmount) {
        if (restoredAmount <= 0f || Float.isNaN(restoredAmount)
            || Float.isInfinite(restoredAmount)) return 0f;
        float restored = Math.min(maximumAmount - amount, restoredAmount);
        amount += Math.max(0f, restored);
        return Math.max(0f, restored);
    }

    private static float finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }
}
