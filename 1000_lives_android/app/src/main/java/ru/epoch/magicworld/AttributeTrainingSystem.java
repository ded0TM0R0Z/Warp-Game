package ru.epoch.magicworld;

import ru.epoch.magicworld.rpg.RpgCharacter;

/** Real-time proximity training with unlimited AFK accrual and no cooldown. */
public final class AttributeTrainingSystem {
    public static final class Update {
        public final AttributeTrainingZones.Zone zone;
        public final String status;
        public final int experienceAwarded;
        public final int attributesGained;
        private Update(AttributeTrainingZones.Zone zone, String status, int awarded, int gained) {
            this.zone=zone; this.status=status; this.experienceAwarded=awarded; this.attributesGained=gained;
        }
    }

    private String activeZoneId;
    private long lastRealtimeMs=Long.MIN_VALUE;
    private long accumulatedMs;
    private String lastStatus="";

    public Update update(float x,float z,long realtimeMs,RpgCharacter character) {
        if(character==null) throw new IllegalArgumentException("Player character is required");
        AttributeTrainingZones.Zone zone=AttributeTrainingZones.at(x,z);
        if(zone==null) {
            activeZoneId=null; accumulatedMs=0L; lastRealtimeMs=realtimeMs;
            return result(null,"Тренировка: войдите в одну из специальных зон.",0,0);
        }
        int current=attributeValue(character,zone.attribute);
        if(!zone.canTrain(current)) {
            activeZoneId=zone.id; accumulatedMs=0L; lastRealtimeMs=realtimeMs;
            return result(zone,"Зона закрыта: требуется "+attributeName(zone.attribute)+" "
                +zone.requiredAttribute+", сейчас "+current+".",0,0);
        }
        if(!zone.id.equals(activeZoneId)) {
            activeZoneId=zone.id; accumulatedMs=0L; lastRealtimeMs=realtimeMs;
        } else if(lastRealtimeMs==Long.MIN_VALUE || realtimeMs<lastRealtimeMs) {
            lastRealtimeMs=realtimeMs;
        } else {
            long delta=realtimeMs-lastRealtimeMs;
            lastRealtimeMs=realtimeMs;
            if(delta>0L) accumulatedMs=accumulatedMs>Long.MAX_VALUE-delta
                ?Long.MAX_VALUE:accumulatedMs+delta;
        }
        int awarded=0,gained=0;
        while(accumulatedMs>=AttributeTrainingZones.TRAINING_INTERVAL_MS) {
            current=attributeValue(character,zone.attribute);
            if(!zone.canTrain(current)) break;
            int reward=AttributeTrainingZones.reward(zone,current);
            gained+=character.addTrainingExperience(attributeKey(zone.attribute),reward);
            awarded+=reward;
            accumulatedMs-=AttributeTrainingZones.TRAINING_INTERVAL_MS;
        }
        current=attributeValue(character,zone.attribute);
        String key=attributeKey(zone.attribute);
        long remaining=AttributeTrainingZones.TRAINING_INTERVAL_MS-accumulatedMs;
        String status="Зона: "+zone.name+" · ×"+zone.multiplier
            +"\n"+attributeName(zone.attribute)+": "+current+" · опыт "
            +character.getTrainingExperience(key)+" / "+character.getTrainingExperienceRequired(key)
            +"\n+"+zone.rewardPerInterval()+" XP каждые 10 секунд · следующий тик через "
            +Math.max(0L,remaining/1000L)+" с";
        return result(zone,status,awarded,gained);
    }

    /** Prevents background time from being counted; a partial in-zone interval is retained. */
    public void resetRealtimeAnchor(){lastRealtimeMs=Long.MIN_VALUE;}
    public String getLastStatus(){return lastStatus;}
    private Update result(AttributeTrainingZones.Zone zone,String status,int awarded,int gained){
        lastStatus=status; return new Update(zone,status,awarded,gained);
    }
    private static int attributeValue(RpgCharacter c,AttributeTrainingZones.Attribute a){
        switch(a){case STRENGTH:return c.getStrength();case ENDURANCE:return c.getEndurance();
            case WISDOM:return c.getWisdom();default:throw new IllegalArgumentException();}
    }
    private static String attributeKey(AttributeTrainingZones.Attribute a){
        switch(a){case STRENGTH:return "strength";case ENDURANCE:return "endurance";
            case WISDOM:return "wisdom";default:throw new IllegalArgumentException();}
    }
    private static String attributeName(AttributeTrainingZones.Attribute a){
        switch(a){case STRENGTH:return "Сила";case ENDURANCE:return "Выносливость";
            case WISDOM:return "Мудрость";default:return "Характеристика";}
    }
}
