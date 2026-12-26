package ru.epoch.magicworld.rpg;

import java.util.Objects;

/** Immutable item definition; instances are safe to share between inventories. */
public final class Item {
    public enum Type { RESOURCE, FOOD, WEAPON, ARMOR, POTION, MATERIAL, QUEST, RUNE }
    private final String id, name;
    private final Type type;
    private final double weight;
    private final int maxStack, value, healthRestore, manaRestore, attackBonus, defenseBonus;

    public Item(String id, String name, Type type, double weight, int maxStack, int value,
                int healthRestore, int manaRestore, int attackBonus, int defenseBonus) {
        if (id == null || id.trim().isEmpty() || id.length()>64 || name == null || name.trim().isEmpty() || name.length()>128 || type == null)
            throw new IllegalArgumentException("Item identity and type are required");
        if ((Double.isNaN(weight)||Double.isInfinite(weight)) || weight < 0 || maxStack < 1 || value < 0)
            throw new IllegalArgumentException("Invalid item limits");
        this.id=id; this.name=name; this.type=type; this.weight=weight; this.maxStack=maxStack;
        this.value=value; this.healthRestore=Math.max(0,healthRestore); this.manaRestore=Math.max(0,manaRestore);
        this.attackBonus=attackBonus; this.defenseBonus=defenseBonus;
    }
    public String getId(){return id;} public String getName(){return name;} public Type getType(){return type;}
    public double getWeight(){return weight;} public int getMaxStack(){return maxStack;} public int getValue(){return value;}
    public int getHealthRestore(){return healthRestore;} public int getManaRestore(){return manaRestore;}
    public int getAttackBonus(){return attackBonus;} public int getDefenseBonus(){return defenseBonus;}
    public boolean isStackable(){return maxStack>1;}
    @Override public boolean equals(Object other){return other instanceof Item && id.equals(((Item)other).id);}
    @Override public int hashCode(){return Objects.hash(id);}
}
