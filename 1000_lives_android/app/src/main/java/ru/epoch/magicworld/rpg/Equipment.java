package ru.epoch.magicworld.rpg;

/** One weapon and one armor slot. Equipping is atomic with inventory removal. */
public final class Equipment {
    private Item weapon;
    private Item armor;

    public Item getWeapon(){return weapon;}
    public Item getArmor(){return armor;}
    public int getAttackBonus(){return weapon==null?0:weapon.getAttackBonus();}
    public int getDefenseBonus(){return armor==null?0:armor.getDefenseBonus();}

    public boolean equip(String itemId,Inventory inventory){
        if(inventory==null||itemId==null)return false;
        int quantity=inventory.count(itemId);
        if(quantity<1)return false;
        Item candidate=null;
        for(Inventory.Stack stack:inventory.getStacks())
            if(stack.getItem().getId().equals(itemId)){candidate=stack.getItem();break;}
        if(candidate==null||(candidate.getType()!=Item.Type.WEAPON&&candidate.getType()!=Item.Type.ARMOR))return false;
        if(!inventory.remove(itemId,1))return false;
        Item previous=candidate.getType()==Item.Type.WEAPON?weapon:armor;
        if(previous!=null&&inventory.add(previous,1)!=1){
            inventory.add(candidate,1);
            return false;
        }
        if(candidate.getType()==Item.Type.WEAPON)weapon=candidate;else armor=candidate;
        return true;
    }

    public void restore(Item restoredWeapon,Item restoredArmor){\n        weapon=restoredWeapon!=null&&restoredWeapon.getType()==Item.Type.WEAPON?restoredWeapon:null;\n        armor=restoredArmor!=null&&restoredArmor.getType()==Item.Type.ARMOR?restoredArmor:null;\n    }\n\n    public boolean unequip(Item.Type slot,Inventory inventory){
        if(inventory==null)return false;
        Item current=slot==Item.Type.WEAPON?weapon:slot==Item.Type.ARMOR?armor:null;
        if(current==null||inventory.add(current,1)!=1)return false;
        if(slot==Item.Type.WEAPON)weapon=null;else armor=null;
        return true;
    }
}
