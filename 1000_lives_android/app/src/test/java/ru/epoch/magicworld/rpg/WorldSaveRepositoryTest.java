package ru.epoch.magicworld.rpg;

import org.junit.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class WorldSaveRepositoryTest {
    private static final String VALID_LEGACY =
            "{\"version\":1,\"saved_at\":10,\"world_day\":1,\"camera_x\":0,\"camera_z\":0,\"camera_yaw\":0,\"camera_distance\":8,"
            + "\"character\":{\"level\":1,\"experience\":0,\"unspent_points\":0,\"health\":100,\"mana\":40,"
            + "\"strength\":0,\"intelligence\":0,\"magic\":0,\"wisdom\":0,\"dexterity\":0,\"endurance\":0,\"charisma\":0},"
            + "\"inventory\":[]}";

    @Test public void corruptedCurrentSlotFallsBackToValidLegacySave() {
        Map<String, String> values = new HashMap<>();
        values.put("1000_lives_world_v2", "{not-json");
        values.put("1000_lives_world_v1", VALID_LEGACY);
        WorldSaveRepository repository = new WorldSaveRepository(memoryStorage(values));

        WorldSaveRepository.LoadResult result = repository.load();

        assertTrue(result.isSuccess());
        assertEquals(1, result.data.level);
        assertNotNull(result.warning);
        assertTrue(result.warning.contains("повреждено"));
        assertTrue(values.get("1000_lives_world_v2").contains("\"version\":3"));
        assertEquals(VALID_LEGACY, values.get("1000_lives_world_v1"));
    }

    @Test public void nonFiniteCurrentSaveFallsBackToValidLegacySave() {
        Map<String, String> values = new HashMap<>();
        String invalidCurrent = VALID_LEGACY.replace("\"version\":1", "\"version\":2")
                .replace("\"camera_distance\":8", "\"camera_distance\":NaN")
                .replace("\"inventory\":[]}",
                        "\"inventory\":[],\"skills\":{\"wind_spirit\":0,"
                                + "\"earthen_rift\":0,\"chain_lightning\":0}}");
        values.put("1000_lives_world_v2", invalidCurrent);
        values.put("1000_lives_world_v1", VALID_LEGACY);

        WorldSaveRepository.LoadResult result =
                new WorldSaveRepository(memoryStorage(values)).load();

        assertTrue(result.isSuccess());
        assertEquals(1, result.data.level);
        assertNotNull(result.warning);
        assertTrue(result.warning.contains("повреждено"));
    }
    @Test public void corruptedCurrentSlotWithoutLegacyReturnsFailure() {
        Map<String, String> values = new HashMap<>();
        values.put("1000_lives_world_v2", "{not-json");
        WorldSaveRepository.LoadResult result =
                new WorldSaveRepository(memoryStorage(values)).load();
        assertFalse(result.isSuccess());
        assertTrue(result.error.contains("Повреждённое"));
    }

    @Test public void failedMigrationStillReturnsRecoverableLegacyProfile() {
        final Map<String, String> values = new HashMap<>();
        values.put("1000_lives_world_v1", VALID_LEGACY);
        WorldSaveRepository.Storage storage = new WorldSaveRepository.Storage() {
            @Override public String read(String key) { return values.get(key); }
            @Override public void writeAtomically(String key, String value) throws Exception {
                throw new Exception("storage unavailable");
            }
            @Override public void delete(String key) { values.remove(key); }
        };
        WorldSaveRepository.LoadResult result = new WorldSaveRepository(storage).load();
        assertTrue(result.isSuccess());
        assertNotNull(result.warning);
        assertTrue(result.warning.contains("не удалось"));
    }

    @Test public void failedLegacyCleanupDoesNotDeleteCurrentSave() {
        final Map<String, String> values = new HashMap<>();
        values.put("1000_lives_world_v2", "current-save");
        values.put("1000_lives_world_v1", "legacy-save");
        WorldSaveRepository.Storage storage = new WorldSaveRepository.Storage() {
            @Override public String read(String key) { return values.get(key); }
            @Override public void writeAtomically(String key, String value) { values.put(key, value); }
            @Override public void delete(String key) throws Exception {
                if ("1000_lives_world_v1".equals(key)) throw new Exception("legacy delete failed");
                values.remove(key);
            }
        };
        try {
            new WorldSaveRepository(storage).delete();
            fail("Expected legacy cleanup failure");
        } catch (Exception expected) {
            assertEquals("current-save", values.get("1000_lives_world_v2"));
        }
    }

    @Test public void unknownItemInCurrentSaveFallsBackToLegacy() {
        Map<String, String> values = new HashMap<>();
        Inventory inventory = new Inventory(4, 20);
        Item removed = new Item("removed_item", "Removed item",
                Item.Type.RESOURCE, 1, 10, 1, 0, 0, 0, 0);
        assertEquals(1, inventory.add(removed, 1));
        WorldSaveData current = new WorldSaveData(20, 1, 0, 0, 0, 8,
                new RpgCharacter(), inventory);
        values.put("1000_lives_world_v2", current.toJson());
        values.put("1000_lives_world_v1", VALID_LEGACY);

        WorldSaveRepository.LoadResult result =
                new WorldSaveRepository(memoryStorage(values)).load();

        assertTrue(result.isSuccess());
        assertEquals(1, result.data.level);
        assertNotNull(result.warning);
        assertTrue(result.warning.contains("повреждено"));
        assertTrue(values.get("1000_lives_world_v2").contains("\"version\":3"));
    }

    @Test public void outOfRangeSkillRankInCurrentSaveFallsBackToLegacy() {
        Map<String, String> values = new HashMap<>();
        String invalidCurrent = VALID_LEGACY.replace("\"version\":1", "\"version\":2")
                .replace("\"inventory\":[]}",
                        "\"inventory\":[],\"skills\":{\"wind_spirit\":6,"
                                + "\"earthen_rift\":0,\"chain_lightning\":0}}");
        values.put("1000_lives_world_v2", invalidCurrent);
        values.put("1000_lives_world_v1", VALID_LEGACY);

        WorldSaveRepository.LoadResult result =
                new WorldSaveRepository(memoryStorage(values)).load();

        assertTrue(result.isSuccess());
        assertNotNull(result.warning);
        assertTrue(result.warning.contains("повреждено"));
    }

    @Test public void versionTwoSaveRequiresCompleteSkillRanks() {
        String invalidCurrent = VALID_LEGACY.replace("\"version\":1", "\"version\":2");
        try {
            WorldSaveData.fromJson(invalidCurrent);
            fail("Version two save without skill ranks must be rejected");
        } catch (org.json.JSONException expected) {
            assertTrue(expected.getMessage().contains("skill"));
        }
    }

    @Test public void fractionalSkillRankIsRejected() {
        String invalid = VALID_LEGACY.replace("\"version\":1", "\"version\":2")
                .replace("\"inventory\":[]}",
                        "\"inventory\":[],\"skills\":{\"wind_spirit\":1.5,"
                                + "\"earthen_rift\":0,\"chain_lightning\":0}}");
        try {
            WorldSaveData.fromJson(invalid);
            fail("Fractional skill rank must be rejected");
        } catch (org.json.JSONException expected) {
            assertTrue(expected.getMessage().contains("integer"));
        }
    }

    @Test public void fractionalInventoryQuantityIsRejected() {
        String invalid = VALID_LEGACY.replace("\"version\":1", "\"version\":2")
                .replace("\"inventory\":[]}",
                        "\"inventory\":[{\"item_id\":\"berries\",\"quantity\":1.5}],"
                                + "\"skills\":{\"wind_spirit\":0,\"earthen_rift\":0,"
                                + "\"chain_lightning\":0}}");
        try {
            WorldSaveData.fromJson(invalid);
            fail("Fractional inventory quantity must be rejected");
        } catch (org.json.JSONException expected) {
            assertTrue(expected.getMessage().contains("integer"));
        }
    }

    @Test public void oversizedItemStackInCurrentSaveFallsBackToLegacy() {
        Map<String, String> values = new HashMap<>();
        String invalid = VALID_LEGACY.replace("\"version\":1", "\"version\":2")
                .replace("\"inventory\":[]}",
                        "\"inventory\":[{\"item_id\":\"berries\",\"quantity\":21}],"
                                + "\"skills\":{\"wind_spirit\":0,\"earthen_rift\":0,"
                                + "\"chain_lightning\":0}}");
        values.put("1000_lives_world_v2", invalid);
        values.put("1000_lives_world_v1", VALID_LEGACY);

        WorldSaveRepository.LoadResult result =
                new WorldSaveRepository(memoryStorage(values)).load();

        assertTrue(result.isSuccess());
        assertNotNull(result.warning);
        assertTrue(result.warning.contains("повреждено"));
    }

    private WorldSaveRepository.Storage memoryStorage(final Map<String, String> values) {
        return new WorldSaveRepository.Storage() {
            @Override public String read(String key) { return values.get(key); }
            @Override public void writeAtomically(String key, String value) {
                values.put(key, value);
            }
            @Override public void delete(String key) { values.remove(key); }
        };
    }
}
