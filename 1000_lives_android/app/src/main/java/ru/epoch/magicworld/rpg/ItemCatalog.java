package ru.epoch.magicworld.rpg;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Canonical built-in item definitions. IDs are stable and suitable for save files. */
public final class ItemCatalog {
    private static final Map<String,Item> ITEMS;
    static {
        Map<String,Item> items=new LinkedHashMap<>();
        add(items,new Item("berries","Лесные ягоды",Item.Type.FOOD,0.2,20,2,8,0,0,0));
        add(items,new Item("raw_meat","Сырое мясо",Item.Type.FOOD,0.6,10,5,12,0,0,0));
        add(items,new Item("wood","Древесина",Item.Type.RESOURCE,1.0,50,1,0,0,0,0));
        add(items,new Item("stone","Камень",Item.Type.RESOURCE,1.5,50,1,0,0,0,0));
        add(items,new Item("copper_ore","Медная руда",Item.Type.MATERIAL,1.2,30,4,0,0,0,0));
        add(items,new Item("iron_ore","Железная руда",Item.Type.MATERIAL,1.4,30,7,0,0,0,0));
        add(items,new Item("crystal_shard","Осколок кристалла",Item.Type.RUNE,0.1,20,12,0,0,0,0));
        add(items,new Item("healing_potion","Зелье лечения",Item.Type.POTION,0.4,5,18,45,0,0,0));
        add(items,new Item("mana_potion","Зелье маны",Item.Type.POTION,0.4,5,18,0,35,0,0));
        add(items,new Item("iron_sword","Железный меч",Item.Type.WEAPON,3.5,1,80,0,0,8,0));
        add(items,new Item("hunter_bow","Лук охотника",Item.Type.WEAPON,2.0,1,65,0,0,6,0));
        add(items,new Item("leather_armor","Кожаная броня",Item.Type.ARMOR,5.0,1,70,0,0,0,4));
        add(items,new Item("iron_armor","Железная броня",Item.Type.ARMOR,9.0,1,150,0,0,0,9));
        add(items,new Item("ancient_rune","Древняя руна",Item.Type.RUNE,0.2,1,250,0,0,0,0));
        ITEMS=Collections.unmodifiableMap(items);
    }
    private ItemCatalog(){}
    private static void add(Map<String,Item> target,Item item){target.put(item.getId(),item);}
    public static Item get(String id){return ITEMS.get(id);}
    public static Map<String,Item> all(){return ITEMS;}
}
