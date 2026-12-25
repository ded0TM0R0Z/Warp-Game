package ru.epoch.magicworld.rpg;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Versioned, self-contained RPG save payload. World/renderer state is supplied by its owner. */
public final class WorldSaveData {
    public static final int CURRENT_VERSION=4;
    public final long savedAtEpochMs;
    public final int worldDay;
    public final float cameraX,cameraZ,cameraYaw,cameraDistance;
    public final float playerX,playerZ,playerYaw;
    public final boolean playerPositionInitialized;
    public final int level,experience,unspentPoints,skillPoints,health,mana;
    public final int strengthTrainingExperience,enduranceTrainingExperience,wisdomTrainingExperience;
    public final int strength,intelligence,magic,wisdom,dexterity,endurance,charisma;
    private final JSONArray inventory;
    public final String weaponId,armorId;
    public final int windSpiritRank,earthenRiftRank,chainLightningRank;

    public WorldSaveData(long savedAtEpochMs,int worldDay,float cameraX,float cameraZ,float cameraYaw,float cameraDistance,
                         RpgCharacter character,Inventory items){
        this(savedAtEpochMs,worldDay,cameraX,cameraZ,cameraYaw,cameraDistance,
            cameraX,cameraZ,cameraYaw,true,character,items,null,null);
    }
    public WorldSaveData(long savedAtEpochMs,int worldDay,float cameraX,float cameraZ,float cameraYaw,float cameraDistance,
                         RpgCharacter character,Inventory items,Equipment equipment,MagicSystem magicSystem){
        this(savedAtEpochMs,worldDay,cameraX,cameraZ,cameraYaw,cameraDistance,
            cameraX,cameraZ,cameraYaw,true,character,items,equipment,magicSystem);
    }
    public WorldSaveData(long savedAtEpochMs,int worldDay,float cameraX,float cameraZ,float cameraYaw,float cameraDistance,
                         float playerX,float playerZ,float playerYaw,boolean playerPositionInitialized,
                         RpgCharacter character,Inventory items,Equipment equipment,MagicSystem magicSystem){
        if(savedAtEpochMs<0||worldDay<0||character==null||items==null||items.getUsedSlots()>256)throw new IllegalArgumentException("Invalid save data");
        this.savedAtEpochMs=savedAtEpochMs;this.worldDay=worldDay;
        this.cameraX=finite(cameraX);this.cameraZ=finite(cameraZ);this.cameraYaw=finite(cameraYaw);this.cameraDistance=finite(cameraDistance);
        this.playerX=finite(playerX);this.playerZ=finite(playerZ);this.playerYaw=finite(playerYaw);
        this.playerPositionInitialized=playerPositionInitialized;
        if(this.cameraDistance<=0f)throw new IllegalArgumentException("Camera distance must be positive");
        level=character.getLevel();experience=character.getExperience();unspentPoints=character.getUnspentAttributePoints();
        skillPoints=character.getUnspentSkillPoints();
        strengthTrainingExperience=character.getTrainingExperience("strength");
        enduranceTrainingExperience=character.getTrainingExperience("endurance");
        wisdomTrainingExperience=character.getTrainingExperience("wisdom");
        health=character.getCurrentHealth();mana=character.getCurrentMana();
        strength=character.getStrength();intelligence=character.getIntelligence();magic=character.getMagic();
        wisdom=character.getWisdom();dexterity=character.getDexterity();endurance=character.getEndurance();charisma=character.getCharisma();
        weaponId=equipment==null||equipment.getWeapon()==null?null:equipment.getWeapon().getId();
        armorId=equipment==null||equipment.getArmor()==null?null:equipment.getArmor().getId();
        windSpiritRank=magicSystem==null?0:magicSystem.getRank(MagicSystem.Skill.WIND_SPIRIT);
        earthenRiftRank=magicSystem==null?0:magicSystem.getRank(MagicSystem.Skill.EARTHEN_RIFT);
        chainLightningRank=magicSystem==null?0:magicSystem.getRank(MagicSystem.Skill.CHAIN_LIGHTNING);
        inventory=new JSONArray();
        for(Inventory.Stack stack:items.getStacks()){
            JSONObject row=new JSONObject();
            try{row.put("item_id",stack.getItem().getId());row.put("quantity",stack.getQuantity());inventory.put(row);}
            catch(JSONException impossible){throw new IllegalStateException(impossible);}
        }
    }
    private WorldSaveData(JSONObject json)throws JSONException{
        int version=json.getInt("version");
        if(version<1||version>CURRENT_VERSION)throw new JSONException("Unsupported save version");
        savedAtEpochMs=json.getLong("saved_at");worldDay=json.getInt("world_day");
        if(savedAtEpochMs<0||worldDay<0)throw new JSONException("Invalid save timestamp or world day");
        cameraX=finite((float)json.getDouble("camera_x"));cameraZ=finite((float)json.getDouble("camera_z"));
        cameraYaw=finite((float)json.getDouble("camera_yaw"));cameraDistance=finite((float)json.getDouble("camera_distance"));
        if(cameraDistance<=0f)throw new JSONException("Invalid camera distance");
        playerX=version>=4?finite((float)json.getDouble("player_x")):cameraX;
        playerZ=version>=4?finite((float)json.getDouble("player_z")):cameraZ;
        playerYaw=version>=4?finite((float)json.getDouble("player_yaw")):cameraYaw;
        playerPositionInitialized=version>=4?json.getBoolean("player_initialized"):true;
        JSONObject c=json.getJSONObject("character");
        int savedLevel=c.getInt("level");
        if(savedLevel<1||savedLevel>RpgCharacter.MAX_LEVEL)throw new JSONException("Invalid character level");
        level=savedLevel;experience=Math.max(0,c.getInt("experience"));
        if(experience>=RpgCharacter.experienceRequired(level)&&level<RpgCharacter.MAX_LEVEL)
            throw new JSONException("Experience exceeds current level threshold");
        unspentPoints=bounded(c.getInt("unspent_points"),0,100000);
        skillPoints=version>=2?bounded(c.optInt("skill_points",0),0,100000):0;
        strengthTrainingExperience=version>=3?strictInteger(c,"strength_training_xp",0,5_000_000):0;
        enduranceTrainingExperience=version>=3?strictInteger(c,"endurance_training_xp",0,5_000_000):0;
        wisdomTrainingExperience=version>=3?strictInteger(c,"wisdom_training_xp",0,5_000_000):0;
        health=Math.max(0,c.getInt("health"));mana=Math.max(0,c.getInt("mana"));
        strength=nonnegative(c,"strength");intelligence=nonnegative(c,"intelligence");magic=nonnegative(c,"magic");
        wisdom=nonnegative(c,"wisdom");dexterity=nonnegative(c,"dexterity");endurance=nonnegative(c,"endurance");charisma=nonnegative(c,"charisma");
        weaponId=json.isNull("weapon_id")?null:json.optString("weapon_id",null);
        armorId=json.isNull("armor_id")?null:json.optString("armor_id",null);
        if(!validOptionalItemId(weaponId)||!validOptionalItemId(armorId))
            throw new JSONException("Invalid equipment item ID");
        JSONObject skills=json.optJSONObject("skills");
        if(version>=2&&skills==null)throw new JSONException("Missing skill ranks");
        if(json.has("skills")&&skills==null)throw new JSONException("Invalid skill ranks");
        windSpiritRank=skillRank(skills,"wind_spirit");earthenRiftRank=skillRank(skills,"earthen_rift");
        chainLightningRank=skillRank(skills,"chain_lightning");
        inventory=json.getJSONArray("inventory");
        if(inventory.length()>256)throw new JSONException("Inventory exceeds save limit");
        for(int i=0;i<inventory.length();i++){
            JSONObject row=inventory.optJSONObject(i);
            if(row==null||row.optString("item_id","").trim().isEmpty()
                    ||row.optString("item_id","").length()>64)
                throw new JSONException("Invalid inventory entry");
            strictInteger(row,"quantity",1,Integer.MAX_VALUE);
        }
    }
    public String toJson(){
        try{
            JSONObject c=new JSONObject().put("level",level).put("experience",experience).put("unspent_points",unspentPoints)
                .put("skill_points",skillPoints).put("strength_training_xp",strengthTrainingExperience)
                .put("endurance_training_xp",enduranceTrainingExperience).put("wisdom_training_xp",wisdomTrainingExperience)
                .put("health",health).put("mana",mana).put("strength",strength).put("intelligence",intelligence)
                .put("magic",magic).put("wisdom",wisdom).put("dexterity",dexterity).put("endurance",endurance).put("charisma",charisma);
            return new JSONObject().put("version",CURRENT_VERSION).put("saved_at",savedAtEpochMs).put("world_day",worldDay)
                .put("camera_x",cameraX).put("camera_z",cameraZ).put("camera_yaw",cameraYaw).put("camera_distance",cameraDistance)
                .put("player_x",playerX).put("player_z",playerZ).put("player_yaw",playerYaw)
                .put("player_initialized",playerPositionInitialized).put("character",c).put("inventory",new JSONArray(inventory.toString()))
                .put("weapon_id",weaponId).put("armor_id",armorId)
                .put("skills",new JSONObject().put("wind_spirit",windSpiritRank).put("earthen_rift",earthenRiftRank)
                    .put("chain_lightning",chainLightningRank)).toString();
        }catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    public static WorldSaveData fromJson(String json)throws JSONException{
        if(json==null||json.length()>262144)throw new JSONException("Save is empty or too large");
        try{
            return new WorldSaveData(new JSONObject(json));
        }catch(IllegalArgumentException invalidValue){
            // Normalize constructor validation failures so repository fallback
            // treats semantically corrupt JSON like syntactically corrupt JSON.
            throw new JSONException("Invalid save data: "+invalidValue.getMessage());
        }
    }
    public void restoreMagic(MagicSystem magicSystem){
        if(magicSystem==null)throw new IllegalArgumentException("Magic system is required");
        magicSystem.restoreRank(MagicSystem.Skill.WIND_SPIRIT,windSpiritRank);
        magicSystem.restoreRank(MagicSystem.Skill.EARTHEN_RIFT,earthenRiftRank);
        magicSystem.restoreRank(MagicSystem.Skill.CHAIN_LIGHTNING,chainLightningRank);
        magicSystem.restoreCooldowns();
    }
    public boolean restoreEquipment(Equipment equipment,ItemCatalogResolver resolver){
        if(equipment==null||resolver==null)throw new IllegalArgumentException("Equipment restore arguments are required");
        Item weapon=weaponId==null?null:resolver.resolve(weaponId);
        Item armor=armorId==null?null:resolver.resolve(armorId);
        if(weaponId!=null&&(weapon==null||!weaponId.equals(weapon.getId())||weapon.getType()!=Item.Type.WEAPON))return false;
        if(armorId!=null&&(armor==null||!armorId.equals(armor.getId())||armor.getType()!=Item.Type.ARMOR))return false;
        equipment.restore(weapon,armor);
        return true;
    }
    public interface ItemCatalogResolver { Item resolve(String itemId); }
    public RpgCharacter restoreCharacter(){
        RpgCharacter character=new RpgCharacter();
        character.restoreProgress(level,experience,unspentPoints,strength,intelligence,magic,wisdom,dexterity,skillPoints,endurance,charisma,health,mana);
        character.restoreTrainingExperience(strengthTrainingExperience,enduranceTrainingExperience,wisdomTrainingExperience);
        return character;
    }
    public int getInventoryEntryCount(){return inventory.length();}
    public String getInventoryItemId(int index){return inventory.optJSONObject(index)==null?null:inventory.optJSONObject(index).optString("item_id",null);}
    public int getInventoryQuantity(int index){return inventory.optJSONObject(index)==null?0:Math.max(0,inventory.optJSONObject(index).optInt("quantity",0));}

    /** Rejects saves whose item references cannot be resolved by the active catalog. */
    public void validateItems(ItemCatalogResolver resolver)throws JSONException{
        if(resolver==null)throw new IllegalArgumentException("Item resolver is required");
        for(int i=0;i<inventory.length();i++){
            String id=getInventoryItemId(i);
            int quantity=getInventoryQuantity(i);
            Item item=resolver.resolve(id);
            if(item==null||!id.equals(item.getId())||quantity<1||quantity>item.getMaxStack())
                throw new JSONException("Unknown or invalid inventory item: "+id);
        }
        if(weaponId!=null){
            Item weapon=resolver.resolve(weaponId);
            if(weapon==null||!weaponId.equals(weapon.getId())||weapon.getType()!=Item.Type.WEAPON)
                throw new JSONException("Unknown or invalid weapon: "+weaponId);
        }
        if(armorId!=null){
            Item armor=resolver.resolve(armorId);
            if(armor==null||!armorId.equals(armor.getId())||armor.getType()!=Item.Type.ARMOR)
                throw new JSONException("Unknown or invalid armor: "+armorId);
        }
    }

    private static boolean validOptionalItemId(String id){
        return id==null||(!id.trim().isEmpty()&&id.length()<=64);
    }
    private static int skillRank(JSONObject skills,String key)throws JSONException{
        return skills==null?0:strictInteger(skills,key,0,5);
    }
    private static int strictInteger(JSONObject object,String key,int min,int max)throws JSONException{
        Object value=object.opt(key);
        if(!(value instanceof Number))throw new JSONException("Invalid integer field: "+key);
        double number=((Number)value).doubleValue();
        if(Double.isNaN(number)||Double.isInfinite(number)||number!=Math.rint(number)
                ||number<min||number>max)
            throw new JSONException("Out-of-range integer field: "+key);
        return (int)number;
    }
    private static int nonnegative(JSONObject o,String k)throws JSONException{return Math.max(0,o.getInt(k));}
    private static int bounded(int v,int min,int max){return Math.max(min,Math.min(max,v));}
    private static float finite(float v){if(Float.isNaN(v)||Float.isInfinite(v))throw new IllegalArgumentException("Non-finite camera value");return v;}
}
