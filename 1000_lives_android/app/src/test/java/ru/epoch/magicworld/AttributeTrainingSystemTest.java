package ru.epoch.magicworld;

import org.junit.Test;
import ru.epoch.magicworld.rpg.RpgCharacter;
import static org.junit.Assert.*;

public class AttributeTrainingSystemTest {
    private RpgCharacter character(int strength,int endurance,int wisdom) {
        RpgCharacter c=new RpgCharacter();
        c.restoreProgress(1,0,0,strength,0,0,wisdom,0,0,endurance,0,c.maxHealth(),c.maxMana());
        return c;
    }

    private AttributeTrainingZones.Zone zone(String id) {
        for(AttributeTrainingZones.Zone z:AttributeTrainingZones.all()) if(id.equals(z.id)) return z;
        throw new AssertionError("Missing zone "+id);
    }

    @Test public void trainingRequiresMinimumAttribute() {
        AttributeTrainingSystem system=new AttributeTrainingSystem();
        RpgCharacter c=character(0,0,0);
        AttributeTrainingSystem.Update update=system.update(zone("wisdom_mat").x,zone("wisdom_mat").z,0L,c);
        assertTrue(update.status.contains("Зона закрыта"));
        assertEquals(0,c.getTrainingExperience("wisdom"));
    }

    @Test public void afkPresenceAwardsXpAfterTenSeconds() {
        AttributeTrainingSystem system=new AttributeTrainingSystem();
        RpgCharacter c=character(0,0,1);
        AttributeTrainingZones.Zone z=zone("wisdom_mat");
        system.update(z.x,z.z,1_000L,c);
        assertEquals(0,c.getTrainingExperience("wisdom"));
        AttributeTrainingSystem.Update update=system.update(z.x,z.z,11_000L,c);
        assertEquals(2,update.experienceAwarded);
        assertEquals(2,c.getTrainingExperience("wisdom"));
    }

    @Test public void longAfkSessionHasNoVisitCapOrCooldown() {
        AttributeTrainingSystem system=new AttributeTrainingSystem();
        RpgCharacter c=character(0,0,1);
        AttributeTrainingZones.Zone z=zone("wisdom_mat");
        system.update(z.x,z.z,0L,c);
        int total=0;
        for(int i=1;i<=2_000;i++) total+=system.update(z.x,z.z,i*10_000L,c).experienceAwarded;
        assertEquals(4_000,total);
        assertTrue(c.getTrainingExperience("wisdom")>0 || c.getWisdom()>1);
    }

    @Test public void changingZoneRestartsTheTenSecondInterval() {
        AttributeTrainingSystem system=new AttributeTrainingSystem();
        RpgCharacter c=character(1,1,1);
        AttributeTrainingZones.Zone first=zone("wisdom_mat"), second=zone("strength_cactus");
        system.update(first.x,first.z,0L,c);
        system.update(first.x,first.z,9_000L,c);
        system.update(second.x,second.z,9_001L,c);
        assertEquals(0,system.update(second.x,second.z,18_999L,c).experienceAwarded);
        assertEquals(2,system.update(second.x,second.z,19_001L,c).experienceAwarded);
    }

    @Test public void trainingDoesNotChangeCharacterLevelXp() {
        RpgCharacter c=character(0,0,1);
        int level=c.getLevel();
        c.addTrainingExperience("wisdom",100);
        assertEquals(level,c.getLevel());
        assertEquals(100,c.getTrainingExperience("wisdom"));
    }
}
