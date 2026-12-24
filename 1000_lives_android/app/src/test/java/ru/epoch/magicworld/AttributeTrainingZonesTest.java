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

    @Test public void zonesAreDeterministicAndRewardIsBounded() {
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            assertSame(zone, AttributeTrainingZones.at(zone.x, zone.z));
            int reward = AttributeTrainingZones.reward(zone);
            assertTrue(reward >= 1);
            assertTrue(reward <= 11);
        }
    }

    @Test public void trainingDoesNotApplyOutsideTheSite() {
        AttributeTrainingZones.Zone zone = AttributeTrainingZones.all().get(0);
        assertFalse(zone.contains(zone.x + zone.radius + 1f, zone.z));
        assertNull(AttributeTrainingZones.at(zone.x + zone.radius + 1f, zone.z));
    }

    @Test public void sitesAreSeparatedEnoughToAvoidAmbiguousOverlap() {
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
