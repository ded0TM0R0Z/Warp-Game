package ru.epoch.magicworld.rpg;

/** Validates and applies consumables without allowing negative or over-capacity values. */
public final class ItemUseService {
    public static final class UseResult {
        public final boolean used; public final int healthRestored,manaRestored; public final String reason;
        private UseResult(boolean used,int health,int mana,String reason){this.used=used;healthRestored=health;manaRestored=mana;this.reason=reason;}
    }
    public UseResult use(String itemId,Inventory inventory,RpgCharacter character){
        if(inventory==null||character==null)return new UseResult(false,0,0,"Некорректные данные");
        if(!character.isAlive())return new UseResult(false,0,0,"Персонаж не может использовать предмет");
        if(inventory.count(itemId)<1)return new UseResult(false,0,0,"Предмет отсутствует");
        Item item=ItemCatalog.get(itemId);
        if(item==null)return new UseResult(false,0,0,"Неизвестный предмет");
        if(item.getType()!=Item.Type.FOOD&&item.getType()!=Item.Type.POTION)
            return new UseResult(false,0,0,"Этот предмет нельзя использовать");
        int health=Math.min(item.getHealthRestore(),character.maxHealth()-character.getCurrentHealth());
        int mana=Math.min(item.getManaRestore(),character.maxMana()-character.getCurrentMana());
        if(health<=0&&mana<=0)return new UseResult(false,0,0,"Эффект не требуется");
        if(!inventory.remove(itemId,1))return new UseResult(false,0,0,"Не удалось списать предмет");
        character.heal(health);character.restoreMana(mana);
        return new UseResult(true,health,mana,"Использовано");
    }
}
