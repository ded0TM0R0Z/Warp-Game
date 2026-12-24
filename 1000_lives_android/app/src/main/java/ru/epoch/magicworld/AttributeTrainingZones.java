package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Deterministic attribute-training sites. Coordinates are expressed in world units.
 * A site grants focused training XP only while the player remains inside its radius.
 */
public final class AttributeTrainingZones {
    public enum Attribute { STRENGTH, ENDURANCE, WISDOM }

    public static final long TRAINING_INTERVAL_MS = 10_000L;
    public static final long REST_INTERVAL_MS = 45_000L;
    public static final int BASE_TRAINING_XP = 5;
    public static final int MAX_XP_PER_VISIT = 120;

    public static final class Zone {
        public final String id;
        public final String name;
        public final Attribute attribute;
        public final float x, z, radius;
        public final float multiplier;
        public final int danger;
        public final String description;

        private Zone(String id, String name, Attribute attribute, float x, float z,
                     float radius, float multiplier, int danger, String description) {
            this.id=id; this.name=name; this.attribute=attribute; this.x=x; this.z=z;
            this.radius=radius; this.multiplier=multiplier; this.danger=danger;
            this.description=description;
        }

        public boolean contains(float px, float pz) {
            float dx=px-x, dz=pz-z;
            return dx*dx+dz*dz <= radius*radius;
        }

        public int rewardPerInterval() {
            return Math.max(1, Math.round(BASE_TRAINING_XP * multiplier));
        }
    }

    private static final List<Zone> ZONES;
    static {
        float s = MapGeography.WORLD_SCALE;
        List<Zone> zones = new ArrayList<>();
        // Strength: resistance training and controlled heavy work.
        zones.add(new Zone("strength_boulder", "Камень великана", Attribute.STRENGTH,
            145f*s, -70f*s, 7.0f, 2.00f, 2,
            "Подъём и удержание тяжёлого валуна."));
        zones.add(new Zone("strength_cactus", "Кактусовый уступ", Attribute.STRENGTH,
            -88f*s, -96f*s, 5.0f, 1.35f, 1,
            "Упражнения с сопротивлением среди колючих зарослей."));
        zones.add(new Zone("strength_forge_stone", "Каменная плита", Attribute.STRENGTH,
            -155f*s, 75f*s, 5.5f, 1.60f, 2,
            "Перемещение тяжёлой плиты на горном плато."));

        // Endurance: environmental hazards reward controlled exposure, not standing in danger.
        zones.add(new Zone("endurance_lava", "Лавовое озеро", Attribute.ENDURANCE,
            30f*s, 88f*s, 8.0f, 2.10f, 5,
            "Тренировка у жара; безопасная площадка находится за пределами лавы."));
        zones.add(new Zone("endurance_whirlwind", "Пустынный смерч", Attribute.ENDURANCE,
            -110f*s, -130f*s, 8.0f, 1.80f, 4,
            "Короткие забеги против порывов ветра."));
        zones.add(new Zone("endurance_quicksand", "Зыбучие пески", Attribute.ENDURANCE,
            -55f*s, -150f*s, 7.0f, 1.65f, 4,
            "Преодоление зыбкой кромки по устойчивому маршруту."));
        zones.add(new Zone("endurance_cliff", "Ветровой уступ", Attribute.ENDURANCE,
            175f*s, 100f*s, 6.0f, 1.45f, 3,
            "Подъём по длинному горному склону."));

        // Wisdom: safe, low-risk places that reward stillness and attention.
        zones.add(new Zone("wisdom_sakura", "Сакура мудреца", Attribute.WISDOM,
            -130f*s, 52f*s, 9.0f, 1.85f, 0,
            "Созерцание под древней сакурой."));
        zones.add(new Zone("wisdom_mat", "Коврик у озера", Attribute.WISDOM,
            -130f*s, 52f*s + 13f, 4.0f, 1.55f, 0,
            "Медитация у воды."));
        zones.add(new Zone("wisdom_monolith", "Древний монолит", Attribute.WISDOM,
            137f*s, 76f*s, 6.0f, 1.70f, 1,
            "Изучение древних знаков у озера."));
        ZONES = Collections.unmodifiableList(zones);
    }

    private AttributeTrainingZones() { }

    public static List<Zone> all() { return ZONES; }

    public static Zone at(float x, float z) {
        Zone best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Zone zone : ZONES) {
            float dx=x-zone.x, dz=z-zone.z;
            float d=dx*dx+dz*dz;
            if (d <= zone.radius*zone.radius && d < bestDistance) {
                best=zone; bestDistance=d;
            }
        }
        return best;
    }

    /** Returns zero until the full interval has elapsed; caller owns visit/cooldown state. */
    public static int reward(Zone zone) {
        return zone == null ? 0 : zone.rewardPerInterval();
    }
}
