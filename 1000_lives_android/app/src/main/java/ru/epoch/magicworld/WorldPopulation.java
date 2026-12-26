package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Find three separate, walkable river or lake banks with local supplies. */
final class WorldPopulation {
    static ResidentSimulationCore create(List<WorldResourceNode> nodes, int seed) {
        ResidentSimulationCore core = new ResidentSimulationCore();
        Random random = new Random(seed);
        for (int region=0; region<3; region++) {
            float x=0, z=0, best=Float.MAX_VALUE;
            for (int i=0;i<1200;i++) {
                float px=random.nextInt(601)-300, pz=random.nextInt(601)-300;
                if (region==0 ? pz>-110 : region==1 ? pz<60 || px>-65 : pz<60 || px<65) continue;
                float water=MapGeography.distanceToWater(px,pz);
                if (water<4 || water>22 || !WorldPathfinder.hasDirectPath(px-1,pz,px+1,pz,false)) continue;
                if (MapGeography.isWater(px,pz) || MapGeography.riftDepthAt(px,pz)>0) continue;
                float food=100, wood=100, stone=100;
                for (WorldResourceNode n:nodes) {

                    float d=distance(px,pz,n);
                    switch (n.type()) {
                        case FOOD: food=Math.min(food,d); break;
                        case WOOD: wood=Math.min(wood,d); break;
                        case STONE: stone=Math.min(stone,d); break;
                        default: break;
                    }
                }
                float score=food+wood+stone*.5f+water;
                if (score<best) { best=score; x=px; z=pz; }
            }
            if (best==Float.MAX_VALUE) throw new IllegalStateException("Нет доступного берега");
            core.addCommunity(x,z,nodes,region);
            for (int i=0;i<2;i++) {
                long id=region*2+i+1;
                ResidentProfile person=new ResidentProfile(id, i==0 ? ResidentProfile.Sex.MALE :
                    ResidentProfile.Sex.FEMALE, (20+random.nextInt(6))*365.25f,
                    ResidentProfile.Profession.NONE,x+(i==0?-1:1),z,random.nextLong());
                person.setPartnerId(region*2+2-i);
                core.addResident(person);
            }
            core.bondFounders(region*2+1);
        }
        return core;
    }

    static void link(ResidentSimulationCore core, float x,float z,List<WorldResourceNode> nodes,int region) {
        ArrayList<WorldResourceNode> near=new ArrayList<>();
        for (WorldResourceNode n:nodes)
            if (distance(x,z,n)<60 && WorldPathfinder.isWalkable(n.x(),n.z(),false)) near.add(n);
        java.util.Collections.sort(near,(a,b)->Float.compare(distance(x,z,a),distance(x,z,b)));
        int[] counts=new int[WorldResourceNode.Type.values().length];
        for (WorldResourceNode n:near) {
            if (counts[n.type().ordinal()]>=6 || !WorldPathfinder.hasDirectPath(x,z,n.x(),n.z(),false)) continue;
            counts[n.type().ordinal()]++;
            core.addResource(n);
        }
        float nearest=Float.MAX_VALUE, bx=x, bz=z;
        for (int dx=-24;dx<=24;dx+=2) for (int dz=-24;dz<=24;dz+=2) {
            float d=MapGeography.distanceToWater(x+dx,z+dz);
            if (d>=1 && d<nearest && WorldPathfinder.hasDirectPath(x,z,x+dx,z+dz,false)) {
                nearest=d; bx=x+dx; bz=z+dz;
            }
        }
        core.addResource(new WorldResourceNode(region+1,WorldResourceNode.Type.WATER,bx,bz,100,1f));
    }

    private static float distance(float x,float z, WorldResourceNode n) {
        float dx=n.x()-x, dz=n.z()-z;
        return (float)Math.sqrt(dx*dx+dz*dz);
    }
}
