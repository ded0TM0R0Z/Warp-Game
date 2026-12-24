package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.*;

public class AttributeTrainingZonesTest {
    @Test public void allThreeAttributesHaveDedicatedSites() {
        boolean strength=false, endurance=false, wisdom=false;
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            strength |= zone.attribute == AttributeTrainingZones.Attribute.STRENGTH;
            endurance |= zone.attribute == AttributeTrainingZones.Attribute.ENDURANCE;
            wisdom |= zone.attribute == AttributeTrainingZones.Attribute.WISDOM;
        }
        assertTrue(strength);
        assertTrue(endurance);
        assertTrue(wisdom);
    }

    @Test public void sitesHaveProgressiveStatRequirements() {
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            assertTrue(zone.requiredAttribute >= 1);
            assertEquals(0, AttributeTrainingZones.reward(zone, zone.requiredAttribute - 1));
            assertEquals(zone.rewardPerInterval(),
                AttributeTrainingZones.reward(zone, zone.requiredAttribute));
        }
    }

    @Test public void rewardMultipliersHaveMeaningfulSpread() {
        int min=Integer.MAX_VALUE, max=0;
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            int reward=zone.rewardPerInterval();
            min=Math.min(min,reward);
            max=Math.max(max,reward);
        }
        assertTrue("Training sites should not all reward nearly the same XP", max >= min * 8);
        assertEquals(32, max);
    }

    @Test public void trainingIntervalIsTenSecondsAndHasNoVisitCap() {
        assertEquals(10_000L, AttributeTrainingZones.TRAINING_INTERVAL_MS);
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            assertTrue(zone.rewardPerInterval() > 0);
        }
    }

    @Test public void trainingDoesNotApplyOutsideTheSite() {
        AttributeTrainingZones.Zone zone = AttributeTrainingZones.all().get(0);
        assertFalse(zone.contains(zone.x + zone.radius + 1f, zone.z));
        assertNull(AttributeTrainingZones.at(zone.x + zone.radius + 1f, zone.z));
    }

    @Test public void sitesDoNotOverlap() {
        for (int i=0; i<AttributeTrainingZones.all().size(); i++) {
            AttributeTrainingZones.Zone a=AttributeTrainingZones.all().get(i);
            for (int j=i+1; j<AttributeTrainingZones.all().size(); j++) {
                AttributeTrainingZones.Zone b=AttributeTrainingZones.all().get(j);
                float dx=a.x-b.x, dz=a.z-b.z;
                float min=a.radius+b.radius;
                assertTrue("Overlapping sites: "+a.id+" / "+b.id, dx*dx+dz*dz > min*min);
            }
        }
    }
}
