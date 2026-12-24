package ru.epoch.magicworld.rpg;

import org.junit.Test;
import java.util.Arrays;
import java.util.Random;
import static org.junit.Assert.*;

public class RpgSystemsTest {
    private Item item(String id,double weight,int stack){
        return new Item(id,id,Item.Type.RESOURCE,weight,stack,1,0,0,0,0);
    }

    private void reachLevel(RpgCharacter character,int targetLevel){
        while(character.getLevel()<targetLevel)
            character.addExperience(RpgCharacter.experienceRequired(character.getLevel()));
    }

    @Test public void experienceAwardsAttributeAndSkillPoints(){
        RpgCharacter character=new RpgCharacter();
        assertEquals(1,character.getLevel());
        assertEquals(1,character.addExperience(RpgCharacter.experienceRequired(1)));
        assertEquals(2,character.getLevel());
        assertEquals(3,character.getUnspentAttributePoints());
        assertEquals(1,character.getUnspentSkillPoints());
        assertTrue(character.spendAttributePoint("strength"));
        assertEquals(1,character.getStrength());
        assertEquals(2,character.getUnspentAttributePoints());
        assertFalse(character.spendAttributePoint("unknown"));
    }

    @Test public void healthAndManaRestorationCannotOverflow(){
        RpgCharacter character=new RpgCharacter();
        character.damage(50);
        character.spendMana(20);
        character.heal(Integer.MAX_VALUE);
        character.restoreMana(Integer.MAX_VALUE);
        assertEquals(character.maxHealth(),character.getCurrentHealth());
        assertEquals(character.maxMana(),character.getCurrentMana());
    }

    @Test public void inventoryEnforcesSlotsStacksAndWeight(){
        Inventory inventory=new Inventory(2,5);
        Item wood=item("wood",1,10);
        assertEquals(5,inventory.add(wood,8));
        assertEquals(5,inventory.count("wood"));
        assertEquals(0,inventory.add(item("stone",1,10),2));
        assertTrue(inventory.remove("wood",3));
        assertEquals(2,inventory.count("wood"));
        assertFalse(inventory.remove("wood",3));
    }

    @Test public void inventoryPickupIsPartialWhenCapacityRunsOut(){
        Inventory inventory=new Inventory(1,2);
        assertEquals(2,inventory.add(item("ore",1,99),7));
    }

    @Test public void inventoryCreatesAdditionalStacksForLargePickups(){
        Inventory inventory=new Inventory(3,30);
        Item arrows=item("arrows",0.1,5);
        assertEquals(12,inventory.add(arrows,12));
        assertEquals(12,inventory.count("arrows"));
        assertEquals(3,inventory.getUsedSlots());
        assertTrue(inventory.remove("arrows",10));
        assertEquals(2,inventory.count("arrows"));
        assertEquals(1,inventory.getUsedSlots());
    }

    @Test public void inventoryReplacementIsAtomic(){
        Inventory current=new Inventory(4,20);
        assertEquals(2,current.add(ItemCatalog.get("stone"),2));
        Inventory oversized=new Inventory(8,50);
        assertEquals(30,oversized.add(ItemCatalog.get("wood"),30));
        assertFalse(current.replaceContents(oversized));
        assertEquals(2,current.count("stone"));
        assertEquals(0,current.count("wood"));
        Inventory valid=new Inventory(4,20);
        assertEquals(3,valid.add(ItemCatalog.get("berries"),3));
        assertTrue(current.replaceContents(valid));
        assertEquals(3,current.count("berries"));
        assertEquals(0,current.count("stone"));
    }

    @Test public void combatAppliesArmorAndCanDefeat(){
        RpgCharacter attacker=new RpgCharacter();
        RpgCharacter defender=new RpgCharacter();
        reachLevel(attacker,20);
        CombatSystem system=new CombatSystem(new Random(4));
        CombatSystem.Result result=system.attack(
            new CombatSystem.Fighter("attacker",attacker,30,0),
            new CombatSystem.Fighter("defender",defender,0,0));
        assertTrue(result.damage>0);
        assertTrue(defender.getCurrentHealth()<defender.maxHealth());
    }

    @Test public void magicRequiresSkillPointsAndCooldown(){
        RpgCharacter character=new RpgCharacter();
        MagicSystem magic=new MagicSystem();
        assertFalse(magic.learn(MagicSystem.Skill.WIND_SPIRIT,character));
        reachLevel(character,2);
        assertTrue(magic.learn(MagicSystem.Skill.WIND_SPIRIT,character));
        assertEquals(0,character.getUnspentSkillPoints());
        assertFalse(magic.upgrade(MagicSystem.Skill.WIND_SPIRIT,character));
        MagicSystem.CastResult first=magic.cast(MagicSystem.Skill.WIND_SPIRIT,character,1,1000);
        assertTrue(first.success);
        assertFalse(magic.cast(MagicSystem.Skill.WIND_SPIRIT,character,1,2000).success);
        assertTrue(magic.cast(MagicSystem.Skill.WIND_SPIRIT,character,1,5000).success);
        reachLevel(character,3);
        assertTrue(magic.upgrade(MagicSystem.Skill.WIND_SPIRIT,character));
        assertEquals(2,magic.getRank(MagicSystem.Skill.WIND_SPIRIT));
    }

    @Test public void defeatedCharacterCannotCastEvenWithMana(){
        RpgCharacter caster=new RpgCharacter();
        reachLevel(caster,2);
        MagicSystem magic=new MagicSystem();
        assertTrue(magic.learn(MagicSystem.Skill.WIND_SPIRIT,caster));
        caster.damage(Integer.MAX_VALUE);
        int manaBefore=caster.getCurrentMana();
        MagicSystem.CastResult result=magic.cast(MagicSystem.Skill.WIND_SPIRIT,caster,1,1000);
        assertFalse(result.success);
        assertEquals(manaBefore,caster.getCurrentMana());
    }

    @Test public void multiTargetSpellDamagesOnlyLivingTargetsWithinLimit(){
        RpgCharacter caster=new RpgCharacter();
        reachLevel(caster,2);
        MagicSystem magic=new MagicSystem();
        assertTrue(magic.learn(MagicSystem.Skill.EARTHEN_RIFT,caster));
        RpgCharacter dead=new RpgCharacter();
        dead.damage(1000);
        RpgCharacter first=new RpgCharacter();
        RpgCharacter second=new RpgCharacter();
        RpgCharacter third=new RpgCharacter();
        RpgCharacter fourth=new RpgCharacter();
        CombatSystem.Fighter attacker=new CombatSystem.Fighter("caster",caster,0,0);
        CombatSystem combat=new CombatSystem(new Random(7));
        CombatSystem.SpellCombatResult result=combat.castSpell(magic,MagicSystem.Skill.EARTHEN_RIFT,attacker,
            Arrays.asList(new CombatSystem.Fighter("dead",dead,0,0),
                new CombatSystem.Fighter("one",first,0,0),new CombatSystem.Fighter("two",second,0,0),
                new CombatSystem.Fighter("three",third,0,0),new CombatSystem.Fighter("four",fourth,0,0)),1000);
        assertTrue(result.success);
        assertEquals(3,result.targetResults.size());
        assertTrue(result.totalDamage>0);
        assertFalse(dead.isAlive());
        assertTrue(first.getCurrentHealth()<first.maxHealth());
        assertTrue(second.getCurrentHealth()<second.maxHealth());
        assertTrue(third.getCurrentHealth()<third.maxHealth());
        assertEquals(fourth.maxHealth(),fourth.getCurrentHealth());
    }

    @Test public void combatCannotDamageTheAttackerThroughSelfTargeting(){
        RpgCharacter character=new RpgCharacter();
        CombatSystem combat=new CombatSystem(new Random(1));
        CombatSystem.Result result=combat.attack(
            new CombatSystem.Fighter("self",character,100,100),
            new CombatSystem.Fighter("same",character,0,0));
        assertEquals(0,result.damage);
        assertEquals(character.maxHealth(),character.getCurrentHealth());
    }

    @Test public void manaPotionRestoresManaAndIsNotConsumedAtFullMana(){
        Inventory inventory=new Inventory(4,20);
        inventory.add(ItemCatalog.get("mana_potion"),1);
        RpgCharacter character=new RpgCharacter();
        ItemUseService service=new ItemUseService();
        assertFalse(service.use("mana_potion",inventory,character).used);
        assertEquals(1,inventory.count("mana_potion"));
        character.spendMana(20);
        ItemUseService.UseResult result=service.use("mana_potion",inventory,character);
        assertTrue(result.used);
        assertEquals(20,result.manaRestored);
        assertEquals(0,inventory.count("mana_potion"));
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
        assertEquals(100,character.getCurrentHealth());
        assertEquals(30,result.healthRestored);
        assertEquals(0,inventory.count("healing_potion"));
        assertEquals(8,CombatSystem.withEquipment("equipped",character,equipment).bonusAttack);
    }

    @Test public void saveRoundTripPreservesRpgInventoryEquipmentAndMagic() throws Exception {
        RpgCharacter character=new RpgCharacter();
        reachLevel(character,3);
        character.damage(17);
        character.spendAttributePoint("endurance");
        MagicSystem magic=new MagicSystem();
        assertTrue(magic.learn(MagicSystem.Skill.EARTHEN_RIFT,character));
        Inventory inventory=new Inventory(10,50);
        inventory.add(ItemCatalog.get("berries"),4);
        inventory.add(ItemCatalog.get("iron_sword"),1);
        Equipment equipment=new Equipment();
        assertTrue(equipment.equip("iron_sword",inventory));
        WorldSaveData before=new WorldSaveData(123456L,12,1f,2f,3f,10f,character,inventory,equipment,magic);
        WorldSaveData after=WorldSaveData.fromJson(before.toJson());
        RpgCharacter restored=after.restoreCharacter();
        MagicSystem restoredMagic=new MagicSystem();
        after.restoreMagic(restoredMagic);
        Equipment restoredEquipment=new Equipment();
        assertTrue(after.restoreEquipment(restoredEquipment,ItemCatalog::get));
        Inventory restoredInventory=new Inventory(10,50);
        assertTrue(WorldSaveRepository.restoreInventory(after,restoredInventory,ItemCatalog::get));
        assertEquals(character.getLevel(),restored.getLevel());
        assertEquals(character.getUnspentSkillPoints(),restored.getUnspentSkillPoints());
        assertEquals(character.getCurrentHealth(),restored.getCurrentHealth());
        assertEquals(1,restoredMagic.getRank(MagicSystem.Skill.EARTHEN_RIFT));
        assertEquals("iron_sword",restoredEquipment.getWeapon().getId());
        assertEquals(4,restoredInventory.count("berries"));
    }

    @Test public void versionOneSaveMigratesWithoutInventingSkillPoints() throws Exception {
        String legacy="{\"version\":1,\"saved_at\":10,\"world_day\":1,\"camera_x\":0,\"camera_z\":0,\"camera_yaw\":0,\"camera_distance\":8,"
            +"\"character\":{\"level\":1,\"experience\":0,\"unspent_points\":0,\"health\":100,\"mana\":40,"
            +"\"strength\":0,\"intelligence\":0,\"magic\":0,\"wisdom\":0,\"dexterity\":0,\"endurance\":0,\"charisma\":0},"
            +"\"inventory\":[],\"weapon_id\":null,\"armor_id\":null,\"skills\":{\"wind_spirit\":1,\"earthen_rift\":0,\"chain_lightning\":0}}";
        WorldSaveData migrated=WorldSaveData.fromJson(legacy);
        assertEquals(0,migrated.restoreCharacter().getUnspentSkillPoints());
        MagicSystem magic=new MagicSystem();
        migrated.restoreMagic(magic);
        assertEquals(1,magic.getRank(MagicSystem.Skill.WIND_SPIRIT));
        assertEquals(WorldSaveData.CURRENT_VERSION,2);
    }

    @Test public void equipmentRestoreIsAtomicWhenOneSavedItemIsMissing(){
        Equipment savedEquipment=new Equipment();
        Item missingArmor=new Item("removed_armor","Removed armor",Item.Type.ARMOR,2,1,1,0,0,0,3);
        savedEquipment.restore(ItemCatalog.get("iron_sword"),missingArmor);
        WorldSaveData data=new WorldSaveData(10,1,0,0,0,8,new RpgCharacter(),
            new Inventory(2,10),savedEquipment,new MagicSystem());
        Equipment current=new Equipment();
        current.restore(ItemCatalog.get("hunter_bow"),null);
        assertFalse(data.restoreEquipment(current,ItemCatalog::get));
        assertEquals("hunter_bow",current.getWeapon().getId());
    }

    @Test public void saveRepositoryMigratesLegacyStorageKey(){
        final java.util.Map<String,String> values=new java.util.HashMap<>();
        String legacy="{\"version\":1,\"saved_at\":10,\"world_day\":1,\"camera_x\":0,\"camera_z\":0,\"camera_yaw\":0,\"camera_distance\":8,"
            +"\"character\":{\"level\":1,\"experience\":0,\"unspent_points\":0,\"health\":100,\"mana\":40,"
            +"\"strength\":0,\"intelligence\":0,\"magic\":0,\"wisdom\":0,\"dexterity\":0,\"endurance\":0,\"charisma\":0},"
            +"\"inventory\":[]}";
        values.put("1000_lives_world_v1",legacy);
        WorldSaveRepository.Storage storage=new WorldSaveRepository.Storage(){
            @Override public String read(String key){return values.get(key);}
            @Override public void writeAtomically(String key,String value){values.put(key,value);}
            @Override public void delete(String key){values.remove(key);}
        };
        WorldSaveRepository.LoadResult result=new WorldSaveRepository(storage).load();
        assertTrue(result.isSuccess());
        assertTrue(values.containsKey("1000_lives_world_v2"));
        assertTrue(values.containsKey("1000_lives_world_v1"));
    }

    @Test public void saveRepositoryHandlesSaveLoadMissingAndDelete(){
        final java.util.Map<String,String> values=new java.util.HashMap<>();
        WorldSaveRepository.Storage storage=new WorldSaveRepository.Storage(){
            @Override public String read(String key){return values.get(key);}
            @Override public void writeAtomically(String key,String value){values.put(key,value);}
            @Override public void delete(String key){values.remove(key);}
        };
        WorldSaveRepository repository=new WorldSaveRepository(storage);
        assertFalse(repository.load().isSuccess());
        WorldSaveData data=new WorldSaveData(123,2,0,0,0,8,new RpgCharacter(),new Inventory(2,10));
        try{repository.save(data);}catch(Exception e){fail(e.getMessage());}
        assertTrue(repository.load().isSuccess());
        try{repository.delete();}catch(Exception e){fail(e.getMessage());}
        assertFalse(repository.load().isSuccess());
    }

    @Test public void failedInventoryRestoreDoesNotEraseCurrentItems(){
        Inventory savedItems=new Inventory(4,20);
        Item removedItem=new Item("removed_item","Removed",Item.Type.RESOURCE,1,10,1,0,0,0,0);
        savedItems.add(removedItem,3);
        WorldSaveData data=new WorldSaveData(100,1,0,0,0,8,new RpgCharacter(),savedItems);
        Inventory current=new Inventory(4,20);
        current.add(ItemCatalog.get("stone"),2);
        boolean restored=WorldSaveRepository.restoreInventory(data,current,ItemCatalog::get);
        assertFalse(restored);
        assertEquals(2,current.count("stone"));
        assertEquals(0,current.count("removed_item"));
    }

    @Test public void craftingConsumesIngredientsOnlyAfterSuccessfulOutputCreation(){
        Inventory inventory=new Inventory(6,30);
        inventory.add(ItemCatalog.get("berries"),3);
        inventory.add(ItemCatalog.get("crystal_shard"),1);
        CraftingSystem.CraftResult result=CraftingSystem.craft("healing_potion",inventory,new RpgCharacter());
        assertTrue(result.success);
        assertEquals(1,inventory.count("healing_potion"));
        assertEquals(0,inventory.count("berries"));
        assertEquals(0,inventory.count("crystal_shard"));
    }

    @Test public void craftingChecksLevelAndPreservesMaterialsOnFailure(){
        Inventory inventory=new Inventory(6,30);
        inventory.add(ItemCatalog.get("iron_ore"),5);
        inventory.add(ItemCatalog.get("wood"),2);
        RpgCharacter character=new RpgCharacter();
        CraftingSystem.CraftResult denied=CraftingSystem.craft("iron_sword",inventory,character);
        assertFalse(denied.success);
        assertEquals(5,inventory.count("iron_ore"));
        assertEquals(2,inventory.count("wood"));
        reachLevel(character,2);
        CraftingSystem.CraftResult crafted=CraftingSystem.craft("iron_sword",inventory,character);
        assertTrue(crafted.success);
        assertEquals(1,inventory.count("iron_sword"));
        assertEquals(0,inventory.count("iron_ore"));
        assertEquals(0,inventory.count("wood"));
    }

    @Test public void lootRollsAreDeterministicAndUncollectedItemsArePreserved(){
        LootTable table=new LootTable(Arrays.asList(
            new LootTable.DropRule("wood",5,5,100),
            new LootTable.DropRule("iron_ore",1,2,0)));
        java.util.List<LootTable.Drop> drops=table.roll(new Random(5));
        assertEquals(1,drops.size());
        assertEquals(5,drops.get(0).quantity);
        Inventory inventory=new Inventory(1,2);
        LootTable.GrantResult grant=LootTable.grant(drops,inventory);
        assertEquals(2,grant.acceptedQuantity);
        assertEquals(1,grant.remainder.size());
        assertEquals(3,grant.remainder.get(0).quantity);
        assertEquals(2,inventory.count("wood"));
    }

    @Test public void defeatedTargetAwardsExperienceOnlyOncePerConfirmedResult(){
        RpgCharacter victorCharacter=new RpgCharacter();
        RpgCharacter targetCharacter=new RpgCharacter();
        targetCharacter.damage(99);
        CombatSystem combat=new CombatSystem(new Random(1));
        CombatSystem.Fighter victor=new CombatSystem.Fighter("victor",victorCharacter,0,0);
        CombatSystem.Fighter target=new CombatSystem.Fighter("target",targetCharacter,0,0);
        CombatSystem.Result result=combat.attack(victor,target);
        assertTrue(result.defeated);
        assertEquals(1,combat.awardExperienceForDefeat(victor,result,RpgCharacter.experienceRequired(1)));
        assertEquals(2,victorCharacter.getLevel());
        assertEquals(0,combat.awardExperienceForDefeat(victor,result,500));
        assertEquals(0,combat.awardExperienceForDefeat(victor,null,500));
    }

    @Test public void saveRejectsInvalidCameraDistance(){
        try{
            new WorldSaveData(1,1,0,0,0,0,new RpgCharacter(),new Inventory(2,5));
            fail("Expected invalid camera distance to be rejected");
        }catch(IllegalArgumentException expected){
            assertTrue(expected.getMessage().contains("Camera distance"));
        }
    }

    @Test public void multiTargetSpellCannotHitSameCharacterThroughDifferentFighterIds(){
        RpgCharacter caster=new RpgCharacter();
        reachLevel(caster,2);
        MagicSystem magic=new MagicSystem();
        assertTrue(magic.learn(MagicSystem.Skill.EARTHEN_RIFT,caster));
        RpgCharacter shared=new RpgCharacter();
        RpgCharacter other=new RpgCharacter();
        CombatSystem.SpellCombatResult result=new CombatSystem(new Random(3)).castSpell(
            magic,MagicSystem.Skill.EARTHEN_RIFT,
            new CombatSystem.Fighter("caster",caster,0,0),
            Arrays.asList(new CombatSystem.Fighter("alias-a",shared,0,0),
                new CombatSystem.Fighter("alias-b",shared,0,0),
                new CombatSystem.Fighter("other",other,0,0)),1000);
        assertTrue(result.success);
        assertEquals(2,result.targetResults.size());
        assertEquals(shared.maxHealth()-result.targetResults.get(0).damage,shared.getCurrentHealth());
    }

    @Test public void defeatExperienceCanOnlyBeClaimedByTheActualAttacker(){
        RpgCharacter firstCharacter=new RpgCharacter();
        RpgCharacter unrelatedCharacter=new RpgCharacter();
        RpgCharacter targetCharacter=new RpgCharacter();
        targetCharacter.damage(99);
        CombatSystem combat=new CombatSystem(new Random(2));
        CombatSystem.Fighter first=new CombatSystem.Fighter("first",firstCharacter,0,0);
        CombatSystem.Fighter unrelated=new CombatSystem.Fighter("unrelated",unrelatedCharacter,0,0);
        CombatSystem.Result result=combat.attack(first,
            new CombatSystem.Fighter("target",targetCharacter,0,0));
        assertTrue(result.defeated);
        assertEquals(0,combat.awardExperienceForDefeat(unrelated,result,500));
        assertEquals(1,combat.awardExperienceForDefeat(first,result,500));
        assertEquals(0,combat.awardExperienceForDefeat(first,result,500));
    }

    @Test public void fractionalItemWeightsDoNotLoseCapacityToFloatingPointRounding(){
        Inventory inventory=new Inventory(5,0.3);
        Item light=item("light",0.1,10);
        assertEquals(3,inventory.add(light,10));
        assertEquals(3,inventory.count("light"));
        assertEquals(0.3,inventory.getCurrentWeight(),0.0000000001);
        assertEquals(0,inventory.add(light,1));
    }

    @Test(expected=org.json.JSONException.class)
    public void saveRejectsOversizedEquipmentItemIds() throws Exception {
        String invalid="{\\"version\\":2,\\"saved_at\\":1,\\"world_day\\":1,"
            +"\\"camera_x\\":0,\\"camera_z\\":0,\\"camera_yaw\\":0,\\"camera_distance\\":8,"
            +"\\"character\\":{\\"level\\":1,\\"experience\\":0,\\"unspent_points\\":0,"
            +"\\"skill_points\\":0,\\"health\\":100,\\"mana\\":40,\\"strength\\":0,"
            +"\\"intelligence\\":0,\\"magic\\":0,\\"wisdom\\":0,\\"dexterity\\":0,"
            +"\\"endurance\\":0,\\"charisma\\":0},\\"inventory\\":[],"
            +"\\"weapon_id\\":\\""+"x".repeat(65)+"\\",\\"armor_id\\":null}";
        WorldSaveData.fromJson(invalid);
    }

    @Test public void defeatedCharacterCannotConsumeHealingOrManaItems(){
        Inventory inventory=new Inventory(4,20);
        assertEquals(1,inventory.add(ItemCatalog.get("healing_potion"),1));
        assertEquals(1,inventory.add(ItemCatalog.get("mana_potion"),1));
        RpgCharacter character=new RpgCharacter();
        character.damage(Integer.MAX_VALUE);
        ItemUseService service=new ItemUseService();
        assertFalse(service.use("healing_potion",inventory,character).used);
        assertFalse(service.use("mana_potion",inventory,character).used);
        assertEquals(0,character.getCurrentHealth());
        assertEquals(2,inventory.count("healing_potion")+inventory.count("mana_potion"));
    }

    @Test public void ordinaryHealingCannotReviveACharacterAtZeroHealth(){
        RpgCharacter character=new RpgCharacter();
        character.damage(Integer.MAX_VALUE);
        character.heal(Integer.MAX_VALUE);
        assertEquals(0,character.getCurrentHealth());
        assertFalse(character.isAlive());
    }

    @Test public void progressionAndEnduranceCannotReviveACharacterAtZeroHealth(){
        RpgCharacter character=new RpgCharacter();
        character.damage(Integer.MAX_VALUE);
        character.addExperience(RpgCharacter.experienceRequired(1));
        assertEquals(0,character.getCurrentHealth());
        assertTrue(character.spendAttributePoint("endurance"));
        assertEquals(0,character.getCurrentHealth());
        assertFalse(character.isAlive());
    }
}
