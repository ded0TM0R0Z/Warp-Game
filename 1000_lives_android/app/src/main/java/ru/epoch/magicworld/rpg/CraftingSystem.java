package ru.epoch.magicworld.rpg;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Atomic recipe execution: ingredients are consumed only if the complete output fits. */
public final class CraftingSystem {
    public static final class Recipe {
        public final String id,name,outputItemId;
        public final int requiredLevel,outputQuantity;
        public final Map<String,Integer> ingredients;
        private Recipe(String id,String name,int requiredLevel,Map<String,Integer> ingredients,
                       String outputItemId,int outputQuantity){
            this.id=id;this.name=name;this.requiredLevel=requiredLevel;
            this.ingredients=Collections.unmodifiableMap(new LinkedHashMap<>(ingredients));
            this.outputItemId=outputItemId;this.outputQuantity=outputQuantity;
        }
    }

    public static final class CraftResult {
        public final boolean success;
        public final String reason;
        public final Item output;
        public final int quantity;
        private CraftResult(boolean success,String reason,Item output,int quantity){
            this.success=success;this.reason=reason;this.output=output;this.quantity=quantity;
        }
    }

    private static final Map<String,Recipe> RECIPES;
    static {
        Map<String,Recipe> recipes=new LinkedHashMap<>();
        // Fixed barter offers use the same all-or-nothing transaction as crafting.
        add(recipes,"trade_crystal","Осколок кристалла",1,
            ingredients("copper_ore",2,"wood",4),"crystal_shard",1);
        add(recipes,"trade_iron","Железная руда",1,
            ingredients("copper_ore",1,"stone",3),"iron_ore",1);
        add(recipes,"healing_potion","Зелье лечения",1,
            ingredients("berries",3,"crystal_shard",1),"healing_potion",1);
        add(recipes,"mana_potion","Зелье маны",1,
            ingredients("berries",1,"crystal_shard",2),"mana_potion",1);
        add(recipes,"iron_sword","Железный меч",2,
            ingredients("iron_ore",5,"wood",2),"iron_sword",1);
        add(recipes,"iron_armor","Железная броня",3,
            ingredients("iron_ore",10,"crystal_shard",2),"iron_armor",1);
        RECIPES=Collections.unmodifiableMap(recipes);
    }

    private CraftingSystem(){}
    public static Recipe getRecipe(String recipeId){return RECIPES.get(recipeId);}
    public static Map<String,Recipe> getRecipes(){return RECIPES;}

    public static CraftResult craft(String recipeId,Inventory inventory,RpgCharacter character){
        Recipe recipe=RECIPES.get(recipeId);
        if(recipe==null)return new CraftResult(false,"Рецепт не найден",null,0);
        if(inventory==null||character==null)return new CraftResult(false,"Некорректные данные",null,0);
        if(character.getLevel()<recipe.requiredLevel)
            return new CraftResult(false,"Недостаточный уровень",null,0);
        for(Map.Entry<String,Integer> ingredient:recipe.ingredients.entrySet()){
            if(!inventory.contains(ingredient.getKey(),ingredient.getValue()))
                return new CraftResult(false,"Недостаточно материалов",null,0);
        }

        Inventory staged=new Inventory(inventory.getSlotLimit(),inventory.getWeightLimit());
        if(!staged.replaceContents(inventory))
            return new CraftResult(false,"Инвентарь содержит недопустимые данные",null,0);
        for(Map.Entry<String,Integer> ingredient:recipe.ingredients.entrySet()){
            if(!staged.remove(ingredient.getKey(),ingredient.getValue()))
                return new CraftResult(false,"Не удалось списать материалы",null,0);
        }
        Item output=ItemCatalog.get(recipe.outputItemId);
        if(output==null||staged.add(output,recipe.outputQuantity)!=recipe.outputQuantity)
            return new CraftResult(false,"Недостаточно места для результата",null,0);
        if(!inventory.replaceContents(staged))
            return new CraftResult(false,"Не удалось обновить инвентарь",null,0);
        return new CraftResult(true,"Предмет изготовлен",output,recipe.outputQuantity);
    }

    private static void add(Map<String,Recipe> recipes,String id,String name,int level,
                            Map<String,Integer> ingredients,String output,int quantity){
        if(ItemCatalog.get(output)==null||level<1||quantity<1)
            throw new IllegalStateException("Invalid built-in recipe");
        for(Map.Entry<String,Integer> ingredient:ingredients.entrySet()){
            if(ItemCatalog.get(ingredient.getKey())==null||ingredient.getValue()<1)
                throw new IllegalStateException("Invalid recipe ingredient");
        }
        recipes.put(id,new Recipe(id,name,level,ingredients,output,quantity));
    }

    private static Map<String,Integer> ingredients(String firstId,int firstQuantity,
                                                   String secondId,int secondQuantity){
        Map<String,Integer> result=new LinkedHashMap<>();
        result.put(firstId,firstQuantity);
        result.put(secondId,secondQuantity);
        return result;
    }
}
