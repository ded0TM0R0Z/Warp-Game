package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic attribute-training sites with stat gates and strongly differentiated rewards. */
public final class AttributeTrainingZones {
    public enum Attribute { STRENGTH, ENDURANCE, WISDOM }

    public static final long TRAINING_INTERVAL_MS = 10_000L;
    public static final int BASE_TRAINING_XP = 4;

    public static final class Zone {
        public final String id;
        public final String name;
        public final Attribute attribute;
        public final int requiredAttribute;
        public final float x, z, radius;
        public final float multiplier;
        public final int danger;
        public final String description;
        public final String detail;

        private Zone(String id, String name, Attribute attribute, int requiredAttribute,
                     float x, float z, float radius, float multiplier, int danger,
                     String description) {
            this.id=id; this.name=name; this.attribute=attribute;
            this.requiredAttribute=requiredAttribute;
            this.x=x; this.z=z; this.radius=radius; this.multiplier=multiplier;
            this.danger=danger; this.description=description;
            detail=AttributeTrainingSystem.attributeName(attribute)+" ×"+multiplier+" · от "+requiredAttribute;
        }

        public boolean contains(float px, float pz) {
            float dx=px-x, dz=pz-z;
            return dx*dx+dz*dz <= radius*radius;
        }

        public int rewardPerInterval() {
            return Math.max(1, Math.round(BASE_TRAINING_XP * multiplier));
        }

        public boolean canTrain(int currentAttribute) {
            return currentAttribute >= requiredAttribute;
        }
    }

    private static final List<Zone> ZONES;
    static {
        float s = MapGeography.WORLD_SCALE;
        List<Zone> zones = new ArrayList<>();

        // Strength: entry training is accessible; the heaviest feats demand real strength.
        zones.add(new Zone("strength_cactus", "Кактусовый уступ", Attribute.STRENGTH, 2,
            -88f*s, -96f*s, 5.0f, 0.5f, 1,
            "Начальные упражнения с сопротивлением среди колючих зарослей."));
        zones.add(new Zone("strength_forge_stone", "Каменная плита", Attribute.STRENGTH, 6,
            -155f*s, 75f*s, 5.5f, 2.5f, 2,
            "Перемещение тяжёлой плиты на горном плато."));
        zones.add(new Zone("strength_boulder", "Камень великана", Attribute.STRENGTH, 12,
            145f*s, -70f*s, 7.0f, 6.0f, 3,
            "Подъём и удержание исполинского валуна."));

        // Endurance: harsher environments require preparation and grant much more progress.
        zones.add(new Zone("endurance_cliff", "Ветровой уступ", Attribute.ENDURANCE, 2,
            175f*s, 100f*s, 6.0f, 0.75f, 1,
            "Подъём по длинному горному склону."));
        zones.add(new Zone("endurance_quicksand", "Зыбучие пески", Attribute.ENDURANCE, 5,
            -55f*s, -150f*s, 7.0f, 2.0f, 3,
            "Преодоление зыбкой кромки по устойчивому маршруту."));
        zones.add(new Zone("endurance_whirlwind", "Пустынный смерч", Attribute.ENDURANCE, 9,
            -110f*s, -130f*s, 8.0f, 4.0f, 4,
            "Короткие забеги против сильных порывов ветра."));
        zones.add(new Zone("endurance_lava", "Лавовое озеро", Attribute.ENDURANCE, 15,
            30f*s, 88f*s, 8.0f, 8.0f, 5,
            "Тренировка у экстремального жара на защищённой площадке за пределами лавы."));

        // Wisdom: quiet contemplation starts early; the ancient monolith is an advanced site.
        zones.add(new Zone("wisdom_mat", "Коврик у озера", Attribute.WISDOM, 1,
            -130f*s, 52f*s + 34f, 4.0f, 0.5f, 0,
            "Начальная медитация у воды."));
        zones.add(new Zone("wisdom_sakura", "Сакура мудреца", Attribute.WISDOM, 5,
            -165f*s, 52f*s, 9.0f, 3.0f, 0,
            "Созерцание под древней сакурой."));
        zones.add(new Zone("wisdom_monolith", "Древний монолит", Attribute.WISDOM, 11,
            165f*s, 76f*s, 6.0f, 5.5f, 1,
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

    /** Returns the uncapped reward for one completed ten-second in-zone interval. */
    public static int reward(Zone zone, int currentAttribute) {
        return zone == null || !zone.canTrain(currentAttribute)
            ? 0 : zone.rewardPerInterval();
    }
}
