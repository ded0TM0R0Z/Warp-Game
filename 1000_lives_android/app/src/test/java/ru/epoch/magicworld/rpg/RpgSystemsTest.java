package ru.epoch.magicworld.rpg;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

public class RpgSystemsTest {
    private Item item(String id,double weight,int stack){return new Item(id,id,Item.Type.RESOURCE,weight,stack,1,0,0,0,0);}

    @Test public void experienceLevelsAndAwardsAttributePoints(){
        RpgCharacter c=new RpgCharacter();
        assertEquals(1,c.getLevel());
        assertEquals(1,c.addExperience(RpgCharacter.experienceRequired(1)));
        assertEquals(2,c.getLevel());
        assertEquals(3,c.getUnspentAttributePoints());
        assertTrue(c.spendAttributePoint("strength"));
        assertEquals(1,c.getStrength());
        assertEquals(2,c.getUnspentAttributePoints());
        assertFalse(c.spendAttributePoint("unknown"));
    }
    @Test public void inventoryEnforcesSlotsStacksAndWeight(){
        Inventory inv=new Inventory(2,5);
        Item wood=item("wood",1,10);
        assertEquals(5,inv.add(wood,8));
        assertEquals(5,inv.count("wood"));
        assertEquals(0,inv.add(item("stone",1,10),2));
        assertTrue(inv.remove("wood",3));
        assertEquals(2,inv.count("wood"));
        assertFalse(inv.remove("wood",3));
    }
    @Test public void combatAppliesArmorAndCanDefeat(){
        RpgCharacter a=new RpgCharacter(),b=new RpgCharacter();
        for(int i=0;i<20;i++)a.addExperience(RpgCharacter.experienceRequired(a.getLevel()));
        CombatSystem system=new CombatSystem(new Random(4));
        CombatSystem.Result result=system.attack(new CombatSystem.Fighter("a",a,30,0),
            new CombatSystem.Fighter("b",b,0,0));
        assertTrue(result.damage>0);
        assertTrue(b.getCurrentHealth()<b.maxHealth());
    }
    @Test public void magicRequiresLearningManaAndCooldown(){
        RpgCharacter c=new RpgCharacter();
        MagicSystem magic=new MagicSystem();
        assertFalse(magic.cast(MagicSystem.Skill.WIND_SPIRIT,c,1,1000).success);
        assertTrue(magic.learn(MagicSystem.Skill.WIND_SPIRIT));
        MagicSystem.CastResult first=magic.cast(MagicSystem.Skill.WIND_SPIRIT,c,1,1000);
        assertTrue(first.success);
        assertFalse(magic.cast(MagicSystem.Skill.WIND_SPIRIT,c,1,2000).success);
        assertTrue(magic.cast(MagicSystem.Skill.WIND_SPIRIT,c,1,5000).success);
    }
    @Test public void equipmentAndConsumablesUpdateInventoryAndStats(){
        Inventory inventory=new Inventory(8,30);
        assertEquals(1,inventory.add(ItemCatalog.get("iron_sword"),1));
        Equipment equipment=new Equipment();
        assertTrue(equipment.equip("iron_sword",inventory));
        assertEquals(8,equipment.getAttackBonus());
        RpgCharacter character=new RpgCharacter();
        character.damage(30);
        assertEquals(1,inventory.add(ItemCatalog.get("healing_potion"),1));
        ItemUseService.UseResult result=new ItemUseService().use("healing_potion",inventory,character);
        assertTrue(result.used);
        assertEquals(100,character.getCurrentHealth());\n        assertEquals(30,result.healthRestored);
        assertEquals(0,inventory.count("healing_potion"));
    }

    @Test public void inventoryPickupIsPartialWhenCapacityRunsOut(){
        Inventory inv=new Inventory(1,2);
        assertEquals(2,inv.add(item("ore",1,99),7));
    }
}
