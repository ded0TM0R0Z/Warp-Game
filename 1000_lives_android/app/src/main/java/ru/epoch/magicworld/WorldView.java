package ru.epoch.magicworld;

import android.content.Context;
import android.content.SharedPreferences;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.view.MotionEvent;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Random;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class WorldView extends GLSurfaceView implements GLSurfaceView.Renderer {
    public interface Listener {
        void onWorldChanged(long day, int population, String event, String selected);
    }

    public interface InventoryCallback {
        void onInventoryReady(String[] residentLabels, int[] residentIds, String resourceSummary);
    }

    public interface ResidentProfileCallback {
        void onProfileReady(String heading, String[] characteristics, String[] inventorySlots);
    }

    private static final int[] RACE_COLORS = {
        0xff426b91, 0xff3f845e, 0xff8a6b45,
        0xff914a3c, 0xff94703c, 0xff7662a7
    };
    private static final int[] SKIN_COLORS = {
        0xffd8ad88, 0xffb98a68, 0xff9b765b,
        0xff8c654d, 0xffd0a47a, 0xffc5b5d8
    };
    private static final int[] HAIR_COLORS = {
        0xff392b25, 0xff60442f, 0xffc1a06c,
        0xff282522, 0xff754b32, 0xffd4d0e8
    };
    private static final float MAP_HALF_X = 256f;
    private static final float MAP_HALF_Z = 144f;
    private static final float MAX_POPULATION = 1000f;
    private static final String[] RACES = {
        "Люди", "Эльфы", "Дворфы", "Орки", "Зверолюды", "Духи"
    };
    private static final String[] JOBS = {
        "Собиратель", "Охотник", "Следопыт", "Ремесленник", "Хранитель", "Маг", "Лесоруб"
    };

    private final SharedPreferences prefs;
    private final Random random = new Random(71231L);
    private final ArrayList<Agent> agents = new ArrayList<>();
    private final ArrayList<Agent>[][] agentGrid = new ArrayList[64][64];
    private final ArrayList<Obstacle>[][] obstacleGrid = new ArrayList[64][64];
    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] viewProjection = new float[16];
    private final float[] inverseViewProjection = new float[16];
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] nearPoint = new float[4];
    private final float[] farPoint = new float[4];
    private final float[] tempPoint = new float[4];
    private final float[] selectionClip = new float[4];

    private Mesh cube;
    private Mesh sphere;
    private Mesh cone;
    private Mesh cylinder;
    private Mesh ring;
    private Mesh ground;
    private Mesh riverWater;
    private Mesh shoreMesh;
    private Mesh waterMesh;
    private Mesh grassMesh;
    private Mesh trailMesh;
    private FloatBuffer batchVertices;
    private FloatBuffer batchColors;
    private int batchVertexCount;
    private static final int MAX_BATCH_VERTICES = 250000;
    private final ArrayList<StaticBatch> staticBatches = new ArrayList<>();
    private boolean buildingStaticScene;
    private boolean staticSceneDirty = true;
    private final int[] treeVisualStage = new int[1500];
    private boolean legacyMapCoordinates;

    private int program;
    private int positionLocation;
    private int matrixLocation;
    private int colorLocation;
    private int colorAttributeLocation;
    private int vertexColorFlagLocation;
    private int width;
    private int height;

    private volatile Listener listener;
    private volatile boolean paused = false;
    private volatile int speed = 1;
    private long day = 1L;
    private int population = 100;
    private volatile int selected = -1;
    private float dayProgress = 0f;
    private float cameraX = 0f;
    private float cameraZ = 0f;
    private float cameraYaw = 0f;
    private float cameraPitch = 0.82f;
    private float cameraDistance = 176f;
    private float downX, downY, lastX, lastY;
    private float pinchDistance = 0f;
    private float twoFingerAngle = 0f;
    private boolean touchMoved = false;
    private long lastFrameNs = 0L;
    private float simulationAccumulator = 0f;
    private long lastNotifyNs = 0L;
    private String eventText = "Сто жителей начинают жизнь в нетронутом мире.";
    private int nextAgentId = 100;
    private final float[][] treeData = new float[1500][5];
    private final int[] treeReservations = new int[1500];
    private final float[][] rockData = new float[800][3];
    private final float[][] hillData = new float[96][3];
    private final float[][] groundPatchData = new float[360][4];
    private final ResourceNode[] foodNodes = new ResourceNode[600];
    private final ResourceNode[] oreNodes = new ResourceNode[260];
    private final int[] foodReservations = new int[600];
    private final int[] oreReservations = new int[260];
    private final float[] waterSpotX = new float[180];
    private final float[] waterSpotZ = new float[180];
    private final boolean[] waterSpotValid = new boolean[180];
    private final int[] waterReservations = new int[180];
    private boolean obstacleGridDirty = false;
    private int placedTreeCount;
    private int placedRockCount;

    public WorldView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("1000_lives_world", Context.MODE_PRIVATE);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        for (int x = 0; x < agentGrid.length; x++) {
            for (int z = 0; z < agentGrid[x].length; z++) {
                agentGrid[x][z] = new ArrayList<>();
                obstacleGrid[x][z] = new ArrayList<>();
            }
        }
        loadWorld();
        createEnvironment();
        buildObstacleGrid();
        buildWaterSpots();
        createAgents();
        createResources();
    }

    public void setListener(Listener value) {
        listener = value;
        notifyListener();
    }

    public boolean isPaused() { return paused; }
    public int getSpeed() { return speed; }
    public int getSelectedResidentId() { return selected; }

    public void togglePause() {
        paused = !paused;
        notifyListener();
    }

    public void zoomIn() {
        cameraDistance = Math.max(42f, cameraDistance * 0.84f);
        requestRender();
    }

    public void zoomOut() {
        cameraDistance = Math.min(420f, cameraDistance * 1.19f);
        requestRender();
    }

    public int getZoomPercent() {
        return Math.max(40, Math.min(400, Math.round(17600f / Math.max(42f, cameraDistance))));
    }

    public void cycleSpeed() {
        speed = speed % 4 + 1;
        notifyListener();
    }

    public void saveWorld() {
        StringBuilder agentData = new StringBuilder();
        for (Agent a : agents) {
            if (agentData.length() > 0) agentData.append('|');
            int jobIndex = 0;
            for (int j = 0; j < JOBS.length; j++) if (JOBS[j].equals(a.job)) jobIndex = j;
            agentData.append(a.id).append(',').append(a.x).append(',').append(a.z).append(',')
                .append(a.race).append(',').append(a.age).append(',').append(jobIndex).append(',')
                .append(a.skin).append(',').append(a.hair).append(',').append(a.stature).append(',')
                .append(a.build).append(',').append(a.female ? 1 : 0).append(',')
                .append(a.hunger).append(',').append(a.thirst).append(',').append(a.fatigue).append(',')
                .append(a.health).append(',').append(a.food).append(',').append(a.ore).append(',').append(a.socialNeed)
                .append(',').append(a.homeX).append(',').append(a.homeZ).append(',')
                .append(a.failedNode).append(',').append(a.failedNodeTimer).append(',')
                .append(a.failedTargetX).append(',').append(a.failedTargetZ).append(',')
                .append(a.failedTargetTimer).append(',').append(a.wood).append(',')
                .append(a.strength).append(',').append(a.intelligence).append(',')
                .append(a.magic).append(',').append(a.wisdom).append(',')
                .append(a.dexterity).append(',').append(a.endurance).append(',')
                .append(a.charisma);
        }
        StringBuilder foodData = new StringBuilder();
        for (ResourceNode node : foodNodes) if (node != null) {
            if (foodData.length() > 0) foodData.append(',');
            foodData.append(node.amount);
        }
        StringBuilder oreData = new StringBuilder();
        for (ResourceNode node : oreNodes) if (node != null) {
            if (oreData.length() > 0) oreData.append(',');
            oreData.append(node.amount);
        }
        StringBuilder treeAmounts = new StringBuilder();
        for (float[] tree : treeData) {
            if (treeAmounts.length() > 0) treeAmounts.append(',');
            treeAmounts.append(tree[4]);
        }

        prefs.edit().putInt("worldVersion", 7).putLong("day", day)
            .putInt("population", agents.size()).putInt("nextAgentId", nextAgentId)
            .putString("agents", agentData.toString()).putString("foodNodes", foodData.toString())
            .putString("oreNodes", oreData.toString()).putString("treeAmounts", treeAmounts.toString())
            .putFloat("cameraX", cameraX).putFloat("cameraZ", cameraZ)
            .putFloat("cameraYaw", cameraYaw).putFloat("cameraDistance", cameraDistance).apply();
    }

    private void loadWorld() {
 int savedVersion=prefs.getInt("worldVersion",0);
 legacyMapCoordinates=savedVersion<7;
 nextAgentId=Math.max(100,prefs.getInt("nextAgentId",100));
 cameraX=prefs.getFloat("cameraX",0f);
 cameraZ=prefs.getFloat("cameraZ",0f);
 cameraYaw=prefs.getFloat("cameraYaw",0f);
 cameraDistance=Math.max(42f,Math.min(420f,prefs.getFloat("cameraDistance",176f)));
 if(legacyMapCoordinates){if(savedVersion==0){cameraX=WorldMapLayout.worldXFromPixel(480f);cameraZ=WorldMapLayout.worldZFromPixel(450f);}else{cameraZ*=0.5625f;}cameraDistance=176f;}
 if(savedVersion<4){
  day=1L;population=100;
  prefs.edit().putInt("worldVersion",4).putLong("day",day).putInt("population",population).apply();
 }else{
  day=Math.max(1L,prefs.getLong("day",1L));
  population=Math.max(1,prefs.getInt("population",100));
 }
}

    private void createAgents() {
 agents.clear();
 String saved=prefs.getString("agents","");
 if(!saved.isEmpty()){
  try{
   for(String row:saved.split("\\|")){
    String[] v=row.split(",");
    if(v.length<17)continue;
    int id=Integer.parseInt(v[0]);
    int race=Math.max(0,Math.min(RACES.length-1,Integer.parseInt(v[3])));
    int age=Math.max(0,Integer.parseInt(v[4]));
    int jobIndex=Math.max(0,Math.min(JOBS.length-1,Integer.parseInt(v[5])));
    Agent a=new Agent(id,Float.parseFloat(v[1]),Float.parseFloat(v[2]),race,age,JOBS[jobIndex],
      Integer.parseInt(v[6]),Integer.parseInt(v[7]),Float.parseFloat(v[8]),Float.parseFloat(v[9]));
    a.female="1".equals(v[10]);a.hunger=Float.parseFloat(v[11]);a.thirst=Float.parseFloat(v[12]);
    a.fatigue=Float.parseFloat(v[13]);a.health=Float.parseFloat(v[14]);
    a.food=Float.parseFloat(v[15]);a.ore=Float.parseFloat(v[16]);
    a.socialNeed=v.length>17?Float.parseFloat(v[17]):35f;
    a.homeX=v.length>18?Float.parseFloat(v[18]):a.x;
    a.homeZ=v.length>19?Float.parseFloat(v[19]):a.z;
    a.failedNode=v.length>20?Integer.parseInt(v[20]):-1;
    a.failedNodeTimer=v.length>21?Math.max(0f,Float.parseFloat(v[21])):0f;
    a.failedTargetX=v.length>22?Float.parseFloat(v[22]):a.x;
    a.failedTargetZ=v.length>23?Float.parseFloat(v[23]):a.z;
    a.failedTargetTimer=v.length>24?Math.max(0f,Float.parseFloat(v[24])):0f;
    a.wood=v.length>25?Math.max(0f,Float.parseFloat(v[25])):0f;
    if(v.length>32){
     a.strength=Float.parseFloat(v[26]);a.intelligence=Float.parseFloat(v[27]);
     a.magic=Float.parseFloat(v[28]);a.wisdom=Float.parseFloat(v[29]);
     a.dexterity=Float.parseFloat(v[30]);a.endurance=Float.parseFloat(v[31]);a.charisma=Float.parseFloat(v[32]);
    }
    if(legacyMapCoordinates){a.z*=0.5625f;a.homeZ*=0.5625f;a.failedTargetZ*=0.5625f;}
    a.z=Math.max(-MAP_HALF_Z+2f,Math.min(MAP_HALF_Z-2f,a.z));
    a.homeZ=Math.max(-MAP_HALF_Z+2f,Math.min(MAP_HALF_Z-2f,a.homeZ));
    chooseTarget(a);agents.add(a);nextAgentId=Math.max(nextAgentId,id+1);
   }
  }catch(RuntimeException invalidSave){agents.clear();}
 }
 if(!agents.isEmpty()){population=agents.size();return;}
 Random spawnRandom=new Random(71231L);
 float spawnCenterX=WorldMapLayout.worldXFromPixel(480f);
 float spawnCenterZ=WorldMapLayout.worldZFromPixel(450f);
 for(int i=0;i<100;i++){
  float x,z;int attempts=0;
  do{
   float angle=spawnRandom.nextFloat()*(float)(Math.PI*2.0);
   float radius=(float)Math.sqrt(spawnRandom.nextFloat())*30f;
   x=spawnCenterX+(float)Math.cos(angle)*radius;
   z=spawnCenterZ+(float)Math.sin(angle)*radius;
   attempts++;
  }while((!isWalkablePoint(x,z)||nearTree(x,z,2.4f)||nearRock(x,z,rockData.length,1.8f))&&attempts<140);
  int race=spawnRandom.nextInt(RACES.length),age=16+spawnRandom.nextInt(50);
  String job=JOBS[spawnRandom.nextInt(JOBS.length)];
  Agent agent=new Agent(i,x,z,race,age,job,SKIN_COLORS[race],HAIR_COLORS[spawnRandom.nextInt(HAIR_COLORS.length)],
   0.88f+spawnRandom.nextFloat()*0.24f,0.85f+spawnRandom.nextFloat()*0.35f);
  agent.female=spawnRandom.nextBoolean();
  agent.hunger=12f+spawnRandom.nextFloat()*24f;agent.thirst=10f+spawnRandom.nextFloat()*25f;
  agent.fatigue=5f+spawnRandom.nextFloat()*22f;agent.socialNeed=18f+spawnRandom.nextFloat()*42f;
  agent.homeX=x;agent.homeZ=z;chooseTarget(agent);agents.add(agent);
 }
 nextAgentId=100;population=agents.size();
}

    private void createEnvironment() {
        Random r = new Random(44221L);
        placedTreeCount = 0;
        placedRockCount = 0;
        for (int i = 0; i < treeData.length; i++) {
            treeData[i][0] = 0f;
            treeData[i][1] = 0f;
            treeData[i][2] = 0f;
            treeData[i][3] = 0f;
            treeData[i][4] = 0f;
            if (i >= 420) continue;
            float x = 0f, z = 0f;
            boolean found = false;
            for (int tries = 0; tries < 2600 && !found; tries++) {
                float px = r.nextFloat() * WorldMapLayout.PIXEL_WIDTH;
                float py = r.nextFloat() * WorldMapLayout.PIXEL_HEIGHT;
                x = WorldMapLayout.worldXFromPixel(px);
                z = WorldMapLayout.worldZFromPixel(py);
                if (!WorldMapLayout.isForestWorld(x, z) || WorldMapLayout.isWaterWorld(x, z)
                    || WorldMapLayout.isMountainWorld(x, z) || nearTree(x, z, 2.75f)) continue;
                found = true;
            }
            if (!found) continue;
            treeData[i][0] = x;
            treeData[i][1] = z;
            treeData[i][2] = 0.94f + r.nextFloat() * 0.62f;
            treeData[i][3] = 9f + r.nextFloat() * 11f;
            treeData[i][4] = treeData[i][3];
            placedTreeCount = i + 1;
        }

        String savedTrees = prefs.getString("treeAmounts", "");
        if (!savedTrees.isEmpty() && !legacyMapCoordinates) {
            String[] amounts = savedTrees.split(",");
            for (int i = 0; i < treeData.length && i < amounts.length; i++) {
                if (treeData[i][3] <= 0f) continue;
                try { treeData[i][4] = Math.max(0f, Math.min(treeData[i][3], Float.parseFloat(amounts[i]))); }
                catch (NumberFormatException ignored) { }
            }
        }

        for (int i = 0; i < rockData.length; i++) {
            rockData[i][0] = 0f;
            rockData[i][1] = 0f;
            rockData[i][2] = 0f;
            if (i >= 260) continue;
            float x = 0f, z = 0f;
            boolean found = false;
            for (int tries = 0; tries < 1800 && !found; tries++) {
                float px = r.nextFloat() * WorldMapLayout.PIXEL_WIDTH;
                float py = r.nextFloat() * WorldMapLayout.PIXEL_HEIGHT;
                x = WorldMapLayout.worldXFromPixel(px);
                z = WorldMapLayout.worldZFromPixel(py);
                if (!WorldMapLayout.isMountainWorld(x, z) || WorldMapLayout.isWaterWorld(x, z)
                    || nearRock(x, z, i, 2.8f)) continue;
                found = true;
            }
            if (found) {
                rockData[i][0] = x;
                rockData[i][1] = z;
                rockData[i][2] = 0.48f + r.nextFloat() * 1.12f;
                placedRockCount = i + 1;
            }
        }

        for (float[] h : hillData) { h[0] = 0f; h[1] = 0f; h[2] = 0f; }
        for (float[] p : groundPatchData) { p[0] = 0f; p[1] = 0f; p[2] = 0f; p[3] = 0f; }

        int patchCount = 0;
        for (int attempts = 0; attempts < 11000 && patchCount < groundPatchData.length; attempts++) {
            float px = r.nextFloat() * WorldMapLayout.PIXEL_WIDTH;
            float py = r.nextFloat() * WorldMapLayout.PIXEL_HEIGHT;
            float x = WorldMapLayout.worldXFromPixel(px);
            float z = WorldMapLayout.worldZFromPixel(py);
            if (!WorldMapLayout.withinWorld(x, z) || WorldMapLayout.isWaterWorld(x, z)) continue;
            BiomeMap.Biome biome = WorldMapLayout.biomeAtWorld(x, z);
            if (WorldMapLayout.isForestWorld(x, z) && nearTree(x, z, 1.35f)) continue;
            if (nearRock(x, z, placedRockCount, 1.0f)) continue;

            int type;
            if (biome == BiomeMap.Biome.FOREST) {
                int roll = r.nextInt(10);
                type = roll < 5 ? 0 : roll < 8 ? 3 : 4;
            } else if (biome == BiomeMap.Biome.MOUNTAINS) {
                type = r.nextInt(4) == 0 ? 1 : 2;
            } else if (biome == BiomeMap.Biome.SWAMP) {
                int roll = r.nextInt(10);
                type = roll < 4 ? 0 : roll < 8 ? 1 : 2;
            } else if (biome == BiomeMap.Biome.RIVERBANK) {
                type = r.nextBoolean() ? 1 : 2;
            } else {
                int roll = r.nextInt(10);
                type = roll < 5 ? 1 : roll < 8 ? 0 : 2;
            }
            groundPatchData[patchCount][0] = x;
            groundPatchData[patchCount][1] = z;
            groundPatchData[patchCount][2] = 0.72f + r.nextFloat() * 0.72f;
            groundPatchData[patchCount][3] = type;
            patchCount++;
        }
    }

    private boolean nearTree(float x, float z, float distance) {
        float limit = distance * distance;
        for (int i = 0; i < placedTreeCount; i++) {
            float[] t = treeData[i];
            if (t[3] <= 0f || t[4] < 0.8f) continue;
            float dx = t[0] - x, dz = t[1] - z;
            if (dx * dx + dz * dz < limit) return true;
        }
        return false;
    }

    private void buildObstacleGrid() {
 for(int x=0;x<obstacleGrid.length;x++)for(int z=0;z<obstacleGrid[x].length;z++)obstacleGrid[x][z].clear();
 for(float[] t:treeData)if(t[3]>0f&&t[4]>=0.8f)addObstacle(t[0],t[1],0.34f);
 for(float[] r:rockData)if(r[2]>0f)addObstacle(r[0],r[1],0.82f);
}

    private void addObstacle(float x, float z, float radius) {
        obstacleGrid[gridX(x)][gridZ(z)].add(new Obstacle(x, z, radius));
    }

    private boolean nearRock(float x, float z, int count, float distance) {
        float limit = distance * distance;
        int end = Math.min(Math.min(count, rockData.length), placedRockCount);
        for (int i = 0; i < end; i++) {
            if (rockData[i][2] <= 0f) continue;
            float dx = rockData[i][0] - x, dz = rockData[i][1] - z;
            if (dx * dx + dz * dz < limit) return true;
        }
        return false;
    }

    private boolean nearFood(float x,float z,int count,float distance) {
 float limit=distance*distance;
 for(int i=0;i<count;i++){ResourceNode n=foodNodes[i];if(n==null||n.maxAmount<=0f)continue;float dx=n.x-x,dz=n.z-z;if(dx*dx+dz*dz<limit)return true;}
 return false;
}

    private boolean nearOre(float x,float z,int count,float distance) {
 float limit=distance*distance;
 for(int i=0;i<count;i++){ResourceNode n=oreNodes[i];if(n==null||n.maxAmount<=0f)continue;float dx=n.x-x,dz=n.z-z;if(dx*dx+dz*dz<limit)return true;}
 return false;
}

    private void createResources() {
 Random r=new Random(83921L);
 String savedFood=prefs.getString("foodNodes","");
 String[] foodAmounts=savedFood.isEmpty()?new String[0]:savedFood.split(",");
 for(int i=0;i<foodNodes.length;i++){
  if(i>=150){foodNodes[i]=new ResourceNode(0f,0f,0f,0f);continue;}
  float x=0f,z=0f;boolean found=false;
  for(int tries=0;tries<1000&&!found;tries++){
   float px=r.nextFloat()*WorldMapLayout.PIXEL_WIDTH,py=r.nextFloat()*WorldMapLayout.PIXEL_HEIGHT;
   x=WorldMapLayout.worldXFromPixel(px);z=WorldMapLayout.worldZFromPixel(py);
   if(!WorldMapLayout.isBerryFieldWorld(x,z)||WorldMapLayout.isWaterWorld(x,z))continue;
   if(nearTree(x,z,2f)||nearRock(x,z,rockData.length,1.6f)||nearFood(x,z,i,3.2f))continue;
   found=true;
  }
  ResourceNode node=new ResourceNode(x,z,12f+r.nextFloat()*9f,0.18f);
  if(!found)node.amount=0f;
  if(found&&i<foodAmounts.length&&!legacyMapCoordinates){
   try{node.amount=Math.max(0f,Math.min(node.maxAmount,Float.parseFloat(foodAmounts[i])));}
   catch(NumberFormatException ignored){}
  }
  foodNodes[i]=node;
 }
 String savedOre=prefs.getString("oreNodes","");
 String[] oreAmounts=savedOre.isEmpty()?new String[0]:savedOre.split(",");
 for(int i=0;i<oreNodes.length;i++){
  if(i>=70){oreNodes[i]=new ResourceNode(0f,0f,0f,0f);continue;}
  float x=0f,z=0f;boolean found=false;
  for(int tries=0;tries<1200&&!found;tries++){
   float px=r.nextFloat()*WorldMapLayout.PIXEL_WIDTH,py=r.nextFloat()*WorldMapLayout.PIXEL_HEIGHT;
   x=WorldMapLayout.worldXFromPixel(px);z=WorldMapLayout.worldZFromPixel(py);
   if(!WorldMapLayout.isMountainWorld(x,z)||WorldMapLayout.isWaterWorld(x,z))continue;
   if(nearTree(x,z,2.2f)||nearRock(x,z,rockData.length,1.6f)||nearOre(x,z,i,3.6f))continue;
   found=true;
  }
  ResourceNode node=new ResourceNode(x,z,18f+r.nextFloat()*18f,0.02f);
  if(!found)node.amount=0f;
  if(found&&i<oreAmounts.length&&!legacyMapCoordinates){
   try{node.amount=Math.max(0f,Math.min(node.maxAmount,Float.parseFloat(oreAmounts[i])));}
   catch(NumberFormatException ignored){}
  }
  oreNodes[i]=node;
 }
}

    private float riverCenterZ(float x) {
        return 0.17f * x + 5.1f * (float)Math.sin(x * 0.034f) + 2.2f * (float)Math.sin(x * 0.091f + 0.7f);
    }

    private BiomeMap.Biome biomeAt(float x,float z){return WorldMapLayout.biomeAtWorld(x,z);}

    private float latticeNoise(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        n ^= n >>> 16;
        return ((n & 0x7fffffff) / 1073741823.5f) - 1f;
    }

    private float valueNoise(float x, float z) {
        int ix = (int)Math.floor(x);
        int iz = (int)Math.floor(z);
        float fx = x - ix;
        float fz = z - iz;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a = latticeNoise(ix, iz);
        float b = latticeNoise(ix + 1, iz);
        float c = latticeNoise(ix, iz + 1);
        float d = latticeNoise(ix + 1, iz + 1);
        float top = a + (b - a) * fx;
        float bottom = c + (d - c) * fx;
        return top + (bottom - top) * fz;
    }

    private float terrainHeight(float x,float z){return WorldMapLayout.terrainHeight(x,z);}

    private float[] terrainColor(float x, float z, float height, float riverDistance) {
        BiomeMap.Biome biome = biomeAt(x, z);
        float r, g, b;
        switch (biome) {
            case MOUNTAINS:
                if (height > 22f) { r = 0.72f; g = 0.73f; b = 0.70f; }
                else if (height > 11f) { r = 0.49f; g = 0.49f; b = 0.45f; }
                else { r = 0.43f; g = 0.42f; b = 0.37f; }
                break;
            case FOREST: r = 0.29f; g = 0.43f; b = 0.27f; break;
            case SWAMP: r = 0.32f; g = 0.42f; b = 0.31f; break;
            case RIVERBANK: r = 0.67f; g = 0.59f; b = 0.42f; break;
            default: r = 0.43f; g = 0.56f; b = 0.32f; break;
        }
        float broadNoise = (float)Math.sin(x * 0.14f + z * 0.11f)
            * (float)Math.cos(z * 0.13f - x * 0.075f);
        float fineNoise = (float)Math.sin(x * 0.39f - z * 0.27f);
        float shade = 0.99f + broadNoise * 0.025f + fineNoise * 0.008f
            - Math.max(0f, height) * 0.0014f;
        float slopeX = WorldMapLayout.terrainHeight(x + 2f, z) - WorldMapLayout.terrainHeight(x - 2f, z);
        float slopeZ = WorldMapLayout.terrainHeight(x, z + 2f) - WorldMapLayout.terrainHeight(x, z - 2f);
        shade += -slopeX * 0.008f + slopeZ * 0.007f;
        shade = Math.max(0.84f, Math.min(1.12f, shade));
        if (biome == BiomeMap.Biome.MOUNTAINS && height > 22f) {
            float cap = Math.min(0.16f, (height - 22f) * 0.016f);
            r = Math.min(1f, r + cap);
            g = Math.min(1f, g + cap);
            b = Math.min(1f, b + cap);
        }
        return new float[] {
            Math.max(0f, Math.min(1f, r * shade)),
            Math.max(0f, Math.min(1f, g * shade)),
            Math.max(0f, Math.min(1f, b * shade)), 1f
        };
    }

    private void setTravelDecisionWindow(Agent a) {
        float dx = a.targetX - a.x;
        float dz = a.targetZ - a.z;
        float distance = (float)Math.sqrt(dx * dx + dz * dz);
        float speed = (0.82f + (a.race % 3) * 0.07f) * (1f - a.fatigue * 0.0018f);
        a.aiTimer = ResidentAI.travelDecisionTime(distance, speed);
    }

    private void chooseTarget(Agent a) {
 float tx=a.homeX,tz=a.homeZ;boolean found=false;
 for(int k=0;k<32;k++){
  float angle=random.nextFloat()*(float)(Math.PI*2.0),distance=7f+random.nextFloat()*24f;
  float x=Math.max(-MAP_HALF_X+5f,Math.min(MAP_HALF_X-5f,a.homeX+(float)Math.cos(angle)*distance));
  float z=Math.max(-MAP_HALF_Z+5f,Math.min(MAP_HALF_Z-5f,a.homeZ+(float)Math.sin(angle)*distance));
  if(isWalkablePoint(x,z)){tx=x;tz=z;found=true;break;}
 }
 a.targetX=found?tx:a.homeX;a.targetZ=found?tz:a.homeZ;a.targetNode=-1;a.state="Исследует";
 setTravelDecisionWindow(a);
}

    private boolean isWaterState(String state) {
        return "Идёт к воде".equals(state) || "Ищет воду".equals(state) || "Пьёт".equals(state);
    }

    private boolean isActionState(String state) {
        return "Пьёт".equals(state) || "Ест".equals(state) || "Собирает".equals(state)
            || "Добывает руду".equals(state) || "Рубит дерево".equals(state)
            || "Отдыхает".equals(state) || "Общается".equals(state)
            || "Ждёт общения".equals(state) || "Играет".equals(state) || "Медитирует".equals(state);
    }

    private void buildWaterSpots() {
 for(int i=0;i<waterSpotValid.length;i++)waterSpotValid[i]=false;
 WorldMapLayout.fillWaterSpots(waterSpotX,waterSpotZ,waterSpotValid);
 for(int i=0;i<waterSpotValid.length;i++)if(waterSpotValid[i])
  waterSpotValid[i]=isWalkablePoint(waterSpotX[i],waterSpotZ[i]);
}

    private void assignWaterTarget(Agent a) {
 releaseSocialReservation(a);releaseResourceReservation(a);releaseWaterReservation(a);
 float bestScore=Float.MAX_VALUE;int best=-1;
 for(int i=0;i<waterSpotX.length;i++){
  if(!waterSpotValid[i]||!landLineClear(a.x,a.z,waterSpotX[i],waterSpotZ[i]))continue;
  float dx=waterSpotX[i]-a.x,dz=waterSpotZ[i]-a.z,d2=dx*dx+dz*dz;
  if(d2>82f*82f)continue;
  int occupied=Math.max(0,waterReservations[i]-(a.waterSpot==i?1:0));
  float score=d2+occupied*1050f;
  if(a.failedTargetTimer>0f){float fx=a.failedTargetX-waterSpotX[i],fz=a.failedTargetZ-waterSpotZ[i];if(fx*fx+fz*fz<100f)score+=3200f;}
  if(score<bestScore){bestScore=score;best=i;}
 }
 a.waterSpot=best;if(best>=0)waterReservations[best]++;
 a.targetNode=-1;
 if(best>=0){a.targetX=waterSpotX[best];a.targetZ=waterSpotZ[best];a.state="Идёт к воде";setTravelDecisionWindow(a);}
 else{a.targetX=a.x;a.targetZ=a.z;a.state="Ищет воду";a.aiTimer=4.5f;}
}

    private boolean isWalkablePoint(float x,float z) {
 if(x < -MAP_HALF_X+2.5f||x>MAP_HALF_X-2.5f||z < -MAP_HALF_Z+2.5f||z>MAP_HALF_Z-2.5f||
    WorldMapLayout.isWaterWorld(x,z))return false;
 int cx=gridX(x),cz=gridZ(z);
 for(int gx=Math.max(0,cx-1);gx<=Math.min(obstacleGrid.length-1,cx+1);gx++)
  for(int gz=Math.max(0,cz-1);gz<=Math.min(obstacleGrid[0].length-1,cz+1);gz++)
   for(Obstacle o:obstacleGrid[gx][gz]){
    float dx=x-o.x,dz=z-o.z,clear=o.radius+0.72f;
    if(dx*dx+dz*dz<clear*clear)return false;
   }
 return true;
}

    private void chooseEscapeTarget(Agent a) {
        float bestScore = Float.MAX_VALUE;
        float bestX = a.x;
        float bestZ = a.z;
        boolean found = false;
        for (int i = 0; i < 18; i++) {
            float angle = (float)(Math.PI * 2.0) * (i / 18f) + random.nextFloat() * 0.18f;
            float radius = 8f + random.nextFloat() * 12f;
            float x = Math.max(-MAP_HALF_X + 4f, Math.min(MAP_HALF_X - 4f,
                a.x + (float)Math.cos(angle) * radius));
            float z = Math.max(-MAP_HALF_Z + 4f, Math.min(MAP_HALF_Z - 4f,
                a.z + (float)Math.sin(angle) * radius));
            if (!isWalkablePoint(x, z)) continue;
            float dx = x - a.x;
            float dz = z - a.z;
            float score = dx * dx + dz * dz;
            if (a.failedTargetTimer > 0f) {
                float fx = x - a.failedTargetX;
                float fz = z - a.failedTargetZ;
                score += 30f / (1f + fx * fx + fz * fz);
            }
            if (score < bestScore) {
                bestScore = score;
                bestX = x;
                bestZ = z;
                found = true;
            }
        }
        if (!found) {
            chooseTarget(a);
            return;
        }
        a.targetX = bestX;
        a.targetZ = bestZ;
        a.targetNode = -1;
        a.state = "Обходит препятствие";
        setTravelDecisionWindow(a);
    }

        private boolean landLineClear(float fromX,float fromZ,float toX,float toZ) {
        float dx=toX-fromX,dz=toZ-fromZ;
        float distance=(float)Math.sqrt(dx*dx+dz*dz);
        int steps=Math.max(1,(int)Math.ceil(distance/1.5f));
        for(int i=1;i<steps;i++) {
            float t=i/(float)steps;
            if(WorldMapLayout.isWaterWorld(fromX+dx*t,fromZ+dz*t)) return false;
        }
        return true;
    }

private int bestFoodNode(Agent a) {
 int best=-1;float bestScore=Float.MAX_VALUE;
 for(int i=0;i<foodNodes.length;i++){
  ResourceNode n=foodNodes[i];
  if(n==null||n.maxAmount<=0f||n.amount<0.7f||!isWalkablePoint(n.x,n.z)||!landLineClear(a.x,a.z,n.x,n.z))continue;
  if(a.failedNodeTimer>0f&&a.failedNode==i)continue;
  float dx=n.x-a.x,dz=n.z-a.z,dist=(float)Math.sqrt(dx*dx+dz*dz);
  float hx=n.x-a.homeX,hz=n.z-a.homeZ,homeDist=(float)Math.sqrt(hx*hx+hz*hz);
  if(!ResidentAI.withinLocalRange(dist,58f)||!ResidentAI.withinLocalRange(homeDist,72f))continue;
  int assigned=foodReservations[i];
  if(a.targetNode==i&&isFoodState(a.state))assigned=Math.max(0,assigned-1);
  boolean failed=false;
  if(a.failedTargetTimer>0f){float fx=n.x-a.failedTargetX,fz=n.z-a.failedTargetZ;failed=fx*fx+fz*fz<36f;}
  float score=ResidentAI.targetCost(dist,assigned,n.amount,a.diligence,failed);
  if(score<bestScore){bestScore=score;best=i;}
 }
 return best;
}

    private int bestOreNode(Agent a) {
 int best=-1;float bestScore=Float.MAX_VALUE;
 for(int i=0;i<oreNodes.length;i++){
  ResourceNode n=oreNodes[i];
  if(n==null||n.maxAmount<=0f||n.amount<1f||!isWalkablePoint(n.x,n.z)||!landLineClear(a.x,a.z,n.x,n.z))continue;
  if(a.failedNodeTimer>0f&&a.failedNode==i)continue;
  float dx=n.x-a.x,dz=n.z-a.z,dist=(float)Math.sqrt(dx*dx+dz*dz);
  float hx=n.x-a.homeX,hz=n.z-a.homeZ,homeDist=(float)Math.sqrt(hx*hx+hz*hz);
  if(!ResidentAI.withinLocalRange(dist,82f)||!ResidentAI.withinLocalRange(homeDist,100f))continue;
  int assigned=oreReservations[i];
  if(a.targetNode==i&&("Идёт к руде".equals(a.state)||"Добывает руду".equals(a.state)))assigned=Math.max(0,assigned-1);
  boolean failed=false;
  if(a.failedTargetTimer>0f){float fx=n.x-a.failedTargetX,fz=n.z-a.failedTargetZ;failed=fx*fx+fz*fz<36f;}
  float score=ResidentAI.targetCost(dist,assigned,n.amount,a.diligence,failed);
  if(score<bestScore){bestScore=score;best=i;}
 }
 return best;
}

    private int bestTreeIndex(Agent a) {
 int best=-1;float bestScore=Float.MAX_VALUE,bestX=a.x,bestZ=a.z;
 for(int i=0;i<treeData.length;i++){
  float[] t=treeData[i];
  if(t[3]<=0f||t[4]<0.8f)continue;
  float radius=1.18f+t[2]*0.02f;
  for(int side=0;side<8;side++){
   float angle=side*(float)(Math.PI*2.0/8.0);
   float x=t[0]+(float)Math.cos(angle)*radius,z=t[1]+(float)Math.sin(angle)*radius;
   if(!isWalkablePoint(x,z)||!landLineClear(a.x,a.z,x,z))continue;
   float dx=x-a.x,dz=z-a.z,dist=(float)Math.sqrt(dx*dx+dz*dz);
   float hx=x-a.homeX,hz=z-a.homeZ,homeDist=(float)Math.sqrt(hx*hx+hz*hz);
   if(!ResidentAI.withinLocalRange(dist,54f)||!ResidentAI.withinLocalRange(homeDist,68f))continue;
   float score=dist+treeReservations[i]*24f-Math.min(12f,t[4])*0.7f-a.diligence*5f;
   if(a.failedTargetTimer>0f){float fx=x-a.failedTargetX,fz=z-a.failedTargetZ;if(fx*fx+fz*fz<36f)score+=180f;}
   if(score<bestScore){bestScore=score;best=i;bestX=x;bestZ=z;}
  }
 }
 a.plannedTreeX=bestX;a.plannedTreeZ=bestZ;return best;
}

    private Agent findSocialPartner(Agent a) {
        Agent best = null;
        float bestScore = 22f * 22f;
        int cellX = gridX(a.x);
        int cellZ = gridZ(a.z);
        // 22 units fit inside a three-cell search radius; avoid scanning the whole population.
        for (int gx = Math.max(0, cellX - 3); gx <= Math.min(agentGrid.length - 1, cellX + 3); gx++) {
            for (int gz = Math.max(0, cellZ - 3); gz <= Math.min(agentGrid[0].length - 1, cellZ + 3); gz++) {
                for (Agent candidate : agentGrid[gx][gz]) {
                    if (candidate == a || isActionState(candidate.state) ||
                        candidate.socialPartnerId >= 0 || ((candidate.age < 12) != (a.age < 12))) continue;
                    float dx = candidate.x - a.x;
                    float dz = candidate.z - a.z;
                    float d2 = dx * dx + dz * dz;
                    if (d2 < bestScore && (candidate.socialNeed > 28f || candidate.state.startsWith("Исслед"))) {
                        best = candidate;
                        bestScore = d2;
                    }
                }
            }
        }
        return best;
    }

    private Agent findAgentById(int id) {
        if (id < 0) return null;
        for (Agent candidate : agents) if (candidate.id == id) return candidate;
        return null;
    }

    private void releaseSocialReservation(Agent a) {
        int partnerId = a.socialPartnerId;
        a.socialPartnerId = -1;
        Agent partner = findAgentById(partnerId);
        if (partner != null && partner.socialPartnerId == a.id) {
            partner.socialPartnerId = -1;
            if ("Ждёт общения".equals(partner.state)) {
                partner.state = "Исследует";
                partner.aiTimer = 0f;
            }
        }
    }

    private void releaseResourceReservation(Agent a) {
        int tree = a.targetTree;
        if (tree >= 0 && tree < treeReservations.length &&
            ("Идёт к дереву".equals(a.state) || "Рубит дерево".equals(a.state))) {
            treeReservations[tree] = ResidentAI.releaseReservation(treeReservations[tree]);
        }
        a.targetTree = -1;
        int node = a.targetNode;
        if (node >= 0) {
            if (node < foodReservations.length && isFoodState(a.state)) {
                foodReservations[node] = ResidentAI.releaseReservation(foodReservations[node]);
            } else if (node < oreReservations.length &&
                ("Идёт к руде".equals(a.state) || "Добывает руду".equals(a.state))) {
                oreReservations[node] = ResidentAI.releaseReservation(oreReservations[node]);
            }
        }
        a.targetNode = -1;
    }

    private void releaseWaterReservation(Agent a) {
        int spot = a.waterSpot;
        if (spot >= 0 && spot < waterReservations.length) {
            waterReservations[spot] = ResidentAI.releaseReservation(waterReservations[spot]);
        }
        a.waterSpot = -1;
    }

    private void chooseAgentGoal(Agent a) {
        a.hungerFallbackActive = false;
        releaseSocialReservation(a);
        releaseResourceReservation(a);
        releaseWaterReservation(a);
        int foodIndex = bestFoodNode(a);
        int oreIndex = bestOreNode(a);
        int treeIndex = "Лесоруб".equals(a.job) && a.wood < 16f ? bestTreeIndex(a) : -1;
        Agent partner = a.socialNeed >= 58f ? findSocialPartner(a) : null;
        ResidentAI.Goal goal = ResidentAI.chooseGoal(
            a.age, a.hunger, a.thirst, a.fatigue, a.socialNeed, a.food, a.ore, a.job,
            a.curiosity, a.sociability, a.diligence, a.courage,
            foodIndex >= 0, oreIndex >= 0, partner != null, treeIndex >= 0, a.wood
        );

        switch (goal) {
            case DRINK:
                assignWaterTarget(a);
                return;
            case EAT:
                a.food = Math.max(0f, a.food - 1f);
                a.hunger = Math.max(0f, a.hunger - 48f);
                a.targetNode = -1;
                a.targetX = a.x;
                a.targetZ = a.z;
                a.state = "Ест";
                a.actionTimer = 2f;
                return;
            case FIND_FOOD:
                if (foodIndex >= 0) {
                    a.targetNode = foodIndex;
                    foodReservations[foodIndex]++;
                    a.targetX = foodNodes[foodIndex].x;
                    a.targetZ = foodNodes[foodIndex].z;
                    a.state = "Идёт за пищей";
                    setTravelDecisionWindow(a);
                } else {
                    chooseTarget(a);
                    a.state = "Ищет пищу";
                }
                return;
            case REST:
                a.targetX = a.x;
                a.targetZ = a.z;
                a.targetNode = -1;
                a.state = "Отдыхает";
                a.actionTimer = 7f + random.nextFloat() * 4f;
                return;
            case SOCIALIZE:
                if (partner != null) {
                    float dx = partner.x - a.x;
                    float dz = partner.z - a.z;
                    float len = Math.max(0.001f, (float)Math.sqrt(dx * dx + dz * dz));
                    a.targetX = partner.x - dx / len * 1.7f;
                    a.targetZ = partner.z - dz / len * 1.7f;
                    a.targetNode = -1;
                    a.socialPartnerId = partner.id;
                    partner.socialPartnerId = a.id;
                    partner.targetX = partner.x;
                    partner.targetZ = partner.z;
                    partner.targetNode = -1;
                    partner.state = "Ждёт общения";
                    a.state = "Идёт общаться";
                    setTravelDecisionWindow(a);
                    partner.actionTimer = a.aiTimer + 10f;
                } else {
                    chooseTarget(a);
                }
                return;
            case WOODCUT:
                if (treeIndex >= 0) {
                    a.targetTree = treeIndex;
                    treeReservations[treeIndex]++;
                    a.targetX = a.plannedTreeX;
                    a.targetZ = a.plannedTreeZ;
                    a.targetNode = -1;
                    a.state = "Идёт к дереву";
                    setTravelDecisionWindow(a);
                } else {
                    chooseTarget(a);
                }
                return;
            case MINE:
                if (oreIndex >= 0) {
                    a.targetNode = oreIndex;
                    oreReservations[oreIndex]++;
                    a.targetX = oreNodes[oreIndex].x;
                    a.targetZ = oreNodes[oreIndex].z;
                    a.state = "Идёт к руде";
                    setTravelDecisionWindow(a);
                } else {
                    chooseTarget(a);
                    a.state = "Ищет материалы";
                }
                return;
            case STUDY:
                int index = Math.floorMod(a.id + (int)day, 12);
                a.targetX = WorldMapLayout.worldXFromPixel(824f + (index % 4) * 42f);
                a.targetZ = WorldMapLayout.worldZFromPixel(54f + (index / 4) * 47f);
                a.targetNode = -1;
                a.state = "Идёт к кристаллам";
                setTravelDecisionWindow(a);
                return;
            case CHILD_PLAY:
                assignChildPlayTarget(a);
                return;
            case PATROL:
                float angle = random.nextFloat() * (float)(Math.PI * 2.0);
                float radius = "Хранитель".equals(a.job) ? 8f + random.nextFloat() * 13f
                    : 18f + random.nextFloat() * 32f;
                a.targetX = Math.max(-MAP_HALF_X + 5f, Math.min(MAP_HALF_X - 5f,
                    a.homeX + (float)Math.cos(angle) * radius));
                a.targetZ = Math.max(-MAP_HALF_Z + 5f, Math.min(MAP_HALF_Z - 5f,
                    a.homeZ + (float)Math.sin(angle) * radius));
                a.targetNode = -1;
                a.state = "Патрулирует";
                setTravelDecisionWindow(a);
                return;
            case EXPLORE:
            default:
                chooseTarget(a);
                if (a.hunger >= 70f) a.state = "Ищет пищу";
        }
    }

    private void chooseAndLockGoal(Agent a) {
        chooseAgentGoal(a);
        a.hungerFallbackActive = a.hunger >= 78f
            && !isFoodState(a.state) && !isWaterState(a.state);
    }

    private void assignChildPlayTarget(Agent a) {
        float targetX = a.homeX;
        float targetZ = a.homeZ;
        boolean found = false;
        for (int attempt = 0; attempt < 20; attempt++) {
            float angle = random.nextFloat() * (float)(Math.PI * 2.0);
            float radius = 4f + random.nextFloat() * 9f;
            float x = Math.max(-MAP_HALF_X + 4f, Math.min(MAP_HALF_X - 4f,
                a.homeX + (float)Math.cos(angle) * radius));
            float z = Math.max(-MAP_HALF_Z + 4f, Math.min(MAP_HALF_Z - 4f,
                a.homeZ + (float)Math.sin(angle) * radius));
            if (isWalkablePoint(x, z)) {
                targetX = x;
                targetZ = z;
                found = true;
                break;
            }
        }
        a.targetX = found ? targetX : a.homeX;
        a.targetZ = found ? targetZ : a.homeZ;
        a.targetNode = -1;
        a.state = "Идёт играть";
        setTravelDecisionWindow(a);
    }

    private boolean isFoodState(String state) {
        return ResidentAI.isFoodGoalActive(state);
    }

    private void updateAgent(Agent a, float dt) {
        a.failedNodeTimer = Math.max(0f, a.failedNodeTimer - dt);
        a.failedTargetTimer = Math.max(0f, a.failedTargetTimer - dt);
        a.avoidanceTimer = Math.max(0f, a.avoidanceTimer - dt);
        a.hunger = Math.min(100f, a.hunger + dt * 0.18f);
        a.thirst = Math.min(100f, a.thirst + dt * 0.24f);
        a.socialNeed = Math.min(100f, a.socialNeed + dt * 0.13f);
        a.aiTimer -= dt;
        if (a.hunger < 68f) a.hungerFallbackActive = false;

        // Critical thirst interrupts immediately. Hunger is reconsidered once per goal, not every frame.
        if (a.thirst >= 88f && !isWaterState(a.state)) {
            assignWaterTarget(a);
        } else if (ResidentAI.shouldReprioritizeForHunger(
            a.hunger, 94f, isFoodState(a.state), isWaterState(a.state), a.hungerFallbackActive)) {
            chooseAndLockGoal(a);
        } else if (!isActionState(a.state)) {
            if (a.thirst > 64f && !isWaterState(a.state)) {
                assignWaterTarget(a);
            } else if (ResidentAI.shouldReprioritizeForHunger(
                a.hunger, 78f, isFoodState(a.state), isWaterState(a.state), a.hungerFallbackActive)) {
                chooseAndLockGoal(a);
            } else if (ResidentAI.shouldReplan(a.aiTimer, false)) {
                chooseAndLockGoal(a);
            }
        }

        if (isActionState(a.state)) {
            a.actionTimer = Math.max(0f, a.actionTimer - dt);
            a.animation += dt * (("Отдыхает".equals(a.state) || "Медитирует".equals(a.state)) ? 0.9f : 3.2f);

            if ("Пьёт".equals(a.state)) {
                a.thirst = Math.max(0f, a.thirst - dt * 52f);
                if (a.actionTimer <= 0f) chooseAndLockGoal(a);
            } else if ("Ест".equals(a.state)) {
                if (a.actionTimer <= 0f) chooseAndLockGoal(a);
            } else if ("Собирает".equals(a.state)) {
                if (a.actionTimer <= 0f) {
                    if (a.targetNode >= 0 && a.targetNode < foodNodes.length &&
                        foodNodes[a.targetNode] != null && foodNodes[a.targetNode].amount > 0.4f) {
                        ResourceNode node = foodNodes[a.targetNode];
                        node.amount = Math.max(0f, node.amount - 1.4f);
                        a.food = Math.min(8f, a.food + 1.5f);
                        if (a.hunger > 42f && a.food >= 1f) {
                            a.food -= 1f;
                            a.hunger = Math.max(0f, a.hunger - 43f);
                            a.state = "Ест";
                            a.actionTimer = 1.8f;
                        } else chooseAndLockGoal(a);
                    } else chooseAndLockGoal(a);
                }
            } else if ("Добывает руду".equals(a.state)) {
                if (a.actionTimer <= 0f) {
                    if (a.targetNode >= 0 && a.targetNode < oreNodes.length &&
                        oreNodes[a.targetNode] != null && oreNodes[a.targetNode].amount >= 1f) {
                        ResourceNode node = oreNodes[a.targetNode];
                        node.amount = Math.max(0f, node.amount - 1.3f);
                        a.ore += 1.3f;
                    }
                    chooseAndLockGoal(a);
                }
            } else if ("Рубит дерево".equals(a.state)) {
                if (a.actionTimer <= 0f) {
                    if (a.targetTree >= 0 && a.targetTree < treeData.length &&
                        treeData[a.targetTree][4] >= 0.8f && a.wood < 20f) {
                        float harvested = Math.min(1.3f, treeData[a.targetTree][4]);
                        treeData[a.targetTree][4] -= harvested;
                        a.wood = Math.min(20f, a.wood + harvested);
                        if (treeData[a.targetTree][4] < 0.8f) obstacleGridDirty = true;
                        int stage = treeData[a.targetTree][4] / Math.max(1f, treeData[a.targetTree][3]) < 0.08f ? 2 :
                            treeData[a.targetTree][4] / Math.max(1f, treeData[a.targetTree][3]) < 0.55f ? 1 : 0;
                        if (treeVisualStage[a.targetTree] != stage) staticSceneDirty = true;
                        if (treeData[a.targetTree][4] >= 0.8f && a.wood < 16f) {
                            float towardX=treeData[a.targetTree][0]-a.x;
                            float towardZ=treeData[a.targetTree][1]-a.z;
                            a.facing=(float)Math.atan2(-towardX,-towardZ);
                            a.actionTimer = 2.2f;
                        } else chooseAndLockGoal(a);
                    } else chooseAndLockGoal(a);
                }
            } else if ("Отдыхает".equals(a.state)) {
                a.fatigue = Math.max(0f, a.fatigue - dt * 10f);
                if (a.fatigue < 26f || a.actionTimer <= 0f) chooseAndLockGoal(a);
            } else if ("Общается".equals(a.state)) {
                a.socialNeed = Math.max(0f, a.socialNeed - dt * 14f);
                if (a.actionTimer <= 0f) chooseAndLockGoal(a);
            } else if ("Ждёт общения".equals(a.state)) {
                if (a.actionTimer <= 0f) chooseAndLockGoal(a);
            } else if ("Играет".equals(a.state)) {
                a.fatigue = Math.min(100f, a.fatigue + dt * 0.09f);
                if (a.actionTimer <= 0f) chooseAndLockGoal(a);
            } else if ("Медитирует".equals(a.state)) {
                a.fatigue = Math.max(0f, a.fatigue - dt * 2.2f);
                if (a.actionTimer <= 0f) chooseAndLockGoal(a);
            }
        } else {
            float dx = a.targetX - a.x;
            float dz = a.targetZ - a.z;
            float distance = (float)Math.sqrt(dx * dx + dz * dz);

            float arrivalTolerance = "Идёт к дереву".equals(a.state) ? 0.18f : 0.86f;
            if (distance > arrivalTolerance) {
                float repelX = 0f;
                float repelZ = 0f;
                int cellX = gridX(a.x);
                int cellZ = gridZ(a.z);
                for (int gx = Math.max(0, cellX - 1); gx <= Math.min(agentGrid.length - 1, cellX + 1); gx++) {
                    for (int gz = Math.max(0, cellZ - 1); gz <= Math.min(agentGrid[0].length - 1, cellZ + 1); gz++) {
                        for (Agent other : agentGrid[gx][gz]) {
                            if (other == a) continue;
                            float sx = a.x - other.x;
                            float sz = a.z - other.z;
                            float d2 = sx * sx + sz * sz;
                            if (d2 > 0.0001f && d2 < 2.25f) {
                                float inv = 1f / (float)Math.sqrt(d2);
                                float weight = (1.5f - (float)Math.sqrt(d2)) / 1.5f;
                                repelX += sx * inv * weight;
                                repelZ += sz * inv * weight;
                            }
                        }
                    }
                }
                // Query nearby trees and rocks only; the full map is never scanned per frame.
                for (int gx = Math.max(0, cellX - 1); gx <= Math.min(obstacleGrid.length - 1, cellX + 1); gx++) {
                    for (int gz = Math.max(0, cellZ - 1); gz <= Math.min(obstacleGrid[0].length - 1, cellZ + 1); gz++) {
                        for (Obstacle obstacle : obstacleGrid[gx][gz]) {
                            float sx = a.x - obstacle.x;
                            float sz = a.z - obstacle.z;
                            float d2 = sx * sx + sz * sz;
                            float clearance = obstacle.radius + 1.35f;
                            if (d2 > 0.0001f && d2 < clearance * clearance) {
                                float len = (float)Math.sqrt(d2);
                                float weight = (clearance - len) / clearance;
                                repelX += sx / len * weight * 1.8f;
                                repelZ += sz / len * weight * 1.8f;
                            }
                        }
                    }
                }
                float moveX = dx / distance + repelX * 0.42f;
                float moveZ = dz / distance + repelZ * 0.34f;
                float len = (float)Math.sqrt(moveX * moveX + moveZ * moveZ);
                if (len > 0.001f) {
                    moveX /= len;
                    moveZ /= len;
                }
                float steeringAngle = chooseSteeringAngle(a, moveX, moveZ, cellX, cellZ);
                if (!a.hasMoveHeading) {
                    a.moveHeading = steeringAngle;
                    a.hasMoveHeading = true;
                } else {
                    a.moveHeading = ResidentAI.smoothAngle(a.moveHeading, steeringAngle,
                        Math.max(0.04f, dt * 3.2f));
                }
                moveX = (float)Math.cos(a.moveHeading);
                moveZ = (float)Math.sin(a.moveHeading);
                float pace = (0.82f + (a.race % 3) * 0.07f) * (1f - a.fatigue * 0.0018f);
                float step = Math.min(distance, dt * pace);
                float nextX = a.x + moveX * step;
                float nextZ = a.z + moveZ * step;
                a.x = Math.max(-MAP_HALF_X + 2f, Math.min(MAP_HALF_X - 2f, nextX));
                a.z = Math.max(-MAP_HALF_Z + 2f, Math.min(MAP_HALF_Z - 2f, nextZ));
                float desiredFacing = (float)Math.atan2(-moveX, -moveZ);
                a.facing = ResidentAI.smoothAngle(a.facing, desiredFacing, Math.max(0.04f, dt * 4.0f));
                updateAgentGridCell(a);
                a.fatigue = Math.min(100f, a.fatigue + dt * 0.20f);
                a.animation += dt * 6.0f;

                // Detect residents that make no progress and remember the failed destination.
                a.progressTimer += dt;
                if (a.progressTimer >= 2.5f) {
                    float px = a.x - a.progressX;
                    float pz = a.z - a.progressZ;
                    if (px * px + pz * pz < 0.64f && distance > 2.2f) {
                        a.failedTargetX = a.targetX;
                        a.failedTargetZ = a.targetZ;
                        a.failedTargetTimer = 22f;
                        if (a.targetNode >= 0) {
                            a.failedNode = a.targetNode;
                            a.failedNodeTimer = 30f;
                        }
                        releaseResourceReservation(a);
                        releaseWaterReservation(a);
                        chooseEscapeTarget(a);
                    }
                    a.progressX = a.x;
                    a.progressZ = a.z;
                    a.progressTimer = 0f;
                }
            } else {
                if ("Идёт к воде".equals(a.state) || "Ищет воду".equals(a.state)) {
                    a.state = "Пьёт";
                    a.actionTimer = 2.6f;
                } else if ("Идёт за пищей".equals(a.state)) {
                    if (a.targetNode >= 0 && a.targetNode < foodNodes.length &&
                        foodNodes[a.targetNode] != null && foodNodes[a.targetNode].amount > 0.4f) {
                        a.state = "Собирает";
                        a.actionTimer = 2.6f;
                    } else chooseAndLockGoal(a);
                } else if ("Идёт к руде".equals(a.state)) {
                    if (a.targetNode >= 0 && a.targetNode < oreNodes.length &&
                        oreNodes[a.targetNode] != null && oreNodes[a.targetNode].amount > 0.8f) {
                        a.state = "Добывает руду";
                        a.actionTimer = 3.6f;
                    } else chooseAndLockGoal(a);
                } else if ("Идёт к дереву".equals(a.state)) {
                    if (a.targetTree >= 0 && a.targetTree < treeData.length && treeData[a.targetTree][4] >= 0.8f) {
                        float towardX=treeData[a.targetTree][0]-a.x;
                        float towardZ=treeData[a.targetTree][1]-a.z;
                        a.facing=(float)Math.atan2(-towardX,-towardZ);
                        a.state = "Рубит дерево";
                        a.actionTimer = 2.2f;
                    } else chooseAndLockGoal(a);
                } else if ("Идёт к кристаллам".equals(a.state)) {
                    a.state = "Медитирует";
                    a.actionTimer = 4.2f;
                } else if ("Идёт общаться".equals(a.state)) {
                    Agent partner = findAgentById(a.socialPartnerId);
                    if (partner != null && "Ждёт общения".equals(partner.state)) {
                        float px = partner.x - a.x;
                        float pz = partner.z - a.z;
                        if (px * px + pz * pz <= 3.4f * 3.4f) {
                            a.state = "Общается";
                            partner.state = "Общается";
                            a.actionTimer = 3.2f;
                            partner.actionTimer = 3.2f;
                            a.targetX = a.x;
                            a.targetZ = a.z;
                            partner.targetX = partner.x;
                            partner.targetZ = partner.z;
                            a.facing = (float)Math.atan2(-px, -pz);
                            partner.facing = (float)Math.atan2(px, pz);
                        } else {
                            releaseSocialReservation(a);
                            chooseAndLockGoal(a);
                        }
                    } else {
                        releaseSocialReservation(a);
                        chooseAndLockGoal(a);
                    }
                } else if ("Идёт играть".equals(a.state)) {
                    a.state = "Играет";
                    a.actionTimer = 3f + random.nextFloat() * 3f;
                } else if ("Путешествует".equals(a.state) || "Патрулирует".equals(a.state) ||
                    "Ищет заросли".equals(a.state) || "Ищет материалы".equals(a.state) ||
                    "Обходит местность".equals(a.state) || "Изучает магию".equals(a.state)) {
                    chooseAndLockGoal(a);
                } else {
                    chooseAndLockGoal(a);
                }
            }
        }

        if (!"Отдыхает".equals(a.state)) a.fatigue = Math.max(0f, a.fatigue - dt * 0.025f);
        if (a.hunger > 94f) a.health -= dt * (a.hunger - 90f) * 0.018f;
        if (a.thirst > 94f) a.health -= dt * (a.thirst - 90f) * 0.032f;
        if (a.fatigue > 99f) a.health -= dt * 0.12f;
        if (a.age > 85) a.health -= dt * 0.018f;
        a.health = Math.max(0f, Math.min(100f, a.health));
    }

    private float chooseSteeringAngle(Agent a, float preferredX, float preferredZ,
                                       int cellX, int cellZ) {
        float baseAngle = (float)Math.atan2(preferredZ, preferredX);
        final float[] offsets = {-1.57f, -1.05f, -0.52f, 0f, 0.52f, 1.05f, 1.57f};
        float bestAngle = baseAngle;
        float bestScore = -Float.MAX_VALUE;

        for (float offset : offsets) {
            float angle = baseAngle + offset;
            float dirX = (float)Math.cos(angle);
            float dirZ = (float)Math.sin(angle);
            float safetyMargin = 100f;

            // Measure clearance to the entire short forward segment, not just the next frame.
            for (int gx = Math.max(0, cellX - 2); gx <= Math.min(obstacleGrid.length - 1, cellX + 2); gx++) {
                for (int gz = Math.max(0, cellZ - 2); gz <= Math.min(obstacleGrid[0].length - 1, cellZ + 2); gz++) {
                    for (Obstacle obstacle : obstacleGrid[gx][gz]) {
                        float ox = obstacle.x - a.x;
                        float oz = obstacle.z - a.z;
                        float projection = ox * dirX + oz * dirZ;
                        if (projection < -0.5f || projection > 3.8f) continue;
                        float along = Math.max(0f, Math.min(3.2f, projection));
                        float nearX = ox - dirX * along;
                        float nearZ = oz - dirZ * along;
                        float distance = (float)Math.sqrt(nearX * nearX + nearZ * nearZ);
                        safetyMargin = Math.min(safetyMargin, distance - obstacle.radius - 1.25f);
                    }
                }
            }

            // Preserve a small personal space around other residents at the predicted position.
            float checkX = a.x + dirX * 1.35f;
            float checkZ = a.z + dirZ * 1.35f;
            for (int gx = Math.max(0, cellX - 1); gx <= Math.min(agentGrid.length - 1, cellX + 1); gx++) {
                for (int gz = Math.max(0, cellZ - 1); gz <= Math.min(agentGrid[0].length - 1, cellZ + 1); gz++) {
                    for (Agent other : agentGrid[gx][gz]) {
                        if (other == a) continue;
                        float dx = checkX - other.x;
                        float dz = checkZ - other.z;
                        float distance = (float)Math.sqrt(dx * dx + dz * dz);
                        safetyMargin = Math.min(safetyMargin, distance - 0.95f);
                    }
                }
            }

            for(float probe=1f;probe<=3.8f;probe+=0.7f){
                if(WorldMapLayout.isWaterWorld(a.x+dirX*probe,a.z+dirZ*probe)){
                    safetyMargin=Math.min(safetyMargin,-4.5f);break;
                }
            }
            float alignment = preferredX * dirX + preferredZ * dirZ;
            float turnPenalty = Math.abs(offset) * 0.42f;
            float score = ResidentAI.steeringScore(alignment, turnPenalty, safetyMargin);
            if (a.avoidanceTimer > 0f && a.avoidanceSide != 0 &&
                Math.abs(offset) > 0.2f && Math.signum(offset) != a.avoidanceSide) {
                score -= 4.5f;
            }

            float edgeX = a.x + dirX * 2.5f;
            float edgeZ = a.z + dirZ * 2.5f;
            if (edgeX < -MAP_HALF_X + 3f || edgeX > MAP_HALF_X - 3f ||
                edgeZ < -MAP_HALF_Z + 3f || edgeZ > MAP_HALF_Z - 3f) score -= 18f;

            if (score > bestScore) {
                bestScore = score;
                bestAngle = angle;
            }
        }
        float chosenOffset = bestAngle - baseAngle;
        while (chosenOffset > Math.PI) chosenOffset -= (float)(Math.PI * 2.0);
        while (chosenOffset < -Math.PI) chosenOffset += (float)(Math.PI * 2.0);
        if (Math.abs(chosenOffset) > 0.2f) {
            a.avoidanceSide = chosenOffset > 0f ? 1 : -1;
            a.avoidanceTimer = 1.4f;
        } else if (bestScore > 4f) {
            a.avoidanceSide = 0;
            a.avoidanceTimer = 0f;
        }
        return bestAngle;
    }

    private int gridX(float x) {
        return Math.max(0, Math.min(agentGrid.length - 1, (int)((x + MAP_HALF_X) / 8f)));
    }

    private int gridZ(float z) {
        return Math.max(0, Math.min(agentGrid[0].length - 1, (int)((z + MAP_HALF_Z) / 8f)));
    }

    private void rebuildAgentGrid() {
        for (int x = 0; x < agentGrid.length; x++) {
            for (int z = 0; z < agentGrid[x].length; z++) agentGrid[x][z].clear();
        }
        for (Agent a : agents) {
            a.gridCellX = gridX(a.x);
            a.gridCellZ = gridZ(a.z);
            agentGrid[a.gridCellX][a.gridCellZ].add(a);
        }
    }

    private void updateAgentGridCell(Agent a) {
        int nextX = gridX(a.x);
        int nextZ = gridZ(a.z);
        if (nextX == a.gridCellX && nextZ == a.gridCellZ) return;
        if (a.gridCellX >= 0 && a.gridCellX < agentGrid.length &&
            a.gridCellZ >= 0 && a.gridCellZ < agentGrid[0].length) {
            agentGrid[a.gridCellX][a.gridCellZ].remove(a);
        }
        agentGrid[nextX][nextZ].add(a);
        a.gridCellX = nextX;
        a.gridCellZ = nextZ;
    }

    private void removeAgentFromGrid(Agent a) {
        if (a.gridCellX >= 0 && a.gridCellX < agentGrid.length &&
            a.gridCellZ >= 0 && a.gridCellZ < agentGrid[0].length) {
            agentGrid[a.gridCellX][a.gridCellZ].remove(a);
            a.gridCellX = -1;
            a.gridCellZ = -1;
        }
    }

    private void rebuildResourceReservations() {
        for (int i = 0; i < foodReservations.length; i++) foodReservations[i] = 0;
        for (int i = 0; i < oreReservations.length; i++) oreReservations[i] = 0;
        for (int i = 0; i < waterReservations.length; i++) waterReservations[i] = 0;
        for (int i = 0; i < treeReservations.length; i++) treeReservations[i] = 0;
        for (Agent a : agents) {
            if (a.targetNode >= 0) {
                if (a.targetNode < foodReservations.length && isFoodState(a.state)) {
                    foodReservations[a.targetNode]++;
                } else if (a.targetNode < oreReservations.length &&
                    ("Идёт к руде".equals(a.state) || "Добывает руду".equals(a.state))) {
                    oreReservations[a.targetNode]++;
                }
            }
            if (a.waterSpot >= 0 && a.waterSpot < waterReservations.length && isWaterState(a.state)) {
                waterReservations[a.waterSpot]++;
            }
            if (a.targetTree >= 0 && a.targetTree < treeReservations.length &&
                ("Идёт к дереву".equals(a.state) || "Рубит дерево".equals(a.state))) {
                treeReservations[a.targetTree]++;
            }
        }
    }

    private void updateSimulation(float dt) {
        float scaled = Math.max(0f, dt * speed);
        int steps = Math.max(1, Math.min(8, (int)Math.ceil(scaled / 0.04f)));
        float stepDt = scaled / steps;

        for (int step = 0; step < steps; step++) {
            dayProgress += stepDt;
            while (dayProgress >= 7f) {
                dayProgress -= 7f;
                day++;
                if (day % 365 == 0) {
                    for (Agent a : agents) a.age++;
                    tryBirths();
                }
                if (day % 20 == 0) {
                    String[] events = {
                        "Собиратели обнаружили новые ягодные заросли на опушках леса.",
                        "Путники нашли богатую жилу руды в горных районах.",
                        "Несколько жителей проложили безопасную тропу вдоль реки.",
                        "В лесах усилилась активность диких животных.",
                        "Маги заметили нестабильный поток энергии возле кристаллических полей.",
                        "После засухи жители стали чаще объединяться у речных переправ."
                    };
                    eventText = events[random.nextInt(events.length)];
                }
                saveWorld();
            }

            for (ResourceNode node : foodNodes) if (node != null) {
                node.amount = Math.min(node.maxAmount, node.amount + node.regenRate * stepDt);
            }
            for (ResourceNode node : oreNodes) if (node != null) {
                node.amount = Math.min(node.maxAmount, node.amount + node.regenRate * stepDt);
            }

            // Fixed substeps keep collision avoidance stable even at accelerated simulation speeds.
            if (obstacleGridDirty) {
                buildObstacleGrid();
                obstacleGridDirty = false;
            }
            rebuildAgentGrid();
            rebuildResourceReservations();
            for (int i = agents.size() - 1; i >= 0; i--) {
                Agent a = agents.get(i);
                updateAgent(a, stepDt);
                if (a.health <= 0f) {
                    if (selected == a.id) selected = -1;
                    removeAgentFromGrid(a);
                    agents.remove(i);
                    eventText = "Житель #" + (a.id + 1) + " погиб от истощения. Мир продолжает жить.";
                }
            }
        }
        population = agents.size();
    }

    private void tryBirths() {
        if (agents.size() >= MAX_POPULATION || agents.size() < 2) return;
        for (Agent mother : agents) {
            if (!mother.female || mother.age < 18 || mother.age > 42 || mother.health < 75f ||
                mother.hunger > 35f || mother.thirst > 35f) continue;
            Agent father = null;
            float nearest = 6.5f * 6.5f;
            for (Agent candidate : agents) {
                if (candidate == mother || candidate.female || candidate.age < 18 ||
                    candidate.health < 70f || candidate.hunger > 45f || candidate.thirst > 45f) continue;
                float dx = candidate.x - mother.x, dz = candidate.z - mother.z;
                float d = dx * dx + dz * dz;
                if (d < nearest) { nearest = d; father = candidate; }
            }
            if (father != null && random.nextFloat() < 0.16f) {
                int race = random.nextBoolean() ? mother.race : father.race;
                Agent child = new Agent(nextAgentId++, mother.x + (random.nextFloat() - 0.5f) * 1.2f,
                    mother.z + (random.nextFloat() - 0.5f) * 1.2f, race, 0,
                    "Собиратель", SKIN_COLORS[race], HAIR_COLORS[random.nextInt(HAIR_COLORS.length)],
                    0.62f, 0.62f);
                child.female = random.nextBoolean();
                child.hunger = 10f;
                child.thirst = 10f;
                child.health = 100f;
                chooseTarget(child);
                agents.add(child);
                eventText = "В мире родился ребёнок. Население постепенно растёт.";
                break;
            }
        }
    }



    private void addColoredVertex(ArrayList<Float> vertices, ArrayList<Float> colors,
                                  float x, float y, float z, int color) {
        vertices.add(x); vertices.add(y); vertices.add(z);
        colors.add(((color >> 16) & 255) / 255f);
        colors.add(((color >> 8) & 255) / 255f);
        colors.add((color & 255) / 255f);
        colors.add(((color >>> 24) & 255) / 255f);
    }

    private void addColoredQuad(ArrayList<Float> vertices, ArrayList<Float> colors,
                                float[] a, float[] b, float[] c, float[] d, int color) {
        addColoredVertex(vertices, colors, a[0], a[1], a[2], color);
        addColoredVertex(vertices, colors, b[0], b[1], b[2], color);
        addColoredVertex(vertices, colors, c[0], c[1], c[2], color);
        addColoredVertex(vertices, colors, a[0], a[1], a[2], color);
        addColoredVertex(vertices, colors, c[0], c[1], c[2], color);
        addColoredVertex(vertices, colors, d[0], d[1], d[2], color);
    }

    private Mesh buildColoredMesh(ArrayList<Float> vertices, ArrayList<Float> colors) {
        float[] v = new float[vertices.size()];
        float[] c = new float[colors.size()];
        for (int i = 0; i < v.length; i++) v[i] = vertices.get(i);
        for (int i = 0; i < c.length; i++) c[i] = colors.get(i);
        return mesh(v, c);
    }

    private ArrayList<float[]> smoothRiverLine(float[][] line) {
        ArrayList<float[]> points = new ArrayList<>();
        if (line.length < 2) return points;
        for (int i = 0; i < line.length - 1; i++) {
            float[] p0 = line[Math.max(0, i - 1)];
            float[] p1 = line[i];
            float[] p2 = line[i + 1];
            float[] p3 = line[Math.min(line.length - 1, i + 2)];
            for (int step = 0; step < 4; step++) {
                float t = step / 4f, t2 = t*t, t3 = t2*t;
                float px = 0.5f*((2f*p1[0])+(-p0[0]+p2[0])*t
                    +(2f*p0[0]-5f*p1[0]+4f*p2[0]-p3[0])*t2
                    +(-p0[0]+3f*p1[0]-3f*p2[0]+p3[0])*t3);
                float py = 0.5f*((2f*p1[1])+(-p0[1]+p2[1])*t
                    +(2f*p0[1]-5f*p1[1]+4f*p2[1]-p3[1])*t2
                    +(-p0[1]+3f*p1[1]-3f*p2[1]+p3[1])*t3);
                points.add(new float[]{WorldMapLayout.worldXFromPixel(px),WorldMapLayout.worldZFromPixel(py)});
            }
        }
        float[] last=line[line.length-1];
        points.add(new float[]{WorldMapLayout.worldXFromPixel(last[0]),WorldMapLayout.worldZFromPixel(last[1])});
        return points;
    }

    private Mesh createGrassMesh() {
        ArrayList<Float> vertices = new ArrayList<>();
        ArrayList<Float> colors = new ArrayList<>();
        Random grassRandom = new Random(55319L);
        int clumps = 0;
        for (int attempt = 0; attempt < 12000 && clumps < 520; attempt++) {
            float px = grassRandom.nextFloat() * WorldMapLayout.PIXEL_WIDTH;
            float py = grassRandom.nextFloat() * WorldMapLayout.PIXEL_HEIGHT;
            float x = WorldMapLayout.worldXFromPixel(px);
            float z = WorldMapLayout.worldZFromPixel(py);
            BiomeMap.Biome biome = WorldMapLayout.biomeAtWorld(x, z);
            if (biome != BiomeMap.Biome.PLAINS && biome != BiomeMap.Biome.RIVERBANK) continue;
            if (WorldMapLayout.isWaterWorld(x, z) || WorldMapLayout.isBerryFieldWorld(x, z)
                || nearTree(x, z, 2.2f)) continue;
            float base = terrainHeight(x, z);
            for (int blade = 0; blade < 2; blade++) {
                float angle = grassRandom.nextFloat() * (float)(Math.PI * 2.0);
                float dx = (float)Math.cos(angle), dz = (float)Math.sin(angle);
                float sideX = -dz, sideZ = dx;
                float width = 0.025f + grassRandom.nextFloat() * 0.025f;
                float bladeHeight = 0.10f + grassRandom.nextFloat() * 0.11f;
                float lean = 0.025f + grassRandom.nextFloat() * 0.045f;
                float lx = x - sideX * width;
                float lz = z - sideZ * width;
                float rx = x + sideX * width;
                float rz = z + sideZ * width;
                float tipX = x + dx * lean;
                float tipZ = z + dz * lean;
                int color = blade == 0 ? 0xff688647 : 0xff7d9852;
                addColoredVertex(vertices, colors, lx, base, lz, color);
                addColoredVertex(vertices, colors, rx, base, rz, color);
                addColoredVertex(vertices, colors, tipX, base + bladeHeight, tipZ, color);
                addColoredVertex(vertices, colors, tipX, base + bladeHeight, tipZ, color);
                addColoredVertex(vertices, colors, rx, base, rz, color);
                addColoredVertex(vertices, colors, lx, base, lz, color);
            }
            clumps++;
        }
        return buildColoredMesh(vertices, colors);
    }

    private Mesh createTrailMesh() {
        ArrayList<Float> vertices = new ArrayList<>();
        ArrayList<Float> colors = new ArrayList<>();
        float[][][] paths = {
            {{445f, 452f}, {456f, 445f}, {469f, 440f}, {483f, 439f}, {498f, 443f}, {512f, 450f}, {526f, 455f}},
            {{472f, 443f}, {460f, 452f}, {449f, 464f}, {440f, 476f}, {430f, 488f}},
            {{500f, 444f}, {511f, 434f}, {525f, 424f}, {539f, 414f}, {551f, 403f}}
        };
        for (float[][] path : paths) {
            for (int i = 0; i < path.length - 1; i++) {
                float x0 = WorldMapLayout.worldXFromPixel(path[i][0]);
                float z0 = WorldMapLayout.worldZFromPixel(path[i][1]);
                float x1 = WorldMapLayout.worldXFromPixel(path[i + 1][0]);
                float z1 = WorldMapLayout.worldZFromPixel(path[i + 1][1]);
                float dx = x1 - x0, dz = z1 - z0;
                float len = Math.max(0.001f, (float)Math.sqrt(dx * dx + dz * dz));
                float nx = -dz / len, nz = dx / len;
                float half = 0.34f;
                float[] a = {x0 + nx * half, terrainHeight(x0 + nx * half, z0 + nz * half) + 0.035f, z0 + nz * half};
                float[] b = {x0 - nx * half, terrainHeight(x0 - nx * half, z0 - nz * half) + 0.035f, z0 - nz * half};
                float[] c = {x1 - nx * half, terrainHeight(x1 - nx * half, z1 - nz * half) + 0.035f, z1 - nz * half};
                float[] d = {x1 + nx * half, terrainHeight(x1 + nx * half, z1 + nz * half) + 0.035f, z1 + nz * half};
                addColoredQuad(vertices, colors, a, b, c, d, (i % 3 == 0) ? 0xffa08b63 : 0xff9a845e);
            }
        }
        return buildColoredMesh(vertices, colors);
    }

    private Mesh createWaterMesh() {
        ArrayList<Float> vertices=new ArrayList<>(),colors=new ArrayList<>();
        final float halfWidth=4.05f;
        for(float[][] line:WorldMapLayout.RIVER_LINES) {
            ArrayList<float[]> points=smoothRiverLine(line);
            for(int i=0;i<points.size()-1;i++) {
                float[] p0=points.get(i),p1=points.get(i+1);
                float dx=p1[0]-p0[0],dz=p1[1]-p0[1];
                float len=Math.max(0.001f,(float)Math.sqrt(dx*dx+dz*dz));
                float nx=-dz/len,nz=dx/len;
                float[] a={p0[0]+nx*halfWidth,-0.36f,p0[1]+nz*halfWidth};
                float[] b={p0[0]-nx*halfWidth,-0.36f,p0[1]-nz*halfWidth};
                float[] c={p1[0]-nx*halfWidth,-0.36f,p1[1]-nz*halfWidth};
                float[] d={p1[0]+nx*halfWidth,-0.36f,p1[1]+nz*halfWidth};
                addColoredQuad(vertices,colors,a,b,c,d,(i%3==0)?0xff367fa3:0xff3d88ab);
            }
        }
        for(float[] lake:WorldMapLayout.LAKES) {
            float cx=WorldMapLayout.worldXFromPixel(lake[0]);
            float cz=WorldMapLayout.worldZFromPixel(lake[1]);
            float rx=lake[2]*0.5f-1.2f,rz=lake[3]*0.5f-1.2f;
            for(int i=0;i<48;i++) {
                double a0=Math.PI*2.0*i/48.0,a1=Math.PI*2.0*(i+1)/48.0;
                float w0=1f+0.045f*(float)Math.sin(i*2.1f);
                float w1=1f+0.045f*(float)Math.sin((i+1)*2.1f);
                addColoredVertex(vertices,colors,cx,-0.38f,cz,0xff2f779b);
                addColoredVertex(vertices,colors,cx+(float)Math.cos(a0)*rx*w0,-0.38f,
                    cz+(float)Math.sin(a0)*rz*w0,0xff3b89ab);
                addColoredVertex(vertices,colors,cx+(float)Math.cos(a1)*rx*w1,-0.38f,
                    cz+(float)Math.sin(a1)*rz*w1,0xff3b89ab);
            }
        }
        return buildColoredMesh(vertices,colors);
    }

    private void beginBatch() {
        if(batchVertices!=null)batchVertices.clear();
        if(batchColors!=null)batchColors.clear();
        batchVertexCount=0;
    }

    private void uploadStaticChunk() {
        if (batchVertexCount <= 0 || batchVertices == null || batchColors == null) return;
        int[] buffers = new int[2];
        GLES20.glGenBuffers(2, buffers, 0);
        if (buffers[0] == 0 || buffers[1] == 0) {
            if (buffers[0] != 0) GLES20.glDeleteBuffers(1, buffers, 0);
            if (buffers[1] != 0) GLES20.glDeleteBuffers(1, new int[] {buffers[1]}, 0);
            batchVertices.clear();
            batchColors.clear();
            batchVertexCount = 0;
            return;
        }

        batchVertices.position(0);
        batchColors.position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, batchVertexCount * 3 * 4,
            batchVertices, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[1]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, batchVertexCount * 4 * 4,
            batchColors, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        staticBatches.add(new StaticBatch(buffers[0], buffers[1], batchVertexCount));
        batchVertices.clear();
        batchColors.clear();
        batchVertexCount = 0;
    }

    private void drawStaticScene() {
        if (staticBatches.isEmpty() || program == 0) return;
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(matrixLocation, 1, false, viewProjection, 0);
        GLES20.glUniform1f(vertexColorFlagLocation, 1f);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glEnableVertexAttribArray(colorAttributeLocation);
        for (StaticBatch batch : staticBatches) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, batch.vertexBuffer);
            GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT, false, 0, 0);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, batch.colorBuffer);
            GLES20.glVertexAttribPointer(colorAttributeLocation, 4, GLES20.GL_FLOAT, false, 0, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, batch.vertexCount);
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(positionLocation);
        GLES20.glDisableVertexAttribArray(colorAttributeLocation);
    }

    private void uploadStaticChunk() {
        if (batchVertexCount <= 0 || batchVertices == null || batchColors == null) return;
        int[] buffers = new int[2];
        GLES20.glGenBuffers(2, buffers, 0);
        if (buffers[0] == 0 || buffers[1] == 0) {
            GLES20.glDeleteBuffers(2, buffers, 0);
            batchVertices.clear();
            batchColors.clear();
            batchVertexCount = 0;
            return;
        }
        batchVertices.position(0);
        batchColors.position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, batchVertexCount * 3 * 4, batchVertices, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[1]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, batchVertexCount * 4 * 4, batchColors, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        staticBatches.add(new StaticBatch(buffers[0], buffers[1], batchVertexCount));
        batchVertices.clear();
        batchColors.clear();
        batchVertexCount = 0;
    }

    private void drawStaticScene() {
        if (staticBatches.isEmpty() || program == 0) return;
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(matrixLocation, 1, false, viewProjection, 0);
        GLES20.glUniform1f(vertexColorFlagLocation, 1f);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glEnableVertexAttribArray(colorAttributeLocation);
        for (StaticBatch batch : staticBatches) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, batch.vertexBuffer);
            GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT, false, 0, 0);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, batch.colorBuffer);
            GLES20.glVertexAttribPointer(colorAttributeLocation, 4, GLES20.GL_FLOAT, false, 0, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, batch.vertexCount);
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(positionLocation);
        GLES20.glDisableVertexAttribArray(colorAttributeLocation);
    }

    private void flushBatch() {
        if (batchVertices == null || batchVertexCount == 0 || program == 0) return;
        if (buildingStaticScene) {
            uploadStaticChunk();
            return;
        }
        batchVertices.position(0);
        batchColors.position(0);
        GLES20.glUseProgram(program);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glUniformMatrix4fv(matrixLocation, 1, false, viewProjection, 0);
        GLES20.glUniform1f(vertexColorFlagLocation, 1f);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT, false, 12, batchVertices);
        GLES20.glEnableVertexAttribArray(colorAttributeLocation);
        GLES20.glVertexAttribPointer(colorAttributeLocation, 4, GLES20.GL_FLOAT, false, 16, batchColors);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, batchVertexCount);
        GLES20.glDisableVertexAttribArray(positionLocation);
        GLES20.glDisableVertexAttribArray(colorAttributeLocation);
        batchVertices.clear();
        batchColors.clear();
        batchVertexCount = 0;
    }

    private void queueDraw(Mesh mesh,int color,float x,float y,float z,
                           float sx,float sy,float sz,float rotationY) {
        if(mesh==null||mesh.vertices==null||batchVertices==null)return;
        if(batchVertexCount+mesh.vertexCount>MAX_BATCH_VERTICES)flushBatch();
        if(mesh.vertexCount>MAX_BATCH_VERTICES)return;
        float radians=(float)Math.toRadians(rotationY);
        float cos=(float)Math.cos(radians),sin=(float)Math.sin(radians);
        mesh.vertices.position(0);
        if(mesh.colors!=null)mesh.colors.position(0);
        float cr=((color>>16)&255)/255f,cg=((color>>8)&255)/255f;
        float cb=(color&255)/255f,ca=((color>>>24)&255)/255f;
        for(int i=0;i<mesh.vertexCount;i++) {
            float vx=mesh.vertices.get(),vy=mesh.vertices.get(),vz=mesh.vertices.get();
            float rx=vx*sx,rz=vz*sz;
            batchVertices.put(x+rx*cos+rz*sin);
            batchVertices.put(y+vy*sy);
            batchVertices.put(z-rx*sin+rz*cos);
            if(mesh.colors!=null) {
                batchColors.put(mesh.colors.get());batchColors.put(mesh.colors.get());
                batchColors.put(mesh.colors.get());batchColors.put(mesh.colors.get());
            } else {
                batchColors.put(cr);batchColors.put(cg);batchColors.put(cb);batchColors.put(ca);
            }
        }
        batchVertexCount+=mesh.vertexCount;
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        GLES20.glClearColor(0.055f, 0.075f, 0.085f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        program = createProgram();
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition");
        matrixLocation = GLES20.glGetUniformLocation(program, "uMVP");
        colorLocation = GLES20.glGetUniformLocation(program, "uColor");
        colorAttributeLocation = GLES20.glGetAttribLocation(program, "aColor");
        vertexColorFlagLocation = GLES20.glGetUniformLocation(program, "uUseVertexColor");
        cube = createCube();
        sphere = createSphere(6, 8);
        cone = createCone(12);
        cylinder = createCylinder(10);
        ring = createRing(28);
        ground = createGround(MAP_HALF_X, MAP_HALF_Z, 176);
        grassMesh = createGrassMesh();
        shoreMesh = createShoreMesh();
        waterMesh = createWaterMesh();
        trailMesh = createTrailMesh();
        trailMesh = createTrailMesh();
        batchVertices = ByteBuffer.allocateDirect(MAX_BATCH_VERTICES * 3 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
        batchColors = ByteBuffer.allocateDirect(MAX_BATCH_VERTICES * 4 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
        batchVertexCount = 0;
        staticBatches.clear();
        for (int i = 0; i < treeVisualStage.length; i++) treeVisualStage[i] = -1;
        staticSceneDirty = true;
        buildStaticScene();
        lastFrameNs = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES20.glViewport(0, 0, width, height);
        Matrix.perspectiveM(projection, 0, 43f, (float)width / (float)height, 0.1f, 760f);
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        long now = System.nanoTime();
        float dt = Math.min(0.08f, Math.max(0f, (now - lastFrameNs) / 1_000_000_000f));
        lastFrameNs = now;
        if (!paused) {
            simulationAccumulator += dt;
            if (simulationAccumulator >= 0.033f) {
                float simulationDt = Math.min(0.10f, simulationAccumulator);
                simulationAccumulator = 0f;
                updateSimulation(simulationDt);
            }
        } else simulationAccumulator = 0f;

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        float horizontal = cameraDistance * (float)Math.cos(cameraPitch);
        float eyeX = cameraX + (float)Math.sin(cameraYaw) * horizontal;
        float eyeY = (float)Math.sin(cameraPitch) * cameraDistance;
        float eyeZ = cameraZ + (float)Math.cos(cameraYaw) * horizontal;
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, cameraX, 0.15f, cameraZ, 0f, 1f, 0f);
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0);
        drawWorld();
        if (now - lastNotifyNs > 900_000_000L) {
            lastNotifyNs = now;
            notifyListener();
        }
    }

    private boolean nearCamera(float x, float z) {
        float dx = x - cameraX, dz = z - cameraZ;
        float range = cameraDistance * 0.92f + 18f;
        return dx * dx + dz * dz <= range * range;
    }

    private void buildStaticScene() {
        if (batchVertices == null || batchColors == null || program == 0) return;
        if (!staticBatches.isEmpty()) {
            int[] oldBuffers = new int[staticBatches.size() * 2];
            int p = 0;
            for (StaticBatch batch : staticBatches) {
                oldBuffers[p++] = batch.vertexBuffer;
                oldBuffers[p++] = batch.colorBuffer;
            }
            GLES20.glDeleteBuffers(oldBuffers.length, oldBuffers, 0);
            staticBatches.clear();
        }

        buildingStaticScene = true;
        beginBatch();
        try {
            draw(ground, 0xffffffff, 0f, 0f, 0f, 1f, 1f, 1f, 0f);
            draw(grassMesh, 0xffffffff, 0f, 0f, 0f, 1f, 1f, 1f, 0f);
            draw(shoreMesh, 0xffffffff, 0f, 0f, 0f, 1f, 1f, 1f, 0f);
            draw(waterMesh, 0xffffffff, 0f, 0f, 0f, 1f, 1f, 1f, 0f);
            draw(trailMesh, 0xffffffff, 0f, 0f, 0f, 1f, 1f, 1f, 0f);

            for (int i = 0; i < treeData.length; i++) {
                float[] tree = treeData[i];
                if (tree[3] <= 0f) { treeVisualStage[i] = -1; continue; }
                float x = tree[0], z = tree[1], size = tree[2], base = terrainHeight(x, z);
                float health = Math.max(0f, Math.min(1f, tree[4] / Math.max(1f, tree[3])));
                int stage = health < 0.08f ? 2 : health < 0.55f ? 1 : 0;
                treeVisualStage[i] = stage;
                if (stage == 2) {
                    draw(cylinder, 0xff60432d, x, base, z, 0.19f * size, 0.48f * size, 0.19f * size, i * 13f);
                    continue;
                }
                float crown = stage == 1 ? 0.86f : 1f;
                draw(cylinder, 0xff62452e, x, base, z, 0.115f * size, 1.55f * size, 0.115f * size, i * 11f);
                if (i % 3 == 0) {
                    draw(cone, 0xff214b35, x, base + 0.72f * size, z,
                        0.92f * size * crown, 2.10f * size * crown, 0.92f * size * crown, i * 7f);
                    draw(cone, 0xff2d6542, x, base + 1.56f * size, z,
                        0.70f * size * crown, 1.86f * size * crown, 0.70f * size * crown, i * 9f);
                    draw(cone, 0xff3d7a4c, x, base + 2.38f * size, z,
                        0.48f * size * crown, 1.42f * size * crown, 0.48f * size * crown, i * 5f);
                } else {
                    int lower = (i % 3 == 1) ? 0xff2d633d : 0xff356f43;
                    int upper = (i % 3 == 1) ? 0xff417f4a : 0xff4c8a50;
                    draw(sphere, lower, x, base + 2.18f * size, z,
                        0.78f * size * crown, 0.88f * size * crown, 0.74f * size * crown, 0f);
                    draw(sphere, upper, x - 0.48f * size, base + 1.92f * size, z + 0.12f * size,
                        0.60f * size * crown, 0.70f * size * crown, 0.62f * size * crown, 0f);
                    draw(sphere, lower, x + 0.45f * size, base + 2.02f * size, z - 0.12f * size,
                        0.62f * size * crown, 0.72f * size * crown, 0.63f * size * crown, 0f);
                    draw(sphere, upper, x + 0.04f * size, base + 2.72f * size, z + 0.02f * size,
                        0.52f * size * crown, 0.62f * size * crown, 0.52f * size * crown, 0f);
                }
            }

            // Marsh reeds, exposed stone, and rocky peaks complete the natural skyline.
            for (int patch = 0; patch < WorldMapLayout.SWAMP_PATCHES.length; patch++) {
                float[] wet = WorldMapLayout.SWAMP_PATCHES[patch];
                for (int i = 0; i < 24; i++) {
                    float px = wet[0] + (float)Math.sin((i + 1) * 12.37f) * wet[2] * 0.72f;
                    float py = wet[1] + (float)Math.cos((i + 3) * 7.91f) * wet[3] * 0.72f;
                    float x = WorldMapLayout.worldXFromPixel(px);
                    float z = WorldMapLayout.worldZFromPixel(py);
                    if (WorldMapLayout.isWaterWorld(x, z)) continue;
                    float base = terrainHeight(x, z), h = 0.50f + (i % 4) * 0.13f;
                    draw(cylinder, 0xff625d37, x, base, z, 0.035f, h, 0.035f, i * 17f);
                    draw(cone, 0xff78864b, x, base + h * 0.72f, z, 0.075f, 0.22f, 0.075f, i * 21f);
                }
            }
            for (int i = 0; i < rockData.length; i++) {
                float[] rock = rockData[i];
                if (rock[2] <= 0f) continue;
                float x = rock[0], z = rock[1], size = rock[2], base = terrainHeight(x, z);
                int stone = (i % 3 == 0) ? 0xff777b78 : (i % 3 == 1) ? 0xff88877e : 0xff686d6b;
                draw(sphere, stone, x, base + 0.16f * size, z,
                    0.52f * size, 0.34f * size, 0.46f * size, (x - z) * 3f);
                if (i % 3 == 0) {
                    draw(sphere, 0xff96958b, x + 0.40f * size, base + 0.12f * size, z + 0.22f * size,
                        0.30f * size, 0.22f * size, 0.28f * size, (z + x) * 2f);
                }
            }

            for (int i = 0; i < groundPatchData.length; i++) drawGroundPatch(i);
            drawLandmarks();
            flushBatch();
        } finally {
            buildingStaticScene = false;
        }
        staticSceneDirty = false;
    }

    private void drawGroundPatch(int index) {
        float[] patch = groundPatchData[index];
        if (patch[2] <= 0f) return;
        float x = patch[0], z = patch[1], size = patch[2], base = terrainHeight(x, z);
        int type = (int)patch[3];
        if (type == 0) {
            int dark = 0xff315f3b, light = 0xff467d45;
            draw(sphere, dark, x, base + 0.19f * size, z, 0.34f * size, 0.23f * size, 0.30f * size, 0f);
            draw(sphere, light, x - 0.24f * size, base + 0.22f * size, z + 0.07f * size,
                0.25f * size, 0.20f * size, 0.23f * size, 0f);
            draw(sphere, dark, x + 0.22f * size, base + 0.18f * size, z - 0.08f * size,
                0.24f * size, 0.18f * size, 0.22f * size, 0f);
        } else if (type == 1) {
            for (int i = 0; i < 4; i++) {
                float ox = ((i % 2) - 0.5f) * 0.30f * size;
                float oz = ((i / 2) - 0.5f) * 0.26f * size;
                float h = 0.15f + (i % 3) * 0.035f;
                int color = (i % 3 == 0) ? 0xffe6d59a : (i % 3 == 1) ? 0xffd5a5bd : 0xfff0e2c0;
                draw(cylinder, 0xff648044, x + ox, base, z + oz, 0.012f * size, h, 0.012f * size, i * 31f);
                draw(sphere, color, x + ox, base + h, z + oz, 0.052f * size, 0.044f * size, 0.052f * size, 0f);
            }
        } else if (type == 2) {
            draw(sphere, 0xff77796f, x, base + 0.11f * size, z, 0.35f * size, 0.17f * size, 0.30f * size, index * 17f);
            draw(sphere, 0xff8d8d80, x + 0.27f * size, base + 0.08f * size, z + 0.13f * size,
                0.23f * size, 0.13f * size, 0.20f * size, index * 11f);
        } else if (type == 3) {
            float angle = index * 23f;
            draw(cube, 0xff715333, x, base + 0.09f * size, z, 0.90f * size, 0.12f * size, 0.16f * size, angle);
            draw(cube, 0xff80603a, x - 0.24f * size, base + 0.08f * size, z + 0.10f * size,
                0.35f * size, 0.08f * size, 0.10f * size, angle + 31f);
        } else {
            draw(cylinder, 0xff62452e, x, base, z, 0.055f * size, 0.44f * size, 0.055f * size, index * 19f);
            draw(cone, 0xff376d43, x, base + 0.23f * size, z, 0.27f * size, 0.70f * size, 0.27f * size, index * 13f);
            draw(cone, 0xff4c8550, x, base + 0.53f * size, z, 0.19f * size, 0.50f * size, 0.19f * size, index * 7f);
        }
    }

    private void drawLandmarks() {
        float campX = WorldMapLayout.worldXFromPixel(480f);
        float campZ = WorldMapLayout.worldZFromPixel(450f);
        float campBase = terrainHeight(campX, campZ);
        draw(sphere, 0xff6b5439, campX, campBase + 0.045f, campZ, 1.25f, 0.04f, 0.95f, 0f);
        for (int i = 0; i < 3; i++) {
            float angle = i * 2.094f;
            float x = campX + (float)Math.cos(angle) * 2.7f;
            float z = campZ + (float)Math.sin(angle) * 2.2f;
            float base = terrainHeight(x, z);
            draw(cone, i == 1 ? 0xffa99a78 : 0xff927e5d, x, base, z, 0.52f, 0.90f, 0.52f, i * 25f);
            draw(cylinder, 0xff72502f, x + 0.62f, base, z + 0.24f, 0.045f, 0.33f, 0.045f, i * 41f);
        }
        draw(cube, 0xff63452e, campX - 0.5f, campBase + 0.10f, campZ - 0.65f,
            0.92f, 0.10f, 0.14f, 18f);
        draw(cube, 0xff765233, campX - 0.48f, campBase + 0.18f, campZ - 0.65f,
            0.74f, 0.08f, 0.11f, -12f);
        draw(cone, 0xffe18a3d, campX, campBase + 0.16f, campZ + 0.15f, 0.20f, 0.52f, 0.20f, 0f);
        draw(sphere, 0xffffbf63, campX, campBase + 0.26f, campZ + 0.15f,
            0.10f, 0.13f, 0.10f, 0f);

        drawStoneCircle(WorldMapLayout.worldXFromPixel(275f), WorldMapLayout.worldZFromPixel(340f), 3.8f, 7);
        drawStoneCircle(WorldMapLayout.worldXFromPixel(765f), WorldMapLayout.worldZFromPixel(320f), 3.2f, 6);
    }

    private void drawStoneCircle(float x, float z, float radius, int count) {
        for (int i = 0; i < count; i++) {
            float angle = (float)(Math.PI * 2.0 * i / count);
            float px = x + (float)Math.cos(angle) * radius;
            float pz = z + (float)Math.sin(angle) * radius;
            float base = terrainHeight(px, pz);
            float h = 0.55f + (i % 3) * 0.18f;
            draw(cube, 0xff77786f, px, base + h * 0.5f, pz,
                0.24f + (i % 2) * 0.08f, h, 0.22f, angle * 57.3f);
            draw(sphere, 0xff929184, px + 0.02f, base + h + 0.04f, pz,
                0.10f, 0.08f, 0.10f, 0f);
        }
    }

    private void drawWorld() {
        if (staticSceneDirty) buildStaticScene();
        drawStaticScene();
        beginBatch();

        for (int i = 0; i < foodNodes.length; i++) {
            ResourceNode node = foodNodes[i];
            if (node == null || node.maxAmount <= 0f || node.amount < 0.3f
                || !nearCamera(node.x, node.z)) continue;
            float base = terrainHeight(node.x, node.z);
            float fullness = node.amount / node.maxAmount;
            draw(sphere, 0xff315f3b, node.x, base + 0.23f, node.z, 0.55f, 0.32f, 0.48f, 0f);
            draw(sphere, 0xff477d42, node.x - 0.23f, base + 0.28f, node.z + 0.08f,
                0.31f, 0.23f, 0.29f, 0f);
            draw(sphere, 0xffa64059, node.x + 0.18f, base + 0.35f + fullness * 0.04f,
                node.z - 0.12f, 0.10f, 0.11f, 0.10f, 0f);
        }
        for (int i = 0; i < oreNodes.length; i++) {
            ResourceNode node = oreNodes[i];
            if (node == null || node.maxAmount <= 0f || node.amount < 0.3f
                || !nearCamera(node.x, node.z)) continue;
            float base = terrainHeight(node.x, node.z);
            draw(cone, 0xff687c80, node.x, base, node.z, 0.52f, 0.72f, 0.48f, i * 17f);
            draw(cone, 0xffa0b7bc, node.x + 0.28f, base, node.z + 0.08f,
                0.28f, 0.50f, 0.25f, i * 23f);
        }

        for (Agent a : agents) {
            if (!nearCamera(a.x, a.z)) continue;
            drawAgent(a);
            if ("Рубит дерево".equals(a.state) && a.targetTree >= 0 && a.targetTree < treeData.length) {
                float pulse = Math.abs((float)Math.sin(a.animation * 2.4f));
                float x = treeData[a.targetTree][0] - 0.18f + pulse * 0.24f;
                float z = treeData[a.targetTree][1] + 0.16f;
                float y = terrainHeight(x, z) + 0.55f + pulse * 0.18f;
                draw(sphere, 0xffc28b4d, x, y, z, 0.07f, 0.045f, 0.07f, a.animation * 34f);
                draw(sphere, 0xffa66d3f, x + 0.18f, y + 0.12f, z - 0.12f,
                    0.055f, 0.035f, 0.055f, -a.animation * 27f);
            } else if ("Добывает руду".equals(a.state) && a.targetNode >= 0
                && a.targetNode < oreNodes.length && oreNodes[a.targetNode] != null) {
                float pulse = Math.abs((float)Math.sin(a.animation * 2.1f));
                ResourceNode node = oreNodes[a.targetNode];
                draw(sphere, 0xffaeb9bd, node.x + pulse * 0.32f,
                    terrainHeight(node.x, node.z) + 0.45f, node.z + 0.18f,
                    0.065f, 0.055f, 0.065f, a.animation * 43f);
            } else if ("Собирает".equals(a.state) && a.targetNode >= 0
                && a.targetNode < foodNodes.length && foodNodes[a.targetNode] != null) {
                ResourceNode node = foodNodes[a.targetNode];
                float pulse = Math.abs((float)Math.sin(a.animation * 2.7f));
                draw(sphere, 0xffb64458, node.x + 0.26f,
                    terrainHeight(node.x, node.z) + 0.55f + pulse * 0.12f,
                    node.z - 0.12f, 0.065f, 0.065f, 0.065f, a.animation * 26f);
            }
        }
        flushBatch();
    }

    private void drawSimpleAgent(Agent a) {
        float base=terrainHeight(a.x,a.z),h=a.stature*0.84f;
        draw(cylinder,RACE_COLORS[a.race],a.x,base+0.12f*h,a.z,
            0.16f,0.70f*h,0.16f,(float)Math.toDegrees(a.facing));
        draw(sphere,a.skin,a.x,base+0.86f*h,a.z,0.14f*h,0.15f*h,0.14f*h,0f);
    }

    private void drawAgent(Agent a) {
        float base = terrainHeight(a.x, a.z);
        float phase = a.animation;
        boolean walking = !isActionState(a.state);
        float stride = walking ? (float)Math.sin(phase) * 0.22f : 0f;
        float bob = walking ? Math.abs((float)Math.sin(phase)) * 0.035f : 0f;
        float h = a.stature * 0.84f;
        float w = a.build * 0.86f;
        float yaw = (float)Math.toDegrees(a.facing);
        int clothes = RACE_COLORS[a.race];
        int trim = (clothes & 0xff000000) | (((clothes >> 16) & 255) * 3 / 4 << 16)
            | (((clothes >> 8) & 255) * 3 / 4 << 8) | ((clothes & 255) * 3 / 4);
        float leftHandY = 0.55f * h;
        float rightHandY = 0.55f * h;
        float leftHandZ = 0f;
        float rightHandZ = 0f;

        if ("Ест".equals(a.state)) {
            leftHandY = rightHandY = 0.99f * h;
            leftHandZ = rightHandZ = -0.10f * h;
        } else if ("Пьёт".equals(a.state)) {
            leftHandY = rightHandY = 0.91f * h;
            leftHandZ = rightHandZ = -0.16f * h;
        } else if ("Собирает".equals(a.state)) {
            rightHandY = 0.40f * h + Math.abs((float)Math.sin(phase * 2f)) * 0.10f * h;
            rightHandZ = 0.10f * h;
            leftHandY = 0.50f * h;
            leftHandZ = 0.06f * h;
        } else if ("Добывает руду".equals(a.state)) {
            float strike = Math.max(0f, (float)Math.sin(phase * 2.25f));
            rightHandY = 0.78f * h + strike * 0.48f * h;
            rightHandZ = -0.22f * h;
            leftHandY = 0.62f * h;
            leftHandZ = -0.08f * h;
        } else if ("Рубит дерево".equals(a.state)) {
            float strike = Math.max(0f, (float)Math.sin(phase * 2.6f));
            rightHandY = 0.74f * h + strike * 0.62f * h;
            rightHandZ = -0.26f * h;
            leftHandY = 0.66f * h;
            leftHandZ = -0.12f * h;
        } else if ("Общается".equals(a.state)) {
            rightHandY = 0.90f * h + Math.max(0f, (float)Math.sin(phase * 1.8f)) * 0.12f * h;
            leftHandY = 0.82f * h;
        } else if ("Медитирует".equals(a.state)) {
            leftHandY = rightHandY = 0.70f * h;
        }

        draw(sphere, 0x66101915, a.x, base + 0.035f, a.z,
            0.34f*w, 0.025f, 0.27f*w, 0f);
        if (a.id == selected) {
            draw(ring, 0xffffd77b, a.x, base + 0.085f, a.z, 0.88f, 1f, 0.88f, 0f);
        }

        // Local body axes follow the resident's travel direction.
        float rightX = (float)Math.cos(a.facing);
        float rightZ = -(float)Math.sin(a.facing);
        float forwardX = -(float)Math.sin(a.facing);
        float forwardZ = -(float)Math.cos(a.facing);
        float leftLegX = a.x - rightX * 0.13f*w + forwardX * stride * 0.55f;
        float leftLegZ = a.z - rightZ * 0.13f*w + forwardZ * stride * 0.55f;
        float rightLegX = a.x + rightX * 0.13f*w - forwardX * stride * 0.55f;
        float rightLegZ = a.z + rightZ * 0.13f*w - forwardZ * stride * 0.55f;
        draw(sphere, trim, leftLegX, base + 0.27f*h + bob, leftLegZ,
            0.105f*w, 0.24f*h, 0.11f*w, yaw);
        draw(sphere, trim, rightLegX, base + 0.27f*h + bob, rightLegZ,
            0.105f*w, 0.24f*h, 0.11f*w, yaw);
        draw(sphere, 0xff302c28, leftLegX - forwardX * 0.06f*h, base + 0.055f*h, leftLegZ - forwardZ * 0.06f*h,
            0.13f*w, 0.065f*h, 0.19f*w, yaw);
        draw(sphere, 0xff302c28, rightLegX - forwardX * 0.06f*h, base + 0.055f*h, rightLegZ - forwardZ * 0.06f*h,
            0.13f*w, 0.065f*h, 0.19f*w, yaw);

        // Waist, torso and shoulder pieces.
        draw(sphere, trim, a.x, base + 0.51f*h + bob, a.z,
            0.25f*w, 0.13f*h, 0.20f*w, yaw);
        draw(sphere, clothes, a.x, base + 0.77f*h + bob, a.z,
            0.29f*w, 0.29f*h, 0.225f*w, yaw);
        draw(sphere, 0xff9b794b, a.x, base + 0.56f*h + bob, a.z,
            0.255f*w, 0.055f*h, 0.205f*w, yaw);

        // Upper arms remain outside the torso; forearms animate toward the active task.
        float shoulderY = base + 0.88f*h + bob;
        float lShoulderX = a.x - rightX * 0.31f*w;
        float lShoulderZ = a.z - rightZ * 0.31f*w;
        float rShoulderX = a.x + rightX * 0.31f*w;
        float rShoulderZ = a.z + rightZ * 0.31f*w;
        float lHandX = a.x - rightX * 0.38f*w - forwardX * leftHandZ;
        float lHandZ = a.z - rightZ * 0.38f*w - forwardZ * leftHandZ;
        float rHandX = a.x + rightX * 0.38f*w - forwardX * rightHandZ;
        float rHandZ = a.z + rightZ * 0.38f*w - forwardZ * rightHandZ;
        float armBob = walking ? -stride * 0.28f : 0f;
        float lY = base + leftHandY + bob + armBob;
        float rY = base + rightHandY + bob - armBob;
        draw(sphere, clothes, lShoulderX, base + 0.83f*h + bob, lShoulderZ - forwardZ * stride * 0.35f,
            0.13f*w, 0.20f*h, 0.13f*w, yaw);
        draw(sphere, clothes, rShoulderX, base + 0.83f*h + bob, rShoulderZ + forwardZ * stride * 0.35f,
            0.13f*w, 0.20f*h, 0.13f*w, yaw);
        draw(sphere, a.skin, (lShoulderX+lHandX)*0.5f, (shoulderY+lY)*0.5f,
            (lShoulderZ+lHandZ)*0.5f, 0.085f*w,
            Math.max(0.09f*h, Math.abs(shoulderY-lY)*0.48f), 0.085f*w, yaw);
        draw(sphere, a.skin, (rShoulderX+rHandX)*0.5f, (shoulderY+rY)*0.5f,
            (rShoulderZ+rHandZ)*0.5f, 0.085f*w,
            Math.max(0.09f*h, Math.abs(shoulderY-rY)*0.48f), 0.085f*w, yaw);
        draw(sphere, a.skin, lHandX, lY, lHandZ, 0.09f*w, 0.075f*h, 0.09f*w, yaw);
        draw(sphere, a.skin, rHandX, rY, rHandZ, 0.09f*w, 0.075f*h, 0.09f*w, yaw);

        if ("Рубит дерево".equals(a.state)) {
            draw(cylinder, 0xff76502f, rHandX, rY + 0.16f*h, rHandZ,
                0.035f*w, 0.27f*h, 0.035f*w, yaw + 24f);
            draw(cube, 0xffa7aeb0, rHandX + forwardX*0.11f, rY + 0.29f*h,
                rHandZ + forwardZ*0.11f, 0.24f*w, 0.045f*h, 0.07f*w, yaw + 28f);
        } else if ("Добывает руду".equals(a.state)) {
            draw(cylinder, 0xff76502f, rHandX, rY + 0.14f*h, rHandZ,
                0.03f*w, 0.24f*h, 0.03f*w, yaw + 18f);
            draw(cube, 0xffaeb8bc, rHandX + rightX*0.10f, rY + 0.27f*h,
                rHandZ + rightZ*0.10f, 0.24f*w, 0.04f*h, 0.055f*w, yaw + 18f);
        } else if ("Собирает".equals(a.state)) {
            draw(sphere, 0xff8a6040, rHandX, rY + 0.06f*h, rHandZ,
                0.11f*w, 0.07f*h, 0.10f*w, yaw);
        }

        draw(sphere, a.skin, a.x, base + 1.10f*h + bob, a.z,
            0.17f*h, 0.18f*h, 0.16f*h, yaw);
        draw(sphere, a.hair, a.x - forwardX * 0.025f, base + 1.22f*h + bob,
            a.z - forwardZ * 0.025f, 0.18f*h, 0.085f*h, 0.17f*h, yaw);
        draw(sphere, 0xff292a27, a.x - rightX * 0.065f*h + forwardX * 0.145f*h,
            base + 1.11f*h + bob, a.z - rightZ * 0.065f*h + forwardZ * 0.145f*h,
            0.022f*h, 0.026f*h, 0.014f*h, yaw);
        draw(sphere, 0xff292a27, a.x + rightX * 0.065f*h + forwardX * 0.145f*h,
            base + 1.11f*h + bob, a.z + rightZ * 0.065f*h + forwardZ * 0.145f*h,
            0.022f*h, 0.026f*h, 0.014f*h, yaw);

        if (a.race == 1 || a.race == 4) {
            draw(cone, a.skin, a.x - 0.15f*h, base + 1.09f*h + bob,
                a.z, 0.055f*h, 0.23f*h, 0.055f*h, -20f + yaw);
            draw(cone, a.skin, a.x + 0.15f*h, base + 1.09f*h + bob,
                a.z, 0.055f*h, 0.23f*h, 0.055f*h, 20f + yaw);
        }
        if (a.race == 3) {
            draw(cone, 0xffd8d0bb, a.x - 0.09f*h, base + 0.97f*h + bob,
                a.z - 0.13f*h, 0.045f*h, 0.12f*h, 0.045f*h, yaw);
            draw(cone, 0xffd8d0bb, a.x + 0.09f*h, base + 0.97f*h + bob,
                a.z - 0.13f*h, 0.045f*h, 0.12f*h, 0.045f*h, yaw);
        }
        if (a.race == 5) {
            draw(sphere, 0x55749fdb, a.x, base + 0.72f*h + bob, a.z,
                0.34f*w, 0.43f*h, 0.28f*w, 0f);
        }
    }

    private void drawStrip(float x1, float z1, float x2, float z2, float thickness, int color) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx*dx + dz*dz);
        float angle = (float) Math.toDegrees(-Math.atan2(dz, dx));
        draw(cube, color, (x1+x2)*0.5f, 0.055f, (z1+z2)*0.5f,
            len, 0.035f, thickness, angle);
    }

    

    

    

    

    

    

    private void draw(Mesh mesh,int color,float x,float y,float z,
                      float sx,float sy,float sz,float rotationY) {
        queueDraw(mesh,color,x,y,z,sx,sy,sz,rotationY);
    }

    private int createProgram() {
        String vertex =
            "attribute vec4 aPosition;\n" +
            "attribute vec4 aColor;\n" +
            "uniform mat4 uMVP;\n" +
            "uniform vec4 uColor;\n" +
            "uniform float uUseVertexColor;\n" +
            "varying vec4 vColor;\n" +
            "void main(){ gl_Position = uMVP * aPosition; vColor = mix(uColor, aColor, uUseVertexColor); }";
        String fragment =
            "precision mediump float;\n" +
            "varying vec4 vColor;\n" +
            "void main(){ gl_FragColor = vColor; }";
        int vs = compileShader(GLES20.GL_VERTEX_SHADER, vertex);
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glLinkProgram(p);
        int[] status = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            String error = GLES20.glGetProgramInfoLog(p);
            GLES20.glDeleteProgram(p);
            throw new RuntimeException("OpenGL program link failed: " + error);
        }
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        return p;
    }

    private int compileShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] status = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String error = GLES20.glGetShaderInfoLog(shader);
            GLES20.glDeleteShader(shader);
            throw new RuntimeException("OpenGL shader compile failed: " + error);
        }
        return shader;
    }

    private Mesh createCube() {
        ArrayList<Float> v = new ArrayList<>();
        float[][] faces = {
            {-0.5f,-0.5f, 0.5f,  0.5f,-0.5f, 0.5f,  0.5f,0.5f,0.5f,  -0.5f,0.5f,0.5f},
            { 0.5f,-0.5f,-0.5f, -0.5f,-0.5f,-0.5f, -0.5f,0.5f,-0.5f, 0.5f,0.5f,-0.5f},
            {-0.5f,0.5f,0.5f, 0.5f,0.5f,0.5f, 0.5f,0.5f,-0.5f, -0.5f,0.5f,-0.5f},
            {-0.5f,-0.5f,-0.5f, 0.5f,-0.5f,-0.5f, 0.5f,-0.5f,0.5f, -0.5f,-0.5f,0.5f},
            {0.5f,-0.5f,0.5f, 0.5f,-0.5f,-0.5f, 0.5f,0.5f,-0.5f, 0.5f,0.5f,0.5f},
            {-0.5f,-0.5f,-0.5f, -0.5f,-0.5f,0.5f, -0.5f,0.5f,0.5f, -0.5f,0.5f,-0.5f}
        };
        for (float[] f : faces) addQuad(v, f);
        return mesh(v);
    }

    private Mesh createSphere(int ringsCount, int sectors) {
        ArrayList<Float> v = new ArrayList<>();
        for (int i = 0; i < ringsCount; i++) {
            double lat0 = Math.PI * (-0.5 + (double)i / ringsCount);
            double lat1 = Math.PI * (-0.5 + (double)(i+1) / ringsCount);
            for (int j = 0; j < sectors; j++) {
                double lon0 = 2.0 * Math.PI * j / sectors;
                double lon1 = 2.0 * Math.PI * (j+1) / sectors;
                float[] a = point(lat0, lon0);
                float[] b = point(lat1, lon0);
                float[] c = point(lat1, lon1);
                float[] d = point(lat0, lon1);
                addTriangle(v, a, b, c);
                addTriangle(v, a, c, d);
            }
        }
        return mesh(v);
    }

    private float[] point(double lat, double lon) {
        return new float[] {
            (float)(Math.cos(lat) * Math.cos(lon)),
            (float)Math.sin(lat),
            (float)(Math.cos(lat) * Math.sin(lon))
        };
    }

    private Mesh createCone(int segments) {
        ArrayList<Float> v = new ArrayList<>();
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i+1) / segments;
            float[] p0 = {(float)Math.cos(a0)*0.5f, 0f, (float)Math.sin(a0)*0.5f};
            float[] p1 = {(float)Math.cos(a1)*0.5f, 0f, (float)Math.sin(a1)*0.5f};
            float[] tip = {0f, 1f, 0f};
            float[] center = {0f, 0f, 0f};
            addTriangle(v, p0, tip, p1);
            addTriangle(v, center, p1, p0);
        }
        return mesh(v);
    }

    private Mesh createCylinder(int segments) {
        ArrayList<Float> v = new ArrayList<>();
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i+1) / segments;
            float[] b0 = {(float)Math.cos(a0)*0.5f, 0f, (float)Math.sin(a0)*0.5f};
            float[] b1 = {(float)Math.cos(a1)*0.5f, 0f, (float)Math.sin(a1)*0.5f};
            float[] t0 = {b0[0], 1f, b0[2]};
            float[] t1 = {b1[0], 1f, b1[2]};
            addTriangle(v, b0, t0, t1);
            addTriangle(v, b0, t1, b1);
        }
        return mesh(v);
    }

    private Mesh createRing(int segments) {
        ArrayList<Float> v = new ArrayList<>();
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i+1) / segments;
            float[] o0 = {(float)Math.cos(a0), 0f, (float)Math.sin(a0)};
            float[] o1 = {(float)Math.cos(a1), 0f, (float)Math.sin(a1)};
            float[] in0 = {(float)Math.cos(a0)*0.86f, 0f, (float)Math.sin(a0)*0.86f};
            float[] in1 = {(float)Math.cos(a1)*0.86f, 0f, (float)Math.sin(a1)*0.86f};
            addTriangle(v, o0, o1, in1);
            addTriangle(v, o0, in1, in0);
        }
        return mesh(v);
    }

    private Mesh createRiverMesh(int segments) {
        int vertexCount = segments * 6;
        float[] vertices = new float[vertexCount * 3];
        float[] colors = new float[vertexCount * 4];
        int out = 0;
        float halfWidth = 2.15f;
        for (int i = 0; i < segments; i++) {
            float x0 = -MAP_HALF_X + 2f * MAP_HALF_X * i / segments;
            float x1 = -MAP_HALF_X + 2f * MAP_HALF_X * (i + 1) / segments;
            float z0 = riverCenterZ(x0);
            float z1 = riverCenterZ(x1);
            float dx = x1 - x0;
            float dz = z1 - z0;
            float len = Math.max(0.001f, (float)Math.sqrt(dx * dx + dz * dz));
            float nx = -dz / len;
            float nz = dx / len;
            float y = -0.02f;
            float[][] quad = {
                {x0 + nx*halfWidth, y, z0 + nz*halfWidth},
                {x0 - nx*halfWidth, y, z0 - nz*halfWidth},
                {x1 + nx*halfWidth, y, z1 + nz*halfWidth},
                {x1 + nx*halfWidth, y, z1 + nz*halfWidth},
                {x0 - nx*halfWidth, y, z0 - nz*halfWidth},
                {x1 - nx*halfWidth, y, z1 - nz*halfWidth}
            };
            for (int v = 0; v < 6; v++) {
                vertices[out * 3] = quad[v][0];
                vertices[out * 3 + 1] = quad[v][1];
                vertices[out * 3 + 2] = quad[v][2];
                float shade = 0.96f + 0.035f * (float)Math.sin(i * 0.23f);
                colors[out * 4] = 0.16f * shade;
                colors[out * 4 + 1] = 0.43f * shade;
                colors[out * 4 + 2] = 0.55f * shade;
                colors[out * 4 + 3] = 1f;
                out++;
            }
        }
        return mesh(vertices, colors);
    }

    private Mesh createGround(float rx, float rz, int segments) {
        int gridSize = segments + 1;
        int pointCount = gridSize * gridSize;
        float[] points = new float[pointCount * 3];
        float[] pointColors = new float[pointCount * 4];
        float stepX = (2f * rx) / segments;
        float stepZ = (2f * rz) / segments;

        for (int z = 0; z <= segments; z++) {
            for (int x = 0; x <= segments; x++) {
                float wx = -rx + x * stepX;
                float wz = -rz + z * stepZ;
                float h = terrainHeight(wx, wz);
                int p = (z * gridSize + x) * 3;
                points[p] = wx;
                points[p + 1] = h;
                points[p + 2] = wz;
                float[] c = terrainColor(wx, wz, h, Math.abs(wz - riverCenterZ(wx)));
                int cp = (z * gridSize + x) * 4;
                pointColors[cp] = c[0];
                pointColors[cp + 1] = c[1];
                pointColors[cp + 2] = c[2];
                pointColors[cp + 3] = 1f;
            }
        }

        int vertexCount = segments * segments * 6;
        float[] vertices = new float[vertexCount * 3];
        float[] colors = new float[vertexCount * 4];
        int out = 0;
        for (int z = 0; z < segments; z++) {
            for (int x = 0; x < segments; x++) {
                int p00 = z * gridSize + x;
                int p10 = p00 + 1;
                int p01 = p00 + gridSize;
                int p11 = p01 + 1;
                out = appendGroundVertex(vertices, colors, out, points, pointColors, p00);
                out = appendGroundVertex(vertices, colors, out, points, pointColors, p01);
                out = appendGroundVertex(vertices, colors, out, points, pointColors, p10);
                out = appendGroundVertex(vertices, colors, out, points, pointColors, p10);
                out = appendGroundVertex(vertices, colors, out, points, pointColors, p01);
                out = appendGroundVertex(vertices, colors, out, points, pointColors, p11);
            }
        }
        return mesh(vertices, colors);
    }

    private int appendGroundVertex(float[] vertices, float[] colors, int outVertex,
                                   float[] points, float[] pointColors, int sourceVertex) {
        System.arraycopy(points, sourceVertex * 3, vertices, outVertex * 3, 3);
        System.arraycopy(pointColors, sourceVertex * 4, colors, outVertex * 4, 4);
        return outVertex + 1;
    }

    private void addQuad(ArrayList<Float> v, float[] f) {
        float[] a = {f[0],f[1],f[2]};
        float[] b = {f[3],f[4],f[5]};
        float[] c = {f[6],f[7],f[8]};
        float[] d = {f[9],f[10],f[11]};
        addTriangle(v, a, b, c);
        addTriangle(v, a, c, d);
    }

    private void addTriangle(ArrayList<Float> v, float[] a, float[] b, float[] c) {
        v.add(a[0]); v.add(a[1]); v.add(a[2]);
        v.add(b[0]); v.add(b[1]); v.add(b[2]);
        v.add(c[0]); v.add(c[1]); v.add(c[2]);
    }

    private Mesh mesh(ArrayList<Float> values) {
        float[] data = new float[values.size()];
        for (int i = 0; i < values.size(); i++) data[i] = values.get(i);
        ByteBuffer bb = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder());
        FloatBuffer fb = bb.asFloatBuffer();
        fb.put(data);
        fb.position(0);
        return new Mesh(fb, data.length / 3);
    }

    private Mesh mesh(float[] data, float[] colorData) {
        ByteBuffer bb = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder());
        FloatBuffer fb = bb.asFloatBuffer();
        fb.put(data);
        fb.position(0);

        ByteBuffer cb = ByteBuffer.allocateDirect(colorData.length * 4).order(ByteOrder.nativeOrder());
        FloatBuffer colorBuffer = cb.asFloatBuffer();
        colorBuffer.put(colorData);
        colorBuffer.position(0);
        return new Mesh(fb, data.length / 3, colorBuffer);
    }

    private void notifyListener() {
        Listener target = listener;
        if (target != null) {
            target.onWorldChanged(day, population, eventText, selectedDescription());
        }
    }

    public void requestResidentProfile(int residentId, ResidentProfileCallback callback) {
        if (callback == null) return;
        queueEvent(() -> {
            Agent a = null;
            for (Agent candidate : agents) if (candidate.id == residentId) { a = candidate; break; }
            if (a == null) return;
            String heading = "ЖИТЕЛЬ #" + (a.id + 1) + " • " + RACES[a.race] + " • " + a.age + " лет";
            String[] characteristics = {
                "Сила: " + (int)a.strength,
                "Разум: " + (int)a.intelligence,
                "Магия: " + (int)a.magic,
                "Мудрость: " + (int)a.wisdom,
                "Ловкость: " + (int)a.dexterity,
                "Выносливость: " + (int)a.endurance,
                "Харизма: " + (int)a.charisma,
                "Здоровье: " + (int)a.health + "%",
                "Профессия: " + a.job,
                "Любознательность: " + (int)(a.curiosity * 100f) + "%"
            };
            String[] inventorySlots = {
                "ПИЩА\n" + (int)a.food,
                "РУДА\n" + (int)a.ore,
                "ДРЕВЕСИНА\n" + (int)a.wood,
                "КРИСТАЛЛЫ\n0",
                "ИНСТРУМЕНТЫ\n—",
                "АРТЕФАКТЫ\n—"
            };
            post(() -> callback.onProfileReady(heading, characteristics, inventorySlots));
        });
    }

    public void requestInventoryData(InventoryCallback callback) {
        if (callback == null) return;
        queueEvent(() -> {
            String[] labels = new String[agents.size()];
            int[] ids = new int[agents.size()];
            float carriedFood = 0f;
            float carriedOre = 0f;
            float carriedWood = 0f;
            for (int i = 0; i < agents.size(); i++) {
                Agent a = agents.get(i);
                ids[i] = a.id;
                labels[i] = "Житель #" + (a.id + 1) + " — " + RACES[a.race] +
                    " — " + a.job + " — " + a.state + " — здоровье " + (int)a.health + "%";
                carriedFood += a.food;
                carriedOre += a.ore;
                carriedWood += a.wood;
            }
            float naturalFood = 0f;
            float naturalOre = 0f;
            float naturalWood = 0f;
            for (ResourceNode node : foodNodes) if (node != null) naturalFood += node.amount;
            for (ResourceNode node : oreNodes) if (node != null) naturalOre += node.amount;
            int forestTrees = 0;
            int mountainOutcrops = 0;
            for (float[] tree : treeData) {
                naturalWood += tree[4];
                if (tree[4] >= 0.8f) forestTrees++;
            }
            for (ResourceNode node : oreNodes) if (node != null && node.amount >= 0.8f) mountainOutcrops++;
            String summary = "У жителей:\nПища: " + (int)carriedFood +
                "\nРуда: " + (int)carriedOre + "\nДревесина: " + (int)carriedWood +
                "\n\nВ природе:\nЯгоды: " + (int)naturalFood +
                "\nРуда: " + (int)naturalOre + "\nДревесина: " + (int)naturalWood +
                "\n\nБиомы:\nЛеса: " + forestTrees + " деревьев" +
                "\nГорные жилы: " + mountainOutcrops;
            post(() -> callback.onInventoryReady(labels, ids, summary));
        });
    }

    public void selectResident(int id) {
        queueEvent(() -> {
            boolean found = false;
            for (Agent a : agents) {
                if (a.id == id) {
                    selected = id;
                    found = true;
                    break;
                }
            }
            if (!found) selected = -1;
            notifyListener();
            requestRender();
        });
    }

    private String selectedDescription() {
        Agent a = null;
        for (Agent candidate : agents) if (candidate.id == selected) { a = candidate; break; }
        if (a == null) {
            return "НАБЛЮДЕНИЕ\nКоснись жителя на карте, чтобы открыть его профиль.";
        }
        return "ЖИТЕЛЬ #" + (a.id + 1) + "  •  " + (a.female ? "Женщина" : "Мужчина") + "\n" +
            RACES[a.race] + "  •  " + a.age + " лет\n" +
            a.job + "  •  " + a.state + "\n" +
            "Здоровье " + (int)a.health + "%  •  Сытость " + (int)(100f - a.hunger) + "%\n" +
            "Жажда " + (int)a.thirst + "%  •  Усталость " + (int)a.fatigue + "%\n" +
            "Запасы: руда " + (int)a.ore + "  •  пища " + (int)a.food;
    }



    private void selectAt(float sx, float sy) {
        if (width <= 0 || height <= 0) return;
        int best = -1;
        float bestDistance = Float.MAX_VALUE;
        float hitRadius = 42f * getResources().getDisplayMetrics().density;
        float hitRadius2 = hitRadius * hitRadius;

        // Screen-space hit testing follows the actual 3D position on uneven terrain.
        for (Agent a : agents) {
            tempPoint[0] = a.x;
            tempPoint[1] = terrainHeight(a.x, a.z) + 0.82f * a.stature;
            tempPoint[2] = a.z;
            tempPoint[3] = 1f;
            Matrix.multiplyMV(selectionClip, 0, viewProjection, 0, tempPoint, 0);
            if (selectionClip[3] <= 0.001f) continue;
            float ndcX = selectionClip[0] / selectionClip[3];
            float ndcY = selectionClip[1] / selectionClip[3];
            if (ndcX < -1.08f || ndcX > 1.08f || ndcY < -1.08f || ndcY > 1.08f) continue;
            float px = (ndcX * 0.5f + 0.5f) * width;
            float py = (1f - (ndcY * 0.5f + 0.5f)) * height;
            float dx = px - sx;
            float dy = py - sy;
            float d2 = dx * dx + dy * dy;
            if (d2 < bestDistance && d2 <= hitRadius2) {
                bestDistance = d2;
                best = a.id;
            }
        }
        selected = best;
        notifyListener();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = x;
                downY = lastY = y;
                touchMoved = false;
                pinchDistance = 0f;
                twoFingerAngle = 0f;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() >= 2) {
                    pinchDistance = pointerDistance(event);
                    twoFingerAngle = pointerAngle(event);
                    touchMoved = true;
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() >= 2) {
                    float nextDistance = pointerDistance(event);
                    float nextAngle = pointerAngle(event);
                    if (pinchDistance > 0f && nextDistance > 0f) {
                        cameraDistance *= pinchDistance / nextDistance;
                        cameraDistance = Math.max(42f, Math.min(420f, cameraDistance));
                    }
                    float delta = nextAngle - twoFingerAngle;
                    while (delta > Math.PI) delta -= (float)(Math.PI * 2.0);
                    while (delta < -Math.PI) delta += (float)(Math.PI * 2.0);
                    cameraYaw -= delta * 1.12f;
                    pinchDistance = nextDistance;
                    twoFingerAngle = nextAngle;
                    touchMoved = true;
                } else {
                    float dx = x - lastX;
                    float dy = y - lastY;
                    if (Math.abs(x - downX) + Math.abs(y - downY) > 8f) touchMoved = true;
                    if (touchMoved) {
                        float panScale = cameraDistance / Math.max(1, height) * 1.72f;
                        float rightX = (float)Math.cos(cameraYaw);
                        float rightZ = -(float)Math.sin(cameraYaw);
                        float forwardX = -(float)Math.sin(cameraYaw);
                        float forwardZ = -(float)Math.cos(cameraYaw);
                        cameraX += (-dx * rightX + dy * forwardX) * panScale;
                        cameraZ += (-dx * rightZ + dy * forwardZ) * panScale;
                        cameraX = Math.max(-MAP_HALF_X + 5f, Math.min(MAP_HALF_X - 5f, cameraX));
                        cameraZ = Math.max(-MAP_HALF_Z + 5f, Math.min(MAP_HALF_Z - 5f, cameraZ));
                    }
                    lastX = x;
                    lastY = y;
                }
                requestRender();
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                pinchDistance = 0f;
                twoFingerAngle = 0f;
                int remaining = event.getActionIndex() == 0 ? 1 : 0;
                if (remaining < event.getPointerCount()) {
                    lastX = event.getX(remaining);
                    lastY = event.getY(remaining);
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (!touchMoved) {
                    final float tapX = x;
                    final float tapY = y;
                    queueEvent(() -> selectAt(tapX, tapY));
                }
                pinchDistance = 0f;
                twoFingerAngle = 0f;
                requestRender();
                return true;

            default:
                return true;
        }
    }

    private float pointerDistance(MotionEvent e) {
        if (e.getPointerCount() < 2) return 0f;
        float dx = e.getX(0) - e.getX(1);
        float dy = e.getY(0) - e.getY(1);
        return (float)Math.sqrt(dx * dx + dy * dy);
    }

    private float pointerAngle(MotionEvent e) {
        if (e.getPointerCount() < 2) return 0f;
        return (float)Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0));
    }



    private static class Agent {
        final int id;
        final int race;
        int age;
        final String job;
        final int skin;
        final int hair;
        final float stature;
        final float build;
        boolean female;
        float x, z, targetX, targetZ, animation;
        float homeX, homeZ;
        float socialNeed = 35f;
        float curiosity;
        float sociability;
        float diligence;
        float courage;
        float hunger = 24f;
        float thirst = 22f;
        float fatigue = 12f;
        float health = 100f;
        float food = 0f;
        float ore = 0f;
        float wood = 0f;
        float strength;
        float intelligence;
        float magic;
        float wisdom;
        float dexterity;
        float endurance;
        float charisma;
        float aiTimer;
        float actionTimer;
        float facing;
        int targetNode = -1;
        int targetTree = -1;
        float plannedTreeX;
        float plannedTreeZ;
        int waterSpot = -1;
        int socialPartnerId = -1;
        boolean hungerFallbackActive;
        int failedNode = -1;
        float failedNodeTimer;
        float failedTargetX;
        float failedTargetZ;
        float failedTargetTimer;
        float progressX;
        float progressZ;
        float progressTimer;
        float moveHeading;
        boolean hasMoveHeading;
        float avoidanceTimer;
        int avoidanceSide;
        int gridCellX = -1;
        int gridCellZ = -1;
        String state = "Исследует";

        Agent(int id, float x, float z, int race, int age, String job,
              int skin, int hair, float stature, float build) {
            this.id = id;
            this.x = x;
            this.z = z;
            this.race = race;
            this.age = age;
            this.job = job;
            this.skin = skin;
            this.hair = hair;
            this.stature = stature;
            this.build = build;
            this.homeX = x;
            this.homeZ = z;
            this.female = (id % 2 == 0);
            Random traits = new Random(7919L + id * 104729L);
            this.curiosity = 0.2f + traits.nextFloat() * 0.8f;
            this.sociability = 0.2f + traits.nextFloat() * 0.8f;
            this.diligence = 0.2f + traits.nextFloat() * 0.8f;
            this.courage = 0.2f + traits.nextFloat() * 0.8f;
            this.strength = 18f + traits.nextFloat() * 72f + (race == 2 || race == 3 ? 5f : 0f);
            this.intelligence = 18f + traits.nextFloat() * 72f + (race == 1 || race == 5 ? 5f : 0f);
            this.magic = 5f + traits.nextFloat() * 72f + (race == 5 ? 15f : race == 1 ? 7f : 0f);
            this.wisdom = 18f + traits.nextFloat() * 72f + (race == 1 || race == 5 ? 6f : 0f);
            this.dexterity = 18f + traits.nextFloat() * 72f + (race == 4 || race == 1 ? 6f : 0f);
            this.endurance = 18f + traits.nextFloat() * 72f + (race == 2 || race == 3 ? 7f : 0f);
            this.charisma = 18f + traits.nextFloat() * 72f;
            this.progressX = x;
            this.progressZ = z;
            this.aiTimer = 0.25f + (id % 7) * 0.11f;
        }
    }

    private static class Obstacle {
        final float x;
        final float z;
        final float radius;
        Obstacle(float x, float z, float radius) {
            this.x = x;
            this.z = z;
            this.radius = radius;
        }
    }

    private static class ResourceNode {
        final float x;
        final float z;
        final float maxAmount;
        final float regenRate;
        float amount;
        ResourceNode(float x, float z, float maxAmount, float regenRate) {
            this.x = x;
            this.z = z;
            this.maxAmount = maxAmount;
            this.amount = maxAmount;
            this.regenRate = regenRate;
        }
    }



    private static class Mesh {
        final FloatBuffer vertices;
        final FloatBuffer colors;
        final int vertexCount;
        Mesh(FloatBuffer vertices, int vertexCount) {
            this(vertices, vertexCount, null);
        }
        Mesh(FloatBuffer vertices, int vertexCount, FloatBuffer colors) {
            this.vertices = vertices;
            this.vertexCount = vertexCount;
            this.colors = colors;
        }
    }

    private static class StaticBatch {
        final int vertexBuffer;
        final int colorBuffer;
        final int vertexCount;
        StaticBatch(int vertexBuffer, int colorBuffer, int vertexCount) {
            this.vertexBuffer = vertexBuffer;
            this.colorBuffer = colorBuffer;
            this.vertexCount = vertexCount;
        }
    }

    private static class ColorPart {
        static float red(int color) { return ((color >> 16) & 255) / 255f; }
        static float green(int color) { return ((color >> 8) & 255) / 255f; }
        static float blue(int color) { return (color & 255) / 255f; }
        static float alpha(int color) { return ((color >>> 24) & 255) / 255f; }
    }
}
