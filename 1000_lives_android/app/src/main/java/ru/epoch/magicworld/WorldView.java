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
    private static final float MAP_HALF_X = 112f;
    private static final float MAP_HALF_Z = 84f;
    private static final float MAX_POPULATION = 1000f;
    private static final String[] RACES = {
        "Люди", "Эльфы", "Дворфы", "Орки", "Зверолюды", "Духи"
    };
    private static final String[] JOBS = {
        "Собиратель", "Охотник", "Следопыт", "Ремесленник", "Хранитель", "Маг"
    };

    private final SharedPreferences prefs;
    private final Random random = new Random(71231L);
    private final ArrayList<Agent> agents = new ArrayList<>();
    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] viewProjection = new float[16];
    private final float[] inverseViewProjection = new float[16];
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] nearPoint = new float[4];
    private final float[] farPoint = new float[4];
    private final float[] tempPoint = new float[4];

    private Mesh cube;
    private Mesh sphere;
    private Mesh cone;
    private Mesh cylinder;
    private Mesh ring;
    private Mesh ground;

    private int program;
    private int positionLocation;
    private int matrixLocation;
    private int colorLocation;
    private int width;
    private int height;

    private volatile Listener listener;
    private volatile boolean paused = false;
    private volatile int speed = 1;
    private long day = 1L;
    private int population = 100;
    private int selected = -1;
    private float dayProgress = 0f;
    private float cameraX = 0f;
    private float cameraZ = 0f;
    private float cameraYaw = 0f;
    private float cameraPitch = 0.68f;
    private float cameraDistance = 98f;
    private float downX, downY, lastX, lastY;
    private float pinchDistance = 0f;
    private float twoFingerAngle = 0f;
    private boolean touchMoved = false;
    private long lastFrameNs = 0L;
    private long lastNotifyNs = 0L;
    private String eventText = "Сто жителей начинают жизнь в нетронутом мире.";
    private int nextAgentId = 100;
    private final float[][] treeData = new float[310][3];
    private final float[][] rockData = new float[210][3];
    private final float[][] hillData = new float[34][3];
    private final float[][] groundPatchData = new float[150][4];
    private final ResourceNode[] foodNodes = new ResourceNode[115];
    private final ResourceNode[] oreNodes = new ResourceNode[52];

    public WorldView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("1000_lives_world", Context.MODE_PRIVATE);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        loadWorld();
        createAgents();
        createEnvironment();
        createResources();
    }

    public void setListener(Listener value) {
        listener = value;
        notifyListener();
    }

    public boolean isPaused() { return paused; }
    public int getSpeed() { return speed; }

    public void togglePause() {
        paused = !paused;
        notifyListener();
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
                .append(a.health).append(',').append(a.food).append(',').append(a.ore);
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
        prefs.edit().putInt("worldVersion", 4).putLong("day", day)
            .putInt("population", agents.size()).putInt("nextAgentId", nextAgentId)
            .putString("agents", agentData.toString()).putString("foodNodes", foodData.toString())
            .putString("oreNodes", oreData.toString())
            .putFloat("cameraX", cameraX).putFloat("cameraZ", cameraZ)
            .putFloat("cameraYaw", cameraYaw).putFloat("cameraDistance", cameraDistance).apply();
    }

    private void loadWorld() {
        int savedVersion = prefs.getInt("worldVersion", 0);
        nextAgentId = Math.max(100, prefs.getInt("nextAgentId", 100));
        cameraX = prefs.getFloat("cameraX", 0f);
        cameraZ = prefs.getFloat("cameraZ", 0f);
        cameraYaw = prefs.getFloat("cameraYaw", 0f);
        cameraDistance = Math.max(24f, Math.min(210f, prefs.getFloat("cameraDistance", 145f)));
        if (savedVersion < 4) {
            day = 1L;
            population = 100;
            prefs.edit()
                .putInt("worldVersion", 4)
                .putLong("day", day)
                .putInt("population", population)
                .apply();
        } else {
            day = Math.max(1L, prefs.getLong("day", 1L));
            population = Math.max(1, prefs.getInt("population", 100));
        }
    }

    private void createAgents() {
        agents.clear();
        String saved = prefs.getString("agents", "");
        if (!saved.isEmpty()) {
            try {
                for (String row : saved.split("\\|")) {
                    String[] v = row.split(",");
                    if (v.length < 17) continue;
                    int id = Integer.parseInt(v[0]);
                    int race = Math.max(0, Math.min(RACES.length - 1, Integer.parseInt(v[3])));
                    int age = Math.max(0, Integer.parseInt(v[4]));
                    int jobIndex = Math.max(0, Math.min(JOBS.length - 1, Integer.parseInt(v[5])));
                    Agent a = new Agent(id, Float.parseFloat(v[1]), Float.parseFloat(v[2]), race, age,
                        JOBS[jobIndex], Integer.parseInt(v[6]), Integer.parseInt(v[7]),
                        Float.parseFloat(v[8]), Float.parseFloat(v[9]));
                    a.female = "1".equals(v[10]);
                    a.hunger = Float.parseFloat(v[11]);
                    a.thirst = Float.parseFloat(v[12]);
                    a.fatigue = Float.parseFloat(v[13]);
                    a.health = Float.parseFloat(v[14]);
                    a.food = Float.parseFloat(v[15]);
                    a.ore = Float.parseFloat(v[16]);
                    chooseTarget(a);
                    agents.add(a);
                    nextAgentId = Math.max(nextAgentId, id + 1);
                }
            } catch (RuntimeException invalidSave) {
                agents.clear();
            }
        }
        if (!agents.isEmpty()) { population = agents.size(); return; }

        Random spawnRandom = new Random(71231L);
        for (int i = 0; i < 100; i++) {
            float x, z;
            int attempts = 0;
            do {
                x = (spawnRandom.nextFloat() * 2f - 1f) * (MAP_HALF_X - 12f);
                z = (spawnRandom.nextFloat() * 2f - 1f) * (MAP_HALF_Z - 12f);
                attempts++;
            } while (Math.abs(z - riverCenterZ(x)) < 6f && attempts < 50);
            int race = spawnRandom.nextInt(RACES.length);
            int age = 16 + spawnRandom.nextInt(50);
            String job = JOBS[spawnRandom.nextInt(JOBS.length)];
            Agent agent = new Agent(i, x, z, race, age, job,
                SKIN_COLORS[race], HAIR_COLORS[spawnRandom.nextInt(HAIR_COLORS.length)],
                0.88f + spawnRandom.nextFloat() * 0.24f,
                0.85f + spawnRandom.nextFloat() * 0.35f);
            agent.female = spawnRandom.nextBoolean();
            agent.hunger = 12f + spawnRandom.nextFloat() * 24f;
            agent.thirst = 10f + spawnRandom.nextFloat() * 25f;
            agent.fatigue = 5f + spawnRandom.nextFloat() * 22f;
            chooseTarget(agent);
            agents.add(agent);
        }
        nextAgentId = 100;
        population = agents.size();
    }

    private void createEnvironment() {
        Random r = new Random(44221L);
        for (int i = 0; i < treeData.length; i++) {
            float x, z;
            int attempts = 0;
            do {
                x = -MAP_HALF_X + 3f + r.nextFloat() * (MAP_HALF_X * 2f - 6f);
                z = -MAP_HALF_Z + 3f + r.nextFloat() * (MAP_HALF_Z * 2f - 6f);
                attempts++;
            } while (Math.abs(z - riverCenterZ(x)) < 4.5f && attempts < 40);
            treeData[i][0] = x;
            treeData[i][1] = z;
            treeData[i][2] = 0.65f + r.nextFloat() * 1.05f;
        }
        for (int i = 0; i < rockData.length; i++) {
            float x = -MAP_HALF_X + r.nextFloat() * MAP_HALF_X * 2f;
            float z = -MAP_HALF_Z + r.nextFloat() * MAP_HALF_Z * 2f;
            rockData[i][0] = x;
            rockData[i][1] = z;
            rockData[i][2] = 0.35f + r.nextFloat() * 1.15f;
        }
        for (int i = 0; i < hillData.length; i++) {
            double angle = (Math.PI * 2.0 * i / hillData.length) + (r.nextFloat() - 0.5f) * 0.28f;
            float distance = 62f + r.nextFloat() * 37f;
            hillData[i][0] = (float)Math.cos(angle) * distance;
            hillData[i][1] = (float)Math.sin(angle) * distance * 0.72f;
            hillData[i][2] = 8f + r.nextFloat() * 14f;
        }
        for (int i = 0; i < groundPatchData.length; i++) {
            float x = -MAP_HALF_X + r.nextFloat() * MAP_HALF_X * 2f;
            float z = -MAP_HALF_Z + r.nextFloat() * MAP_HALF_Z * 2f;
            groundPatchData[i][0] = x;
            groundPatchData[i][1] = z;
            groundPatchData[i][2] = 4f + r.nextFloat() * 11f;
            groundPatchData[i][3] = r.nextFloat();
        }
    }

    private void createResources() {
        Random r = new Random(83921L);
        String savedFood = prefs.getString("foodNodes", "");
        String[] foodAmounts = savedFood.isEmpty() ? new String[0] : savedFood.split(",");
        for (int i = 0; i < foodNodes.length; i++) {
            float x, z;
            int attempts = 0;
            do {
                x = -MAP_HALF_X + 7f + r.nextFloat() * (MAP_HALF_X * 2f - 14f);
                z = -MAP_HALF_Z + 7f + r.nextFloat() * (MAP_HALF_Z * 2f - 14f);
                attempts++;
            } while (Math.abs(z - riverCenterZ(x)) < 6f && attempts < 60);
            ResourceNode node = new ResourceNode(x, z, 12f + r.nextFloat() * 9f, 0.13f);
            if (i < foodAmounts.length) {
                try { node.amount = Math.max(0f, Math.min(node.maxAmount, Float.parseFloat(foodAmounts[i]))); }
                catch (NumberFormatException ignored) { }
            }
            foodNodes[i] = node;
        }
        String savedOre = prefs.getString("oreNodes", "");
        String[] oreAmounts = savedOre.isEmpty() ? new String[0] : savedOre.split(",");
        for (int i = 0; i < oreNodes.length; i++) {
            float x = -MAP_HALF_X + 8f + r.nextFloat() * (MAP_HALF_X * 2f - 16f);
            float z = -MAP_HALF_Z + 8f + r.nextFloat() * (MAP_HALF_Z * 2f - 16f);
            ResourceNode node = new ResourceNode(x, z, 18f + r.nextFloat() * 18f, 0.015f);
            if (i < oreAmounts.length) {
                try { node.amount = Math.max(0f, Math.min(node.maxAmount, Float.parseFloat(oreAmounts[i]))); }
                catch (NumberFormatException ignored) { }
            }
            oreNodes[i] = node;
        }
    }

    private float riverCenterZ(float x) {
        return 0.17f * x + 5.1f * (float)Math.sin(x * 0.034f) + 2.2f * (float)Math.sin(x * 0.091f + 0.7f);
    }

    private float terrainHeight(float x, float z) {
        float naturalRelief = 0.75f * (float)Math.sin(x * 0.031f) * (float)Math.cos(z * 0.037f)
            + 0.42f * (float)Math.sin((x + z) * 0.061f)
            + 0.26f * (float)Math.cos(z * 0.092f - x * 0.025f)
            + 0.18f * (float)Math.sin(x * 0.17f + z * 0.13f);
        // Flatten the riverbed so the water ribbon stays visible above the terrain.
        float riverFade = Math.min(1f, Math.abs(z - riverCenterZ(x)) / 6f);
        return naturalRelief * riverFade;
    }

    private void chooseTarget(Agent a) {
        float x, z;
        int attempts = 0;
        do {
            x = (random.nextFloat() * 2f - 1f) * (MAP_HALF_X - 5f);
            z = (random.nextFloat() * 2f - 1f) * (MAP_HALF_Z - 5f);
            attempts++;
        } while (Math.abs(z - riverCenterZ(x)) < 5f && attempts < 40);
        a.targetX = x;
        a.targetZ = z;
        a.targetNode = -1;
        a.state = "Исследует";
    }

    private void chooseAgentGoal(Agent a) {
        if (a.thirst > 48f) {
            a.state = "Ищет воду";
            a.targetX = Math.max(-MAP_HALF_X + 3f, Math.min(MAP_HALF_X - 3f, a.x));
            a.targetZ = riverCenterZ(a.targetX);
            a.targetNode = -1;
            return;
        }
        if (a.hunger > 46f) {
            int best = -1;
            float bestDistance = Float.MAX_VALUE;
            for (int i = 0; i < foodNodes.length; i++) {
                ResourceNode node = foodNodes[i];
                if (node == null || node.amount < 0.8f) continue;
                float dx = node.x - a.x, dz = node.z - a.z;
                float d = dx * dx + dz * dz;
                if (d < bestDistance) { bestDistance = d; best = i; }
            }
            if (best >= 0) {
                a.targetNode = best;
                a.targetX = foodNodes[best].x;
                a.targetZ = foodNodes[best].z;
                a.state = "Ищет пищу";
                return;
            }
        }
        if (a.fatigue > 82f) {
            a.state = "Отдыхает";
            a.targetX = a.x;
            a.targetZ = a.z;
            a.targetNode = -1;
            return;
        }
        if ((a.id + day) % 4 == 0) {
            int best = -1;
            float bestDistance = Float.MAX_VALUE;
            for (int i = 0; i < oreNodes.length; i++) {
                ResourceNode node = oreNodes[i];
                if (node == null || node.amount < 1f) continue;
                float dx = node.x - a.x, dz = node.z - a.z;
                float d = dx * dx + dz * dz;
                if (d < bestDistance) { bestDistance = d; best = i; }
            }
            if (best >= 0 && bestDistance < 900f) {
                a.targetNode = best;
                a.targetX = oreNodes[best].x;
                a.targetZ = oreNodes[best].z;
                a.state = "Добывает руду";
                return;
            }
        }
        chooseTarget(a);
        a.state = a.job.equals("Собиратель") ? "Собирает" :
            a.job.equals("Охотник") ? "Разведывает лес" :
            a.job.equals("Ремесленник") ? "Ищет материалы" :
            a.job.equals("Маг") ? "Изучает магию" : "Исследует";
    }

    private void updateAgent(Agent a, float dt) {
        a.hunger = Math.min(100f, a.hunger + dt * 0.52f);
        a.thirst = Math.min(100f, a.thirst + dt * 0.92f);
        a.actionTimer = Math.max(0f, a.actionTimer - dt);
        a.aiTimer -= dt;

        boolean performingAction = ("Ест".equals(a.state) || "Работает".equals(a.state)) && a.actionTimer > 0f;
        if (a.aiTimer <= 0f && !performingAction) {
            chooseAgentGoal(a);
            a.aiTimer = 0.55f + (a.id % 5) * 0.12f;
        }

        if ("Отдыхает".equals(a.state)) {
            a.fatigue = Math.max(0f, a.fatigue - dt * 9f);
            a.animation += dt * 0.35f;
            if (a.fatigue < 28f) chooseAgentGoal(a);
        } else {
            float dx = a.targetX - a.x;
            float dz = a.targetZ - a.z;
            float distance = (float)Math.sqrt(dx * dx + dz * dz);
            if (distance > 0.72f) {
                float repelX = 0f, repelZ = 0f;
                for (Agent other : agents) {
                    if (other == a) continue;
                    float sx = a.x - other.x, sz = a.z - other.z;
                    float d2 = sx * sx + sz * sz;
                    if (d2 > 0.0001f && d2 < 0.72f) {
                        float inv = 1f / (float)Math.sqrt(d2);
                        repelX += sx * inv;
                        repelZ += sz * inv;
                    }
                }
                float moveX = dx / distance + repelX * 0.11f;
                float moveZ = dz / distance + repelZ * 0.11f;
                float len = (float)Math.sqrt(moveX * moveX + moveZ * moveZ);
                if (len > 0.001f) { moveX /= len; moveZ /= len; }
                float pace = (0.62f + (a.race % 3) * 0.055f) * (1f - a.fatigue * 0.0025f);
                float step = Math.min(distance, dt * pace);
                a.x = Math.max(-MAP_HALF_X + 2f, Math.min(MAP_HALF_X - 2f, a.x + moveX * step));
                a.z = Math.max(-MAP_HALF_Z + 2f, Math.min(MAP_HALF_Z - 2f, a.z + moveZ * step));
                a.facing = (float)Math.atan2(moveX, moveZ);
                a.fatigue = Math.min(100f, a.fatigue + dt * 0.65f);
                a.animation += dt * 5.2f;
            } else {
                if ("Ищет воду".equals(a.state)) {
                    a.thirst = Math.max(0f, a.thirst - dt * 30f);
                    if (a.thirst < 12f) chooseAgentGoal(a);
                } else if ("Ищет пищу".equals(a.state)) {
                    if (a.actionTimer <= 0f && a.targetNode >= 0 && a.targetNode < foodNodes.length) {
                        ResourceNode node = foodNodes[a.targetNode];
                        if (node != null && node.amount >= 0.8f) {
                            node.amount = Math.max(0f, node.amount - 1.1f);
                            a.hunger = Math.max(0f, a.hunger - 43f);
                            a.food += 1f;
                            a.state = "Ест";
                            a.actionTimer = 3.2f;
                        } else chooseAgentGoal(a);
                    }
                } else if ("Добывает руду".equals(a.state)) {
                    if (a.actionTimer <= 0f && a.targetNode >= 0 && a.targetNode < oreNodes.length) {
                        ResourceNode node = oreNodes[a.targetNode];
                        if (node != null && node.amount >= 1f) {
                            node.amount = Math.max(0f, node.amount - 1f);
                            a.ore += 1f;
                            a.state = "Работает";
                            a.actionTimer = 4f;
                        } else chooseAgentGoal(a);
                    }
                } else if ("Ест".equals(a.state) || "Работает".equals(a.state)) {
                    if (a.actionTimer <= 0f) chooseAgentGoal(a);
                } else {
                    chooseAgentGoal(a);
                }
            }
        }

        if (!"Отдыхает".equals(a.state)) a.fatigue = Math.max(0f, a.fatigue - dt * 0.06f);
        if (a.hunger > 87f) a.health -= dt * (a.hunger - 82f) * 0.035f;
        if (a.thirst > 82f) a.health -= dt * (a.thirst - 78f) * 0.055f;
        if (a.fatigue > 98f) a.health -= dt * 0.3f;
        if (a.age > 85) a.health -= dt * 0.018f;
        a.health = Math.max(0f, Math.min(100f, a.health));
    }

    private void updateSimulation(float dt) {
        float scaled = dt * speed;
        dayProgress += scaled;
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
                    "Путники нашли богатую жилу руды в восточных холмах.",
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
            node.amount = Math.min(node.maxAmount, node.amount + node.regenRate * scaled);
        }
        for (ResourceNode node : oreNodes) if (node != null) {
            node.amount = Math.min(node.maxAmount, node.amount + node.regenRate * scaled);
        }
        for (int i = agents.size() - 1; i >= 0; i--) {
            Agent a = agents.get(i);
            updateAgent(a, scaled);
            if (a.health <= 0f) {
                if (selected == a.id) selected = -1;
                agents.remove(i);
                eventText = "Житель #" + (a.id + 1) + " погиб от истощения. Мир продолжает жить.";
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



    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        GLES20.glClearColor(0.055f, 0.085f, 0.105f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        program = createProgram();
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition");
        matrixLocation = GLES20.glGetUniformLocation(program, "uMVP");
        colorLocation = GLES20.glGetUniformLocation(program, "uColor");
        cube = createCube();
        sphere = createSphere(12, 16);
        cone = createCone(16);
        cylinder = createCylinder(14);
        ring = createRing(36);
        ground = createGround(MAP_HALF_X, MAP_HALF_Z, 128);
        lastFrameNs = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES20.glViewport(0, 0, width, height);
        Matrix.perspectiveM(projection, 0, 46f, (float) width / (float) height, 0.1f, 320f);
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        long now = System.nanoTime();
        float dt = Math.min(0.08f, Math.max(0f, (now - lastFrameNs) / 1_000_000_000f));
        lastFrameNs = now;

        if (!paused) updateSimulation(dt);

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        float horizontal = cameraDistance * (float)Math.cos(cameraPitch);
        float eyeX = cameraX + (float)Math.sin(cameraYaw) * horizontal;
        float eyeY = (float)Math.sin(cameraPitch) * cameraDistance;
        float eyeZ = cameraZ + (float)Math.cos(cameraYaw) * horizontal;
        Matrix.setLookAtM(view, 0,
            eyeX, eyeY, eyeZ,
            cameraX, 0.15f, cameraZ,
            0f, 1f, 0f);
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0);

        drawWorld();

        if (now - lastNotifyNs > 900_000_000L) {
            lastNotifyNs = now;
            notifyListener();
        }
    }

    private void updateSimulation(float dt) {
        float scaled = dt * speed;
        dayProgress += scaled;
        if (dayProgress >= 7f) {
            dayProgress -= 7f;
            day++;
            if (day % 30 == 0) {
                // Until births and deaths are simulated, keep the count tied to real agents.
                population = agents.size();
                String[] events = {
                    "Весенние дожди наполнили ручьи и пробудили новые травы.",
                    "В скалах обнаружены светящиеся кристаллы неизвестного происхождения.",
                    "Следопыты заметили миграцию крупных существ на востоке.",
                    "Небольшая группа нашла безопасный проход через горный хребет.",
                    "Ночью над лесом наблюдали необычное магическое свечение.",
                    "После долгих странствий жители обнаружили богатую охотничью долину."
                };
                eventText = events[random.nextInt(events.length)];
            }
            saveWorld();
        }

        for (Agent a : agents) {
            float dx = a.targetX - a.x;
            float dz = a.targetZ - a.z;
            float distance = (float) Math.sqrt(dx * dx + dz * dz);
            if (distance < 0.18f) {
                chooseTarget(a);
            } else {
                float move = Math.min(distance, scaled * (0.22f + (a.id % 5) * 0.025f));
                a.x += dx / distance * move;
                a.z += dz / distance * move;
            }
            a.animation += scaled * 1.6f;
        }
    }

    private boolean nearCamera(float x, float z) {
        float dx = x - cameraX, dz = z - cameraZ;
        float range = cameraDistance * 0.92f + 18f;
        return dx * dx + dz * dz <= range * range;
    }

    private void drawWorld() {
        draw(ground, 0xff496b4d, 0f, 0f, 0f, 1f, 1f, 1f, 0f);
        int[] patchColors = {0xff57764b, 0xff405d43, 0xff68744d, 0xff746b4b};
        for (float[] patch : groundPatchData) {
            float px = patch[0], pz = patch[1], radius = patch[2];
            if (!nearCamera(px, pz)) continue;
            int color = patchColors[Math.min(3, (int)(patch[3] * 4f))];
            draw(sphere, color, px, terrainHeight(px, pz) + 0.018f, pz,
                radius, 0.035f, radius * (0.55f + patch[3] * 0.35f), patch[3] * 80f);
        }

        // Natural wilderness with distinct resource zones; no prebuilt settlements.
        for (float[] h : hillData) {
            if (!nearCamera(h[0], h[1])) continue;
            float base = terrainHeight(h[0], h[1]);
            draw(cone, 0xff52645c, h[0], base, h[1], h[2] * 0.78f,
                h[2], h[2] * 0.72f, (h[0] + h[1]) * 2.1f);
            draw(cone, 0xff6d796c, h[0] - 1.4f, base + h[2] * 0.50f, h[1] - 0.8f,
                h[2] * 0.38f, h[2] * 0.50f, h[2] * 0.35f, 0f);
        }

        // A winding river follows the terrain across the enlarged map.
        float previousX = -MAP_HALF_X;
        float previousZ = riverCenterZ(previousX);
        for (int i = 1; i <= 30; i++) {
            float nextX = -MAP_HALF_X + (MAP_HALF_X * 2f * i / 30f);
            float nextZ = riverCenterZ(nextX);
            drawStrip(previousX, previousZ, nextX, nextZ, 5.2f, 0xff244e63);
            drawStrip(previousX, previousZ, nextX, nextZ, 3.1f, 0xff438ca7);
            previousX = nextX;
            previousZ = nextZ;
        }



        // Forests are scattered across the map, leaving natural clearings.
        for (float[] t : treeData) {
            float x = t[0];
            if (!nearCamera(x, t[1])) continue;
            float z = t[1];
            float s = t[2];
            float base = terrainHeight(x, z);
            draw(cylinder, 0xff60462f, x, base, z, 0.15f*s, 1.0f*s, 0.15f*s, 0f);
            draw(cone, 0xff244f38, x, base + 0.55f*s, z, 1.05f*s, 2.2f*s, 1.05f*s, 0f);
            draw(cone, 0xff34704a, x, base + 1.20f*s, z, 0.78f*s, 1.65f*s, 0.78f*s, 0f);
        }

        // Stones and small rocky outcrops.
        for (float[] rock : rockData) {
            float x = rock[0];
            if (!nearCamera(x, rock[1])) continue;
            float z = rock[1];
            float s = rock[2];
            draw(sphere, 0xff777b75, x, terrainHeight(x,z) + 0.12f*s,
                z, 0.48f*s, 0.30f*s, 0.38f*s, (x-z)*3f);
        }

        // Sparse magical crystal fields, not buildings or settlements.
        for (int i = 0; i < 12; i++) {
            float x = -44f + i * 8f;
            float z = -26f + (i % 3) * 5.2f;
            float base = terrainHeight(x,z);
            draw(cone, 0xff8069b9, x, base, z, 0.38f, 1.25f, 0.38f, i * 17f);
            draw(cone, 0xffbba5ef, x + 0.30f, base, z + 0.18f,
                0.22f, 0.78f, 0.22f, i * -13f);
        }

        // Renewable food groves and mineral outcrops are visible world objects.
        for (ResourceNode node : foodNodes) {
            if (node == null || node.amount < 0.3f || !nearCamera(node.x, node.z)) continue;
            float base = terrainHeight(node.x, node.z);
            float fullness = node.amount / node.maxAmount;
            draw(sphere, 0xff315f3a, node.x, base + 0.25f, node.z, 0.58f, 0.34f, 0.52f, 0f);
            draw(sphere, 0xff427d43, node.x - 0.25f, base + 0.28f, node.z + 0.10f, 0.30f, 0.24f, 0.28f, 0f);
            draw(sphere, 0xffa53e59, node.x + 0.18f, base + 0.34f + fullness * 0.05f, node.z - 0.12f,
                0.10f, 0.11f, 0.10f, 0f);
        }
        for (ResourceNode node : oreNodes) {
            if (node == null || node.amount < 0.3f || !nearCamera(node.x, node.z)) continue;
            float base = terrainHeight(node.x, node.z);
            draw(cone, 0xff68777b, node.x, base, node.z, 0.62f, 0.85f, 0.56f, node.x * 5f);
            draw(cone, 0xff9babb0, node.x + 0.34f, base, node.z + 0.12f,
                0.36f, 0.58f, 0.32f, node.z * 7f);
        }

        for (Agent a : agents) if (nearCamera(a.x, a.z)) drawAgent(a);
    }

    private void drawAgent(Agent a) {
        float base = terrainHeight(a.x, a.z);
        float walk = (float)Math.sin(a.animation);
        float bob = Math.abs(walk) * 0.045f;
        float h = a.stature;
        float w = a.build;
        float yaw = (float)Math.toDegrees(a.facing);
        int clothes = RACE_COLORS[a.race];
        int darkClothes = clothes ^ 0x001b1b1b;
        float legSwing = walk * 0.18f;
        float armSwing = -walk * 0.16f;

        draw(sphere, 0x70101915, a.x, base + 0.03f, a.z,
            0.34f*w, 0.026f, 0.27f*w, 0f);
        if (a.id == selected) {
            draw(ring, 0xffffd77b, a.x, base + 0.075f, a.z, 0.82f, 1f, 0.82f, 0f);
        }

        // Separated limbs, boots and layered clothing give each resident a readable silhouette.
        draw(cylinder, 0xff3d342d, a.x - 0.12f*w, base + 0.03f,
            a.z + legSwing, 0.105f*w, 0.36f*h, 0.105f*w, yaw);
        draw(cylinder, 0xff3d342d, a.x + 0.12f*w, base + 0.03f,
            a.z - legSwing, 0.105f*w, 0.36f*h, 0.105f*w, yaw);
        draw(sphere, 0xff282923, a.x - 0.12f*w, base + 0.08f, a.z + legSwing - 0.10f,
            0.13f*w, 0.08f, 0.20f*w, yaw);
        draw(sphere, 0xff282923, a.x + 0.12f*w, base + 0.08f, a.z - legSwing - 0.10f,
            0.13f*w, 0.08f, 0.20f*w, yaw);
        draw(sphere, clothes, a.x, base + 0.68f*h + bob, a.z,
            0.29f*w, 0.39f*h, 0.23f*w, yaw);
        draw(cylinder, 0xff9b794b, a.x, base + 0.42f*h + bob, a.z,
            0.29f*w, 0.065f*h, 0.24f*w, yaw);
        draw(sphere, darkClothes, a.x, base + 0.35f*h + bob, a.z,
            0.25f*w, 0.19f*h, 0.20f*w, yaw);

        draw(sphere, clothes, a.x - 0.30f*w, base + 0.82f*h + bob, a.z + armSwing,
            0.13f*w, 0.17f*h, 0.13f*w, yaw);
        draw(sphere, clothes, a.x + 0.30f*w, base + 0.82f*h + bob, a.z - armSwing,
            0.13f*w, 0.17f*h, 0.13f*w, yaw);
        draw(cylinder, a.skin, a.x - 0.32f*w, base + 0.55f*h + bob, a.z + armSwing,
            0.075f*w, 0.29f*h, 0.075f*w, yaw);
        draw(cylinder, a.skin, a.x + 0.32f*w, base + 0.55f*h + bob, a.z - armSwing,
            0.075f*w, 0.29f*h, 0.075f*w, yaw);
        draw(sphere, a.skin, a.x - 0.32f*w, base + 0.51f*h + bob, a.z + armSwing,
            0.085f*w, 0.085f*h, 0.085f*w, yaw);
        draw(sphere, a.skin, a.x + 0.32f*w, base + 0.51f*h + bob, a.z - armSwing,
            0.085f*w, 0.085f*h, 0.085f*w, yaw);

        draw(sphere, a.skin, a.x, base + 1.08f*h + bob, a.z,
            0.17f*h, 0.18f*h, 0.16f*h, yaw);
        draw(sphere, a.hair, a.x, base + 1.20f*h + bob, a.z + 0.025f,
            0.18f*h, 0.085f*h, 0.17f*h, yaw);
        draw(sphere, 0xff292a27, a.x - 0.065f*h, base + 1.10f*h + bob, a.z - 0.145f*h,
            0.022f*h, 0.026f*h, 0.014f*h, yaw);
        draw(sphere, 0xff292a27, a.x + 0.065f*h, base + 1.10f*h + bob, a.z - 0.145f*h,
            0.022f*h, 0.026f*h, 0.014f*h, yaw);

        if (a.race == 1 || a.race == 4) {
            draw(cone, a.skin, a.x - 0.15f*h, base + 1.08f*h + bob,
                a.z, 0.055f*h, 0.23f*h, 0.055f*h, -20f + yaw);
            draw(cone, a.skin, a.x + 0.15f*h, base + 1.08f*h + bob,
                a.z, 0.055f*h, 0.23f*h, 0.055f*h, 20f + yaw);
        }
        if (a.race == 3) {
            draw(cone, 0xffd8d0bb, a.x - 0.09f*h, base + 0.96f*h + bob,
                a.z - 0.13f*h, 0.045f*h, 0.12f*h, 0.045f*h, yaw);
            draw(cone, 0xffd8d0bb, a.x + 0.09f*h, base + 0.96f*h + bob,
                a.z - 0.13f*h, 0.045f*h, 0.12f*h, 0.045f*h, yaw);
        }
        if (a.race == 5) {
            draw(sphere, 0x706d9fdb, a.x, base + 0.68f*h + bob, a.z,
                0.35f*w, 0.48f*h, 0.29f*w, 0f);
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

    private void draw(Mesh mesh, int color, float x, float y, float z,
                      float sx, float sy, float sz, float rotationY) {
        if (mesh == null || program == 0) return;
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, x, y, z);
        if (rotationY != 0f) Matrix.rotateM(model, 0, rotationY, 0f, 1f, 0f);
        Matrix.scaleM(model, 0, sx, sy, sz);
        Matrix.multiplyMM(mvp, 0, viewProjection, 0, model, 0);

        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(matrixLocation, 1, false, mvp, 0);
        GLES20.glUniform4f(colorLocation,
            ColorPart.red(color), ColorPart.green(color), ColorPart.blue(color), ColorPart.alpha(color));
        mesh.vertices.position(0);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT, false, 12, mesh.vertices);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount);
        GLES20.glDisableVertexAttribArray(positionLocation);
    }

    private int createProgram() {
        String vertex =
            "attribute vec4 aPosition;\n" +
            "uniform mat4 uMVP;\n" +
            "void main(){ gl_Position = uMVP * aPosition; }";
        String fragment =
            "precision mediump float;\n" +
            "uniform vec4 uColor;\n" +
            "void main(){ gl_FragColor = uColor; }";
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

    private Mesh createGround(float rx, float rz, int segments) {
        ArrayList<Float> v = new ArrayList<>();
        float stepX = (2f * rx) / segments;
        float stepZ = (2f * rz) / segments;
        float[][][] points = new float[segments + 1][segments + 1][3];
        for (int z = 0; z <= segments; z++) {
            for (int x = 0; x <= segments; x++) {
                float wx = -rx + x * stepX;
                float wz = -rz + z * stepZ;
                points[z][x][0] = wx;
                points[z][x][1] = terrainHeight(wx, wz);
                points[z][x][2] = wz;
            }
        }
        for (int z = 0; z < segments; z++) {
            for (int x = 0; x < segments; x++) {
                float[] p00 = points[z][x];
                float[] p10 = points[z][x+1];
                float[] p01 = points[z+1][x];
                float[] p11 = points[z+1][x+1];
                addTriangle(v, p00, p01, p10);
                addTriangle(v, p10, p01, p11);
            }
        }
        return mesh(v);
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

    private void notifyListener() {
        Listener target = listener;
        if (target != null) {
            target.onWorldChanged(day, population, eventText, selectedDescription());
        }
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
        if (width <= 0 || height <= 0 || !Matrix.invertM(inverseViewProjection, 0, viewProjection, 0)) return;
        float nx = 2f * sx / width - 1f;
        float ny = 1f - 2f * sy / height;

        tempPoint[0] = nx; tempPoint[1] = ny; tempPoint[2] = -1f; tempPoint[3] = 1f;
        Matrix.multiplyMV(nearPoint, 0, inverseViewProjection, 0, tempPoint, 0);
        tempPoint[2] = 1f;
        Matrix.multiplyMV(farPoint, 0, inverseViewProjection, 0, tempPoint, 0);
        for (int i = 0; i < 3; i++) {
            nearPoint[i] /= nearPoint[3];
            farPoint[i] /= farPoint[3];
        }
        float dx = farPoint[0] - nearPoint[0];
        float dy = farPoint[1] - nearPoint[1];
        float dz = farPoint[2] - nearPoint[2];
        if (Math.abs(dy) < 0.0001f) return;
        float t = -nearPoint[1] / dy;
        if (t < 0f) return;
        float wx = nearPoint[0] + dx * t;
        float wz = nearPoint[2] + dz * t;

        int best = -1;
        float bestDistance = 2.2f * 2.2f;
        for (Agent a : agents) {
            float ex = a.x - wx;
            float ez = a.z - wz;
            float d = ex*ex + ez*ez;
            if (d < bestDistance) {
                bestDistance = d;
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
                        cameraDistance = Math.max(24f, Math.min(210f, cameraDistance));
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
                if (!touchMoved) selectAt(x, y);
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
        float hunger = 24f;
        float thirst = 22f;
        float fatigue = 12f;
        float health = 100f;
        float food = 0f;
        float ore = 0f;
        float aiTimer;
        float actionTimer;
        float facing;
        int targetNode = -1;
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
            this.female = (id % 2 == 0);
            this.aiTimer = 0.25f + (id % 7) * 0.11f;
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
        final int vertexCount;
        Mesh(FloatBuffer vertices, int vertexCount) {
            this.vertices = vertices;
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
