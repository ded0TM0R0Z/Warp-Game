package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PopulationModuleTest {
    private List<WorldResourceNode> nodes() {
        List<WorldResourceNode> nodes=new ArrayList<>();
        for(int x=-300;x<=300;x+=22) for(int z=-300;z<=300;z+=22) {
            WorldResourceNode.Type type=WorldResourceNode.Type.values()[nodes.size()%3+2];
            nodes.add(new WorldResourceNode(10_000_000+nodes.size(),type,x,z,5));
        }
        return nodes;
    }

    @Test public void threeFounderPairsPersistAfterBirthAndReload() throws Exception {
        for(int seed:new int[]{MapGeography.SEED,17,1234}) {
            List<WorldResourceNode> nodes=nodes();
            ResidentSimulationCore world=WorldPopulation.create(nodes,seed);
            List<ResidentProfile> people=world.residents();
            assertEquals(6,people.size());
            for(int i=0;i<6;i++) {
                ResidentProfile r=people.get(i);
                assertEquals(ResidentProfile.Profession.NONE,r.profession());
                assertEquals(people.get(i^1).id(),r.partnerId());
                assertFalse(MapGeography.isWater(r.x(),r.z()));
                for(int j=0;j<i-1;j++) if(i/2!=j/2)
                    assertTrue(Math.hypot(r.x()-people.get(j).x(),r.z()-people.get(j).z())>100);
            }
            nodes.get(0).restoreState(0,0);
            world.advance(10);
            ResidentSimulationCore restored=WorldPopulation.create(nodes,seed);
            restored.restore(new JSONObject(world.snapshot().toString()));
            assertEquals(people.get(0).name(),restored.residents().get(0).name());
            assertEquals(people.get(0).x(),restored.residents().get(0).x(),.001);
            for (int j=0;j<6;j++) restored.advance(10);
            assertEquals(9,restored.population());
            ResidentProfile child=restored.residents().get(6);
            assertTrue(child.hasParents());
            assertTrue(ResidentSimulationCore.closeKin(child,people.get((int)child.motherId()-1)));
        }
    }

    @Test public void resourceCollisionIsDisabledUntilRegrowth() {
        FirstPersonCollisionWorld c=new FirstPersonCollisionWorld();
        c.addStaticCircle(3,4,1);
        WorldResourceNode wood=new WorldResourceNode(1,WorldResourceNode.Type.WOOD,3,4,4);
        c.bindLastStatic(wood);
        assertFalse(c.canOccupy(3,4));
        assertTrue(wood.reserve(15));
        wood.harvest(15,4);
        wood.regrow(599);
        assertTrue(c.canOccupy(3,4));
        wood.regrow(1);
        assertFalse(c.canOccupy(3,4));
    }

    @Test public void huntingPaysOnlyOnceForASingleTarget() {
        WildlifeSimulation w=new WildlifeSimulation(12);
        float x=w.x(0),z=w.z(0);
        assertEquals(0,w.strike(x,z,0,.1f,5));
        assertTrue(w.strike(x,z,0,.1f,100)>0);
        assertEquals(-1,w.strike(x,z,0,.1f,100));
    }

    @Test public void wildlifeReloadDoesNotResurrectDeadAnimals() throws Exception {
        WildlifeSimulation first=new WildlifeSimulation(12);
        long id=first.id(0);
        first.killByPredator(id,first.predatorId(0));
        WildlifeSimulation second=new WildlifeSimulation(12);
        second.restore(new JSONObject(first.snapshot().toString()));
        assertFalse(second.isPreyAlive(id));
        assertEquals(first.predatorCount(),second.predatorCount());
        second.update(0); second.update(200);
        assertFalse(second.isPreyAlive(id));
    }
}
