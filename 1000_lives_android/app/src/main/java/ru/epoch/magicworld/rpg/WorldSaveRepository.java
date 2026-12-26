package ru.epoch.magicworld.rpg;

/** Version-aware save orchestration. Storage is injected to avoid changing platform storage contracts. */
public final class WorldSaveRepository {
    public interface Storage {
        String read(String key) throws Exception;
        void writeAtomically(String key,String value) throws Exception;
        void delete(String key) throws Exception;
    }
    public interface ItemResolver { Item resolve(String itemId); }
    public static final class LoadResult {
        public final WorldSaveData data; public final String error; public final String warning;
        private LoadResult(WorldSaveData data,String error,String warning){this.data=data;this.error=error;this.warning=warning;}
        public boolean isSuccess(){return data!=null;}
    }
    private static final String SAVE_KEY="1000_lives_world_v2";
    private static final String LEGACY_SAVE_KEY="1000_lives_world_v1";
    private final Storage storage;
    public WorldSaveRepository(Storage storage){if(storage==null)throw new IllegalArgumentException("Storage adapter is required");this.storage=storage;}
    public void save(WorldSaveData data)throws Exception{
        if(data==null)throw new IllegalArgumentException("Save data is required");
        storage.writeAtomically(SAVE_KEY,data.toJson());
    }
    /** Loads against the built-in catalog; custom catalogs can use the resolver overload. */
    public LoadResult load(){
        return load(ItemCatalog::get);
    }

    /** Validates every inventory/equipment reference before accepting either save slot. */
    public LoadResult load(ItemResolver resolver){
        if(resolver==null)return new LoadResult(null,"Каталог предметов недоступен",null);
        try{
            String raw=null;
            String currentError=null;
            try { raw=storage.read(SAVE_KEY); }
            catch(Exception readError) { currentError="Не удалось прочитать текущее сохранение"; }
            if(raw!=null&&!raw.trim().isEmpty()){
                try{
                    WorldSaveData current=WorldSaveData.fromJson(raw);
                    current.validateItems(resolver::resolve);
                    return new LoadResult(current,null,null);
                }catch(Exception invalidCurrentSave){
                    currentError="Текущее сохранение повреждено или содержит неизвестные предметы";
                }
            }
            String legacy=storage.read(LEGACY_SAVE_KEY);
            if(legacy==null||legacy.trim().isEmpty()){
                return new LoadResult(null,currentError==null?"Сохранение не найдено":
                    "Повреждённое или несовместимое сохранение",null);
            }
            WorldSaveData migrated;
            try{
                migrated=WorldSaveData.fromJson(legacy);
                migrated.validateItems(resolver::resolve);
            }catch(Exception invalidLegacySave){
                return new LoadResult(null,"Повреждённое или несовместимое сохранение",null);
            }
            try{
                storage.writeAtomically(SAVE_KEY,migrated.toJson());
                return new LoadResult(migrated,null,currentError==null?null:
                    "Текущее сохранение повреждено; восстановлена предыдущая копия");
            }catch(Exception migrationError){
                return new LoadResult(migrated,null,currentError==null?
                    "Сохранение загружено, но обновлённую копию записать не удалось":
                    "Текущее сохранение повреждено; предыдущая копия загружена, но не мигрирована");
            }
        }catch(Exception e){return new LoadResult(null,"Не удалось прочитать сохранение",null);}
    }
    public void delete()throws Exception{
        // Remove the fallback first; if that fails, the current save remains intact.
        storage.delete(LEGACY_SAVE_KEY);
        storage.delete(SAVE_KEY);
    }
    public static boolean restoreInventory(WorldSaveData data,Inventory inventory,ItemResolver resolver){
        if(data==null||inventory==null||resolver==null)throw new IllegalArgumentException("Restore arguments are required");
        Inventory staged=new Inventory(inventory.getSlotLimit(),inventory.getWeightLimit());
        for(int i=0;i<data.getInventoryEntryCount();i++){
            Item item=resolver.resolve(data.getInventoryItemId(i));
            int quantity=data.getInventoryQuantity(i);
            if(item==null||!data.getInventoryItemId(i).equals(item.getId())||quantity<1||staged.add(item,quantity)!=quantity)return false;
        }
        return inventory.replaceContents(staged);
    }
}
