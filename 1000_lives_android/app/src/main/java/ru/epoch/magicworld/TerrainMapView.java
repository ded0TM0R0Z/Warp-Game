package ru.epoch.magicworld;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.view.MotionEvent;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.Item;
import ru.epoch.magicworld.rpg.ItemCatalog;
import ru.epoch.magicworld.rpg.RpgProfile;

/**
 * Map-only renderer. All terrain, vegetation, banks and water are baked once into static VBOs.
 * The frame loop performs only camera math, chunk frustum tests and draw calls.
 */
public final class TerrainMapView extends GLSurfaceView implements GLSurfaceView.Renderer {
    public interface LoadListener {
        void onProgress(int percentage, String stage);
        void onReady();
    }

    public interface TrainingListener { void onTrainingStatusChanged(String status); }

    public interface ResidentSelectionListener {
        void onResidentSelected(ResidentProfile resident, ResidentDecisionEngine.Goal goal,
                                float relationship);
        void onSelectionCleared();
    }

    public interface PlayerHarvestListener {
        void onHarvest(String message, boolean success);
    }

    private final LoadListener loadListener;
    private volatile ResidentSelectionListener residentSelectionListener;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private volatile boolean loadCompleted;

    private MapLabelView labelView;
    private TrainingListener labelMessage;
    private MapLabels labels = new MapLabels();
    private volatile boolean showLocations, showPeople;

    void setLabelView(MapLabelView view, TrainingListener message) {
        labelView = view;
        labelMessage = message;
    }

    void setLayer(boolean locations, boolean enabled) {
        if (locations) showLocations = enabled;
        else showPeople = enabled;
        requestRender();
    }

    private void updateLabels() {
        if (labelView == null) return;
        float density = getResources().getDisplayMetrics().density;
        boolean fp = firstPersonEnabled;
        labels.begin(viewProjection, width/density, height/density, fp);
        if (!cameraTransitionActive && showLocations) {
            for (AttributeTrainingZones.Zone site : AttributeTrainingZones.all()) {
                float dx = site.x - playerX, dz = site.z - playerZ;
                if (fp && dx*dx + dz*dz > 55*55) continue;
                labels.project(site.name, fp ? site.detail : null, -1, site.x,
                    renderedTerrainHeight(site.x, site.z) + (fp ? 3f : 1f), site.z);
            }
        }
        if (!cameraTransitionActive && !fp && showPeople && residentSimulation != null) {
            float alpha = residentSimulation.interpolationAlpha();
            for (ResidentProfile person : residentSimulation.residentsView()) {
                if (!person.isAlive()) continue;
                float x = person.renderX(alpha), z = person.renderZ(alpha);
                labels.project(person.name(), null, person.id(), x, renderedTerrainHeight(x,z)+1f, z);
            }
        }
        labels = labelView.publish(labels);
    }

    private void handleMapTap(float x, float y) {
        if (firstPersonEnabled || cameraTransitionActive) return;
        MapLabels.Label label = labelView == null ? null : labelView.hit(x,y);
        if (label != null && label.resident < 0 && showLocations) {
            for (AttributeTrainingZones.Zone site : AttributeTrainingZones.all())
                if (site.name.equals(label.text)) labelMessage.onTrainingStatusChanged(site.name + " · " + site.detail);
            return;
        }
        long id = label != null && showPeople ? label.resident : -1;
        queueEvent(() -> pickResidentAt(x,y,id));
    }

    public void setResidentSelectionListener(ResidentSelectionListener listener) {
        residentSelectionListener = listener;
    }

    public void setPlayerTraining(RpgCharacter character, TrainingListener listener) {
        playerCharacter = character;
        trainingListener = listener;
        lastTrainingUiStatus = "";
        attributeTrainingSystem.resetRealtimeAnchor();
    }

    private void updateAttributeTraining(long realtimeNowMs) {
        RpgCharacter character = playerCharacter;
        if (character == null || !playerPositionInitialized || !character.isAlive()) {
            attributeTrainingSystem.resetRealtimeAnchor();
            return;
        }
        AttributeTrainingSystem.Update update = attributeTrainingSystem.update(
            playerX, playerZ, realtimeNowMs, character);
        if (!update.status.equals(lastTrainingUiStatus) || update.experienceAwarded > 0) {
            lastTrainingUiStatus = update.status;
            TrainingListener listener = trainingListener;
            if (listener != null) {
                String status = update.status;
                uiHandler.post(() -> listener.onTrainingStatusChanged(status));
            }
        }
    }
    private static final float MIN_CAMERA_DISTANCE = 24f;
    private static final float MAX_WALKABLE_GRADE = 0.58f;
    private static final float MAX_STEP_HEIGHT = 0.42f;
    private static final float PLAYER_JUMP_SPEED = 8.0f;
    private static final float PLAYER_GRAVITY = 19.5f;
    private static final float HALF_WIDTH = MapGeography.MAP_WIDTH * 0.5f;
    private static final float HALF_DEPTH = MapGeography.MAP_DEPTH * 0.5f;
    private static final int FLOATS_PER_VERTEX = 10;
    private static final int STRIDE_BYTES = FLOATS_PER_VERTEX * 4;

    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] viewProjection = new float[16];
    private final float[] frustum = new float[24];

    private final float[][] heightMap = new float[MapGeography.GRID_CELLS_Z + 1][MapGeography.GRID_CELLS_X + 1];
    private final float[][] normalX = new float[MapGeography.GRID_CELLS_Z + 1][MapGeography.GRID_CELLS_X + 1];
    private final float[][] normalY = new float[MapGeography.GRID_CELLS_Z + 1][MapGeography.GRID_CELLS_X + 1];
    private final float[][] normalZ = new float[MapGeography.GRID_CELLS_Z + 1][MapGeography.GRID_CELLS_X + 1];
    private final BiomeMap.Biome[][] biomeMap = new BiomeMap.Biome[MapGeography.GRID_CELLS_Z + 1][MapGeography.GRID_CELLS_X + 1];

    private Chunk[] chunks;
    private GpuMesh bankMesh;
    private GpuMesh waterMesh;
    private static final int ANIMAL_MODEL_COUNT = 4;
    private static final int ANIMAL_RENDER_CAPACITY = 128;

    private static final int MAX_RESIDENTS_RENDERED = 300;
    private final GpuMesh[] animalMeshes = new GpuMesh[ANIMAL_MODEL_COUNT];
    private GpuMesh residentMesh;
    private ResidentSimulationCore residentSimulation;
    private long residentLastUpdateWorldMs = Long.MIN_VALUE;
    private long[] residentPredatorDangerIds;
    private int residentPredatorDangerCount;
    private long residentLastDangerSyncWorldMs = Long.MIN_VALUE;
    private GpuMesh predatorMesh;
    private WildlifeSimulation wildlife;
    private float[] predatorLastX;
    private float[] predatorLastZ;
    private float[] predatorYaw;
    private int predatorPreviousCount;
    private float[] animalLastX;
    private float[] animalLastZ;
    private float[] animalYaw;
    private boolean[] animalYawValid;
    private float[] animalAnimationPhase;
    private int animalPreviousCount;
    private long animalPreviousRenderMs = Long.MIN_VALUE;
    private final float[] animalModel = new float[16];
    private final float[] animalMvp = new float[16];
    private final float[] animalNormalRotation = new float[16];

    private int program;
    private int boundArrayBuffer;
    private int positionAttribute;
    private int normalAttribute;
    private int colorAttribute;
    private int matrixUniform;
    private int normalRotationUniform;
    private int lightUniform;
    private int ambientUniform;
    private int sunIntensityUniform;
    private int tintUniform;

    private static final float[][] ANIMAL_TINTS = {
        {0.78f, 0.66f, 0.48f, 1f},
        {0.48f, 0.32f, 0.22f, 1f},
        {0.62f, 0.64f, 0.60f, 1f},
        {0.72f, 0.46f, 0.29f, 1f}
    };

    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final WorldClock worldClock = new WorldClock(
        SystemClock.elapsedRealtime(), WorldLighting.INITIAL_PHASE);
    private final float[] skyColor = new float[3];
    private final float[] sunDirection = new float[3];
    private final float[] lightLevels = new float[2];
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            requestRender();
            clockHandler.postDelayed(this, firstPersonEnabled || cameraTransitionActive ? 16L : 140L);
        }
    };

    private int width = 1;
    private int height = 1;

    private float cameraX = 0f;
    private float cameraZ = 0f;
    private float cameraYaw = 0f;
    private final float cameraPitch = 0.82f;
    private float cameraDistance = 960f;

    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private float pinchDistance;
    private float twoFingerAngle;
    private boolean moved;
    private boolean multiTouchGesture;
    private volatile boolean firstPersonEnabled;
    private volatile float playerForwardInput;
    private volatile float playerStrafeInput;
    private volatile float playerTurnInput;
    private volatile float playerX;
    private volatile float playerZ;
    private volatile float playerYaw;
    private volatile float playerPitch;
    private volatile boolean jumpRequested;
    private float playerVerticalOffset;
    private float playerVerticalVelocity;
    private long lastPlayerFrameMs = Long.MIN_VALUE;
    private float savedMapDistance = 650f;
    private final FirstPersonCollisionWorld firstPersonCollisions = new FirstPersonCollisionWorld();
    private final java.util.ArrayList<WorldResourceNode> playerResourceNodes = new java.util.ArrayList<>();
    private final Object simulationLock = new Object();
    private int resourceIndex;
    private SharedPreferences legacyNodes;
    private static final long PLAYER_RESOURCE_OWNER_ID = Long.MIN_VALUE + 17L;
    private final AttributeTrainingSystem attributeTrainingSystem = new AttributeTrainingSystem();
    private volatile RpgCharacter playerCharacter;
    private volatile TrainingListener trainingListener;
    private volatile boolean playerPositionInitialized;
    private volatile boolean cameraTransitionActive;
    private boolean cameraTransitionToFirstPerson;
    private long cameraTransitionStartedAtMs;
    private static final long CAMERA_TRANSITION_DURATION_MS = 650L;
    private final float[] cameraTransitionStartEye = new float[3];
    private final float[] cameraTransitionStartTarget = new float[3];
    private final float[] cameraTransitionEndEye = new float[3];
    private final float[] cameraTransitionEndTarget = new float[3];
    private String lastTrainingUiStatus = "";
    private GpuMesh firstPersonHandsMesh;
    private GpuMesh playerAvatarMesh;
    private long lastDynamicCollisionSyncMs = Long.MIN_VALUE;
    private volatile boolean playerSpawnNeedsResolve;

    public TerrainMapView(Context context) {
        this(context, null);
    }

    public TerrainMapView(Context context, LoadListener listener) {
        super(context);
        this.loadListener = listener;
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        // The map is static: render only when the camera or surface changes.
        setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
    }

    @Override
    public void onResume() {
        worldClock.reanchor(SystemClock.elapsedRealtime());
        super.onResume();
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
    }

    @Override
    public void onPause() {
        clockHandler.removeCallbacks(clockTick);
        super.onPause();
        attributeTrainingSystem.resetRealtimeAnchor();
        playerForwardInput=playerStrafeInput=0;
        lastPlayerFrameMs=Long.MIN_VALUE;
    }

    public void setTimeSpeed(float speed) {
        worldClock.setSpeed(speed, SystemClock.elapsedRealtime());
        requestRender();
    }

    public float getTimeSpeed() { return worldClock.getSpeed(); }

    public float getSaveCameraX() { return firstPersonEnabled ? playerX : cameraX; }
    public float getSaveCameraZ() { return firstPersonEnabled ? playerZ : cameraZ; }
    public float getSaveCameraYaw() { return firstPersonEnabled ? playerYaw : cameraYaw; }
    public float getSaveCameraDistance() {
        return firstPersonEnabled ? Math.max(MIN_CAMERA_DISTANCE, savedMapDistance) : Math.max(MIN_CAMERA_DISTANCE, cameraDistance);
    }
    public float getSavePlayerX() { return playerPositionInitialized ? playerX : cameraX; }
    public float getSavePlayerZ() { return playerPositionInitialized ? playerZ : cameraZ; }
    public float getSavePlayerYaw() { return playerPositionInitialized ? playerYaw : cameraYaw; }
    public boolean hasPlayerPosition() { return playerPositionInitialized; }

    public void restoreSavedCamera(float x, float z, float yaw, float distance) {
        restoreSavedCamera(x, z, yaw, distance, x, z, yaw, true);
    }

    public void restoreSavedCamera(float x, float z, float yaw, float distance,
                                   float savedPlayerX, float savedPlayerZ, float savedPlayerYaw,
                                   boolean savedPlayerPositionInitialized) {
        queueEvent(() -> {
            cameraX = Math.max(-HALF_WIDTH + 8f, Math.min(HALF_WIDTH - 8f, x));
            cameraZ = Math.max(-HALF_DEPTH + 8f, Math.min(HALF_DEPTH - 8f, z));
            cameraYaw = yaw;
            cameraDistance = Math.max(MIN_CAMERA_DISTANCE, Math.min(1450f, distance));
            playerX = Math.max(-HALF_WIDTH + FirstPersonCollisionWorld.PLAYER_RADIUS,
                Math.min(HALF_WIDTH - FirstPersonCollisionWorld.PLAYER_RADIUS, savedPlayerX));
            playerZ = Math.max(-HALF_DEPTH + FirstPersonCollisionWorld.PLAYER_RADIUS,
                Math.min(HALF_DEPTH - FirstPersonCollisionWorld.PLAYER_RADIUS, savedPlayerZ));
            playerYaw = savedPlayerYaw;
            playerPositionInitialized = savedPlayerPositionInitialized;
            savedMapDistance = cameraDistance;
            requestRender();
        });
    }

    public void setFirstPersonEnabled(boolean enabled) {
        if (firstPersonEnabled == enabled) return;
        playerForwardInput = 0f;
        playerStrafeInput = 0f;
        playerTurnInput = 0f;
        lastPlayerFrameMs = Long.MIN_VALUE;

        if (enabled) {
            float horizontal = cameraDistance * (float)Math.cos(cameraPitch);
            cameraTransitionStartEye[0] = cameraX + (float)Math.sin(cameraYaw) * horizontal;
            cameraTransitionStartEye[1] = (float)Math.sin(cameraPitch) * cameraDistance;
            cameraTransitionStartEye[2] = cameraZ + (float)Math.cos(cameraYaw) * horizontal;
            cameraTransitionStartTarget[0] = cameraX;
            cameraTransitionStartTarget[1] = 0.1f;
            cameraTransitionStartTarget[2] = cameraZ;

            savedMapDistance = cameraDistance;
            if (!playerPositionInitialized) {
                playerX = cameraX;
                playerZ = cameraZ;
                playerYaw = cameraYaw;
            }
            playerPositionInitialized = true;
            playerSpawnNeedsResolve = true;
            playerPitch = 0f;
            firstPersonEnabled = true;
            cameraTransitionToFirstPerson = true;
        } else {
            float eyeY = MapGeography.walkingHeight(playerX, playerZ) + 1.72f + playerVerticalOffset;
            float pitchCos = (float)Math.cos(playerPitch);
            cameraTransitionStartEye[0] = playerX;
            cameraTransitionStartEye[1] = eyeY;
            cameraTransitionStartEye[2] = playerZ;
            cameraTransitionStartTarget[0] = playerX + (float)Math.sin(playerYaw) * pitchCos;
            cameraTransitionStartTarget[1] = eyeY + (float)Math.sin(playerPitch);
            cameraTransitionStartTarget[2] = playerZ - (float)Math.cos(playerYaw) * pitchCos;

            firstPersonEnabled = false;
            playerVerticalOffset = 0f;
            playerVerticalVelocity = 0f;
            jumpRequested = false;
            cameraX = playerX;
            cameraZ = playerZ;
            cameraYaw = playerYaw;
            cameraDistance = Math.max(MIN_CAMERA_DISTANCE, Math.min(1450f, savedMapDistance));
            float horizontal = cameraDistance * (float)Math.cos(cameraPitch);
            cameraTransitionEndEye[0] = cameraX + (float)Math.sin(cameraYaw) * horizontal;
            cameraTransitionEndEye[1] = (float)Math.sin(cameraPitch) * cameraDistance;
            cameraTransitionEndEye[2] = cameraZ + (float)Math.cos(cameraYaw) * horizontal;
            cameraTransitionEndTarget[0] = cameraX;
            cameraTransitionEndTarget[1] = 0.1f;
            cameraTransitionEndTarget[2] = cameraZ;
            cameraTransitionToFirstPerson = false;
        }

        cameraTransitionStartedAtMs = SystemClock.elapsedRealtime();
        cameraTransitionActive = true;
        requestRender();
    }

    public boolean isFirstPersonEnabled() { return firstPersonEnabled; }
    public float getPlayerX() { return playerX; }
    public float getPlayerZ() { return playerZ; }

    public void respawnAtForest() {
        queueEvent(() -> {
            playerX = PlayerSpawnPoint.X;
            playerZ = PlayerSpawnPoint.Z;
            playerYaw = 0f;
            playerPitch = 0f;
            playerVerticalOffset = 0f;
            playerVerticalVelocity = 0f;
            jumpRequested = false;
            cameraX = playerX;
            cameraZ = playerZ;
            cameraYaw = playerYaw;
            playerForwardInput = 0f;
            playerStrafeInput = 0f;
            playerTurnInput = 0f;
            playerPositionInitialized = true;
            playerSpawnNeedsResolve = true;
            firstPersonEnabled = true;
            cameraTransitionActive = false;
            cameraTransitionToFirstPerson = false;
            lastPlayerFrameMs = Long.MIN_VALUE;
            requestRender();
        });
    }

    public void requestJump() {
        if (firstPersonEnabled) {
            jumpRequested = true;
            requestRender();
        }
    }

    /** Harvests a nearby generated tree, log, rock or ore vein. */
    public void harvestNearestResource(RpgProfile profile, PlayerHarvestListener listener) {
        if (profile == null) {
            if (listener != null) listener.onHarvest("Профиль игрока недоступен.", false);
            return;
        }
        synchronized (simulationLock) {
            WorldResourceNode nearest = null;
            float best = 3.2f*3.2f;
            for (WorldResourceNode n : playerResourceNodes) {
                if (n.amount()<.9999f || n.reservedBy()!=-1) continue;
                float dx=n.x()-playerX, dz=n.z()-playerZ;
                float d=dx*dx+dz*dz;
                if (d<best) { best=d; nearest=n; }
            }
            if (!firstPersonEnabled || nearest==null) {
                postHarvestResult(listener,"Подойдите к дереву, кусту, камню или руде.",false);
                return;
            }
            RpgCharacter c=profile.getCharacter();
            Item item=playerItemFor(nearest.type());
            if (nearest.type()==WorldResourceNode.Type.ORE) {
                int grade=(int)(nearest.id()%5);
                if (grade==0) item=ItemCatalog.get("crystal_shard");
                else if (grade<=3) item=ItemCatalog.get("iron_ore");
            }
            int amount=Math.min((int)Math.floor(nearest.amount()+.0001f),1+c.getStrength()/10);
            if (!nearest.reserve(PLAYER_RESOURCE_OWNER_ID)) return;
            int accepted=profile.getInventory().add(item,amount);
            if (accepted>0) {
                nearest.harvest(PLAYER_RESOURCE_OWNER_ID,accepted);
                c.addTrainingExperience("strength",accepted*45);
                c.addExperience(accepted*3);
            }
            nearest.release(PLAYER_RESOURCE_OWNER_ID);
            postHarvestResult(listener,accepted>0 ? item.getName()+" ×"+accepted+
                " · осталось "+(int)Math.ceil(nearest.amount())+" · +"+accepted*3+" XP"
                : "В сумке нет места",accepted>0);
        }
    }

    String attack(RpgProfile profile,int damage,float reach) {
        synchronized (simulationLock) {
            RpgCharacter c=profile.getCharacter();
            if (!firstPersonEnabled || !c.isAlive() || wildlife==null) return "";
            int xp=wildlife.strike(playerX,playerZ,playerYaw,reach,damage);
            if (xp<0) return "Вне досягаемости";
            c.addTrainingExperience("strength",60);
            if (xp==0) return "Попадание · "+damage+" урона";
            int levels=c.addExperience(xp);
            int meat=profile.getInventory().add(ItemCatalog.get("raw_meat"),1);
            return "+"+xp+" XP"+(meat==1 ? " · мясо ×1" : " · сумка полна")
                +(levels>0 ? " · уровень "+c.getLevel() : "");
        }
    }

    private void postHarvestResult(PlayerHarvestListener listener, String message, boolean success) {
        if (listener != null) uiHandler.post(() -> listener.onHarvest(message, success));
    }

    private static Item playerItemFor(WorldResourceNode.Type type) {
        switch (type) {
            case WOOD: return ItemCatalog.get("wood");
            case STONE: return ItemCatalog.get("stone");
            case ORE: return ItemCatalog.get("copper_ore");
            case FOOD: return ItemCatalog.get("berries");
            default: return null;
        }
    }

    private void resource(FloatBuilder out, int start, WorldResourceNode.Type type,
                          float x, float z, float amount) {
        // Reuse simulation objects across context loss. Building the same deterministic
        // geometry keeps the random stream and the original vertex offsets intact.
        WorldResourceNode node;
        if (resourceIndex < playerResourceNodes.size()) {
            node = playerResourceNodes.get(resourceIndex);
        } else {
            float capacity = Math.max(1f, Math.round(amount));
            float remaining = legacyNodes.getFloat(playerResourceStateKey(type, x, z), capacity);
            node = new WorldResourceNode(10_000_000L + resourceIndex, type, x, z, remaining, capacity);
            playerResourceNodes.add(node);
        }
        resourceIndex++;
        firstPersonCollisions.bindLastStatic(node);
        out.spans.add(new Span(node, start / FLOATS_PER_VERTEX, out.size() / FLOATS_PER_VERTEX));
    }

    private static String playerResourceStateKey(WorldResourceNode.Type type, float x, float z) {
        return "resource_" + type.name() + "_" + Math.round(x * 10f) + "_" + Math.round(z * 10f);
    }

    public void setFirstPersonMove(float forward, float strafe) {
        playerForwardInput = Math.max(-1f, Math.min(1f, forward));
        playerStrafeInput = Math.max(-1f, Math.min(1f, strafe));
    }

    public void setFirstPersonTurn(float direction) {
        playerTurnInput = Math.max(-1f, Math.min(1f, direction));
    }

    private void updatePlayerMovement(long nowMs) {
        if (playerSpawnNeedsResolve) {
            refreshDynamicCollisions(nowMs, true);
            float[] spawn = firstPersonCollisions.findFreePosition(playerX, playerZ);
            playerX = spawn[0];
            playerZ = spawn[1];
            playerSpawnNeedsResolve = false;
        }
        if (lastPlayerFrameMs == Long.MIN_VALUE) {
            lastPlayerFrameMs = nowMs;
            return;
        }
        float dt = Math.max(0f, Math.min(0.05f, (nowMs - lastPlayerFrameMs) / 1000f));
        lastPlayerFrameMs = nowMs;
        playerYaw += playerTurnInput * 1.8f * dt;
        if (jumpRequested && playerVerticalOffset <= 0.001f && playerVerticalVelocity <= 0.001f)
            playerVerticalVelocity = PLAYER_JUMP_SPEED;
        jumpRequested = false;
        if (playerVerticalOffset > 0f || playerVerticalVelocity > 0f) {
            playerVerticalVelocity -= PLAYER_GRAVITY * dt;
            playerVerticalOffset += playerVerticalVelocity * dt;
            if (playerVerticalOffset <= 0f) {
                playerVerticalOffset = 0f;
                playerVerticalVelocity = 0f;
            }
        }
        float forward = playerForwardInput;
        float strafe = playerStrafeInput;
        float magnitude = (float)Math.sqrt(forward * forward + strafe * strafe);
        if (magnitude > 1f) { forward /= magnitude; strafe /= magnitude; }
        float speed = 11f;
        float deltaX = ((float)Math.sin(playerYaw) * forward
            + (float)Math.cos(playerYaw) * strafe) * speed * dt;
        float deltaZ = (-(float)Math.cos(playerYaw) * forward
            + (float)Math.sin(playerYaw) * strafe) * speed * dt;
        float horizontalDistance = (float)Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
        if (horizontalDistance > 0.0001f) {
            float currentGround = MapGeography.walkingHeight(playerX, playerZ);
            float nextGround = MapGeography.walkingHeight(playerX + deltaX, playerZ + deltaZ);
            float rise = nextGround - currentGround;
            float grade = rise > 0f ? rise / horizontalDistance : 0f;
            if (playerVerticalOffset < 0.25f
                    && (rise > MAX_STEP_HEIGHT || grade > MAX_WALKABLE_GRADE)) {
                deltaX = 0f;
                deltaZ = 0f;
            } else if (playerVerticalOffset < 0.25f && rise > 0f) {
                float uphillFactor = 1f / (1f + grade * 1.75f);
                deltaX *= uphillFactor;
                deltaZ *= uphillFactor;
            }
        }
        refreshDynamicCollisions(nowMs, false);
        float[] resolved = firstPersonCollisions.move(
            playerX, playerZ, deltaX, deltaZ, playerVerticalOffset);
        playerX = Math.max(-HALF_WIDTH + FirstPersonCollisionWorld.PLAYER_RADIUS,
            Math.min(HALF_WIDTH - FirstPersonCollisionWorld.PLAYER_RADIUS, resolved[0]));
        playerZ = Math.max(-HALF_DEPTH + FirstPersonCollisionWorld.PLAYER_RADIUS,
            Math.min(HALF_DEPTH - FirstPersonCollisionWorld.PLAYER_RADIUS, resolved[1]));
    }

    private void refreshDynamicCollisions(long nowMs, boolean force) {
        if (!force && lastDynamicCollisionSyncMs != Long.MIN_VALUE
            && nowMs >= lastDynamicCollisionSyncMs
            && nowMs - lastDynamicCollisionSyncMs < 100L) return;
        firstPersonCollisions.beginDynamicUpdate();
        if (wildlife != null) {
            for (int i = 0; i < wildlife.count(); i++) {
                firstPersonCollisions.addDynamicCircle(wildlife.x(i), wildlife.z(i),
                    Math.max(0.30f, wildlife.radius(i) * 0.72f));
            }
            for (int i = 0; i < wildlife.predatorCount(); i++) {
                firstPersonCollisions.addDynamicCircle(wildlife.predatorX(i), wildlife.predatorZ(i),
                    Math.max(0.45f, wildlife.predatorRadius(i) * 0.90f));
            }
        }
        if (residentSimulation != null) {
            java.util.List<ResidentProfile> residents = residentSimulation.residentsView();
            for (int i = 0; i < residents.size(); i++) {
                ResidentProfile resident = residents.get(i);
                if (resident.isAlive()) {
                    firstPersonCollisions.addDynamicCircle(resident.x(), resident.z(), 0.34f);
                }
            }
        }
        lastDynamicCollisionSyncMs = nowMs;
    }

    private void reportLoadProgress(int percentage, String stage) {
        if (loadListener != null) {
            loadListener.onProgress(Math.max(0, Math.min(100, percentage)), stage);
        }
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        boundArrayBuffer = 0;
        loadCompleted = false;
        reportLoadProgress(2, "Подготовка графики");
        GLES20.glClearColor(0.025f, 0.035f, 0.075f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_CULL_FACE);

        program = createProgram();
        positionAttribute = GLES20.glGetAttribLocation(program, "aPosition");
        normalAttribute = GLES20.glGetAttribLocation(program, "aNormal");
        colorAttribute = GLES20.glGetAttribLocation(program, "aColor");
        matrixUniform = GLES20.glGetUniformLocation(program, "uMvp");
        normalRotationUniform = GLES20.glGetUniformLocation(program, "uNormalRotation");
        lightUniform = GLES20.glGetUniformLocation(program, "uLightDirection");
        ambientUniform = GLES20.glGetUniformLocation(program, "uAmbientLight");
        sunIntensityUniform = GLES20.glGetUniformLocation(program, "uSunIntensity");
        tintUniform = GLES20.glGetUniformLocation(program, "uTintColor");

        buildWorldGeometry();
        buildPlayerAvatar();
    }

    private void buildPlayerAvatar() {
        FloatBuilder avatar = new FloatBuilder(2200);
        int jacket = 0xff405b45;
        int skin = 0xffc18d70;
        int trousers = 0xff343b3c;
        int boots = 0xff292d2c;
        appendCylinder(avatar, 0f, 0.34f, 0f, 0.22f, 0.55f, jacket, 10);
        appendSphere(avatar, 0f, 1.02f, 0f, 0.18f, 0.21f, 0.18f, skin, 6, 8);
        appendCylinderBetween(avatar, -0.18f, 0.78f, 0f, -0.31f, 0.28f, 0f,
            0.075f, jacket, 8);
        appendCylinderBetween(avatar, 0.18f, 0.78f, 0f, 0.31f, 0.28f, 0f,
            0.075f, jacket, 8);
        appendSphere(avatar, -0.31f, 0.24f, 0f, 0.075f, 0.09f, 0.075f, skin, 4, 6);
        appendSphere(avatar, 0.31f, 0.24f, 0f, 0.075f, 0.09f, 0.075f, skin, 4, 6);
        appendCylinderBetween(avatar, -0.10f, 0.36f, 0f, -0.12f, 0.07f, 0f,
            0.085f, trousers, 8);
        appendCylinderBetween(avatar, 0.10f, 0.36f, 0f, 0.12f, 0.07f, 0f,
            0.085f, trousers, 8);
        appendSphere(avatar, -0.12f, 0.055f, 0.045f, 0.10f, 0.055f, 0.16f, boots, 4, 7);
        appendSphere(avatar, 0.12f, 0.055f, 0.045f, 0.10f, 0.055f, 0.16f, boots, 4, 7);
        playerAvatarMesh = upload(avatar);
    }

    private void drawPlayerAvatar() {
        if (playerAvatarMesh == null) return;
        Matrix.setIdentityM(animalModel, 0);
        Matrix.translateM(animalModel, 0, playerX,
            MapGeography.walkingHeight(playerX, playerZ), playerZ);
        Matrix.rotateM(animalModel, 0, (float)Math.toDegrees(playerYaw), 0f, 1f, 0f);
        Matrix.multiplyMM(animalMvp, 0, viewProjection, 0, animalModel, 0);
        GLES20.glUniformMatrix4fv(matrixUniform, 1, false, animalMvp, 0);
        Matrix.setIdentityM(animalNormalRotation, 0);
        Matrix.rotateM(animalNormalRotation, 0, (float)Math.toDegrees(playerYaw), 0f, 1f, 0f);
        GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
        GLES20.glUniform4f(tintUniform, 1f, 1f, 1f, 1f);
        drawMesh(playerAvatarMesh);
        GLES20.glUniformMatrix4fv(matrixUniform, 1, false, viewProjection, 0);
        Matrix.setIdentityM(animalNormalRotation, 0);
        GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
    }

    private void buildFirstPersonHands() {
        FloatBuilder hands = new FloatBuilder(1800);
        int sleeve = 0xff34483a;
        int skin = 0xffc18d70;
        appendCylinderBetween(hands, -0.18f, -0.45f, -1.55f,
            -0.09f, -0.24f, -0.92f, 0.075f, sleeve, 10);
        appendCylinderBetween(hands, 0.18f, -0.45f, -1.55f,
            0.09f, -0.24f, -0.92f, 0.075f, sleeve, 10);
        appendSphere(hands, -0.09f, -0.24f, -0.91f, 0.075f, 0.10f, 0.09f, skin, 5, 8);
        appendSphere(hands, 0.09f, -0.24f, -0.91f, 0.075f, 0.10f, 0.09f, skin, 5, 8);
        for (int i = 0; i < 4; i++) {
            float offset = (i - 1.5f) * 0.015f;
            appendCylinderBetween(hands, -0.10f + offset, -0.25f, -0.88f,
                -0.09f + offset, -0.27f, -0.78f, 0.012f, skin, 6);
            appendCylinderBetween(hands, 0.10f - offset, -0.25f, -0.88f,
                0.09f - offset, -0.27f, -0.78f, 0.012f, skin, 6);
        }
        firstPersonHandsMesh = upload(hands);
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES20.glViewport(0, 0, width, height);
        Matrix.perspectiveM(projection, 0, 42f, (float)width / (float)height, 0.2f, 1900f);
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        long realtimeNowMs = SystemClock.elapsedRealtime();
        long worldTimeMs = worldClock.getWorldTimeMs(realtimeNowMs);
        WorldLighting.update(worldTimeMs, skyColor, sunDirection, lightLevels);
        GLES20.glClearColor(skyColor[0], skyColor[1], skyColor[2], 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);

        if (cameraTransitionActive) {
            if (cameraTransitionToFirstPerson && playerSpawnNeedsResolve) {
                updatePlayerMovement(realtimeNowMs);
            }
            float linear = Math.max(0f, Math.min(1f,
                (realtimeNowMs - cameraTransitionStartedAtMs) / (float)CAMERA_TRANSITION_DURATION_MS));
            float blend = linear * linear * (3f - 2f * linear);
            float endEyeX, endEyeY, endEyeZ, endTargetX, endTargetY, endTargetZ;
            if (cameraTransitionToFirstPerson) {
                endEyeX = playerX;
                endEyeY = MapGeography.walkingHeight(playerX, playerZ) + 1.72f + playerVerticalOffset;
                endEyeZ = playerZ;
                float pitchCos = (float)Math.cos(playerPitch);
                endTargetX = endEyeX + (float)Math.sin(playerYaw) * pitchCos;
                endTargetY = endEyeY + (float)Math.sin(playerPitch);
                endTargetZ = endEyeZ - (float)Math.cos(playerYaw) * pitchCos;
            } else {
                endEyeX = cameraTransitionEndEye[0];
                endEyeY = cameraTransitionEndEye[1];
                endEyeZ = cameraTransitionEndEye[2];
                endTargetX = cameraTransitionEndTarget[0];
                endTargetY = cameraTransitionEndTarget[1];
                endTargetZ = cameraTransitionEndTarget[2];
            }
            float eyeX = cameraTransitionStartEye[0]
                + (endEyeX - cameraTransitionStartEye[0]) * blend;
            float eyeY = cameraTransitionStartEye[1]
                + (endEyeY - cameraTransitionStartEye[1]) * blend;
            float eyeZ = cameraTransitionStartEye[2]
                + (endEyeZ - cameraTransitionStartEye[2]) * blend;
            float targetX = cameraTransitionStartTarget[0]
                + (endTargetX - cameraTransitionStartTarget[0]) * blend;
            float targetY = cameraTransitionStartTarget[1]
                + (endTargetY - cameraTransitionStartTarget[1]) * blend;
            float targetZ = cameraTransitionStartTarget[2]
                + (endTargetZ - cameraTransitionStartTarget[2]) * blend;
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ,
                targetX, targetY, targetZ, 0f, 1f, 0f);
            if (linear >= 1f) {
                cameraTransitionActive = false;
                if (cameraTransitionToFirstPerson) lastPlayerFrameMs = Long.MIN_VALUE;
            }
        } else if (firstPersonEnabled) {
            updatePlayerMovement(realtimeNowMs);
            float eyeX = playerX;
            float eyeY = MapGeography.walkingHeight(playerX, playerZ) + 1.72f + playerVerticalOffset;
            float pitchCos = (float)Math.cos(playerPitch);
            float targetX = eyeX + (float)Math.sin(playerYaw) * pitchCos;
            float targetY = eyeY + (float)Math.sin(playerPitch);
            float targetZ = playerZ - (float)Math.cos(playerYaw) * pitchCos;
            Matrix.setLookAtM(view, 0, eyeX, eyeY, playerZ,
                targetX, targetY, targetZ, 0f, 1f, 0f);
        } else {
            float horizontal = cameraDistance * (float)Math.cos(cameraPitch);
            float eyeX = cameraX + (float)Math.sin(cameraYaw) * horizontal;
            float eyeY = (float)Math.sin(cameraPitch) * cameraDistance;
            float eyeZ = cameraZ + (float)Math.cos(cameraYaw) * horizontal;
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ,
                cameraX, 0.1f, cameraZ, 0f, 1f, 0f);
        }
        synchronized (simulationLock) { updateAttributeTraining(realtimeNowMs); }
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0);
        extractFrustum(viewProjection);

        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(matrixUniform, 1, false, viewProjection, 0);
        Matrix.setIdentityM(animalNormalRotation, 0);
        GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
        GLES20.glUniform3f(lightUniform,
            sunDirection[0], sunDirection[1], sunDirection[2]);
        GLES20.glUniform1f(ambientUniform, lightLevels[0]);
        GLES20.glUniform1f(sunIntensityUniform, lightLevels[1]);
        GLES20.glUniform4f(tintUniform, 1f, 1f, 1f, 1f);
        GLES20.glEnableVertexAttribArray(positionAttribute);
        GLES20.glEnableVertexAttribArray(normalAttribute);
        GLES20.glEnableVertexAttribArray(colorAttribute);

        if (chunks != null) {
            for (Chunk chunk : chunks) {
                if (chunk != null && isVisible(chunk)) drawMesh(chunk.mesh);
            }
        }
        drawMesh(bankMesh);
        drawMesh(waterMesh);
        synchronized (simulationLock) {
        drawWildlife(worldTimeMs);
        drawPredators(worldTimeMs);
        drawResidents(worldTimeMs);
        updateLabels();
        }
        if (!firstPersonEnabled && playerPositionInitialized) drawPlayerAvatar();

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        boundArrayBuffer = 0;
        GLES20.glDisableVertexAttribArray(positionAttribute);
        GLES20.glDisableVertexAttribArray(normalAttribute);
        GLES20.glDisableVertexAttribArray(colorAttribute);

        if (!loadCompleted) {
            loadCompleted = true;
            reportLoadProgress(100, "Мир готов");
            if (loadListener != null) loadListener.onReady();
        }
    }

    private void buildWorldGeometry() {
        firstPersonCollisions.clearStatic();
        resourceIndex = 0;
        legacyNodes = getContext().getSharedPreferences("1000_lives_resource_state",Context.MODE_PRIVATE);
        reportLoadProgress(8, "Расчёт высот и биомов");
        buildHeightAndBiomeMaps();
        if (wildlife == null) wildlife = new WildlifeSimulation(MapGeography.SEED);
        for (int i = 0; i < animalMeshes.length; i++) {
            animalMeshes[i] = upload(createAnimalMesh(i));
        }
        predatorMesh = upload(createPredatorMesh());
        residentMesh = upload(createResidentMesh());

        reportLoadProgress(17, "Построение рельефа");
        buildNormals();
        reportLoadProgress(23, "Подготовка лесов и природных объектов");

        chunks = new Chunk[MapGeography.CHUNKS_X * MapGeography.CHUNKS_Z];
        int chunkIndex = 0;
        float chunkWidth = MapGeography.MAP_WIDTH / MapGeography.CHUNKS_X;
        float chunkDepth = MapGeography.MAP_DEPTH / MapGeography.CHUNKS_Z;

        for (int cz = 0; cz < MapGeography.CHUNKS_Z; cz++) {
            for (int cx = 0; cx < MapGeography.CHUNKS_X; cx++) {
                int cellX0 = cx * MapGeography.CHUNK_CELLS_X;
                int cellZ0 = cz * MapGeography.CHUNK_CELLS_Z;
                FloatBuilder vertices = new FloatBuilder(24000);
                appendTerrainChunk(vertices, cellX0, cellZ0);
                appendNaturalDecoration(vertices, cx, cz, cellX0, cellZ0);
                appendAttributeTrainingLandmarks(vertices, cx, cz, chunkWidth, chunkDepth);

                float centerX = -HALF_WIDTH + (cx + 0.5f) * chunkWidth;
                float centerZ = -HALF_DEPTH + (cz + 0.5f) * chunkDepth;
                chunks[chunkIndex++] = new Chunk(
                    upload(vertices), centerX, 7f, centerZ,
                    (float)Math.sqrt(chunkWidth * chunkWidth + chunkDepth * chunkDepth) * 0.5f + 16f
                );
                if (chunkIndex == chunks.length || (chunkIndex & 3) == 0) {
                    int progress = 23 + Math.round(68f * chunkIndex / chunks.length);
                    reportLoadProgress(progress,
                        "Формирование карты " + chunkIndex + " / " + chunks.length);
                }
            }
        }

        if (residentSimulation == null) initializeResidentSimulation();
        // Shore colour is part of the terrain itself. No overlapping bank ribbons are drawn.
        reportLoadProgress(94, "Подготовка рек и озёр");
        FloatBuilder water = new FloatBuilder(16000);
        appendRiver(water, MapGeography.mainRiverCenterline(),
            MapGeography.MAIN_RIVER_HALF_WIDTH, 0);
        appendRiver(water, MapGeography.tributaryCenterline(),
            MapGeography.TRIBUTARY_HALF_WIDTH, 1);
        appendLakes(water);
        bankMesh = null;
        waterMesh = upload(water);
        reportLoadProgress(98, "Загрузка карты в графическую память");
    }


    /** Adds the handcrafted 3D training landmarks to the terrain chunk that owns each site. */
    private void appendAttributeTrainingLandmarks(FloatBuilder out, int chunkX, int chunkZ,
                                                   float chunkWidth, float chunkDepth) {
        float minX = -HALF_WIDTH + chunkX * chunkWidth;
        float maxX = minX + chunkWidth;
        float minZ = -HALF_DEPTH + chunkZ * chunkDepth;
        float maxZ = minZ + chunkDepth;
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            if (zone.x < minX || zone.x >= maxX || zone.z < minZ || zone.z >= maxZ) continue;
            float x=zone.x, z=zone.z;
            float ground=renderedTerrainHeight(x,z);
            switch (zone.id) {
                case "strength_cactus":
                    appendTrainingCactus(out,x,ground,z);
                    break;
                case "strength_forge_stone":
                    appendTrainingSlab(out,x,ground,z);
                    break;
                case "strength_boulder":
                    appendTrainingBoulder(out,x,ground,z);
                    break;
                case "endurance_cliff":
                    appendTrainingCliffMarkers(out,x,ground,z);
                    break;
                case "endurance_quicksand":
                    appendQuicksandPit(out,x,ground,z);
                    break;
                case "endurance_whirlwind":
                    appendTrainingWhirlwind(out,x,ground,z);
                    break;
                case "endurance_lava":
                    appendLavaTrainingPool(out,x,ground,z);
                    break;
                case "wisdom_mat":
                    appendMeditationMat(out,x,ground,z);
                    break;
                case "wisdom_sakura":
                    appendSakuraTree(out,x,ground,z);
                    break;
                case "wisdom_monolith":
                    appendWisdomMonolith(out,x,ground,z);
                    break;
                default:
                    break;
            }
        }
    }

    private void appendTrainingBoulder(FloatBuilder out,float x,float y,float z) {
        Random r=new Random(0x51A7L);
        appendFacetedBoulder(out,x,y,z,3.8f,3.25f,3.5f,0xff777b73,r);
        appendFacetedBoulder(out,x+2.7f,y,z-1.0f,1.0f,0.9f,0.9f,0xff85877d,r);
        firstPersonCollisions.addStaticCircle(x,z,3.65f);
    }

    private void appendTrainingCactus(FloatBuilder out,float x,float y,float z) {
        Random r=new Random(0xCA7C05L);
        appendCactus(out,x,y,z,2.0f,r);
        appendCactus(out,x-2.0f,y,z+1.4f,0.9f,r);
        appendCactus(out,x+2.1f,y,z-1.2f,1.0f,r);
    }

    private void appendTrainingSlab(FloatBuilder out,float x,float y,float z) {
        int stone=0xff77766e;
        appendFacetedBoulder(out,x,y,z,3.0f,0.58f,2.15f,stone,new Random(0x51ABL));
        appendFacetedBoulder(out,x,y+0.58f,z,2.45f,0.22f,1.65f,0xff918d80,new Random(0x51AC));
        firstPersonCollisions.addStaticCircle(x,z,2.8f);
    }

    private void appendTrainingCliffMarkers(FloatBuilder out,float x,float y,float z) {
        int rock=0xff77796f;
        for(int i=0;i<5;i++) {
            float px=x-4.0f+i*2.0f, pz=z+(i%2==0?1.2f:-1.2f);
            float py=renderedTerrainHeight(px,pz);
            appendFacetedBoulder(out,px,py,pz,0.62f,0.72f,0.58f,rock,new Random(700+i));
            firstPersonCollisions.addStaticCircle(px,pz,0.55f);
        }
    }

    private void appendQuicksandPit(FloatBuilder out,float x,float y,float z) {
        int sand=0xffc7a66c, edge=0xff9f845a, dark=0xff806c4c;
        out.flatTriangle(x-5.0f,y+0.025f,z-3.5f,x+5.0f,y+0.025f,z-3.5f,
            x+5.0f,y+0.025f,z+3.5f,sand);
        out.flatTriangle(x-5.0f,y+0.025f,z-3.5f,x+5.0f,y+0.025f,z+3.5f,
            x-5.0f,y+0.025f,z+3.5f,sand);
        appendCylinder(out,x,y,z,4.7f,0.12f,edge,32);
        for(int i=0;i<4;i++) {
            float rz=-2.2f+i*1.45f;
            appendCylinder(out,x,y+0.035f,z+rz,3.5f-i*0.42f,0.035f,
                i%2==0?0xffb8955f:0xffd2b37d,32);
        }
        appendFacetedBoulder(out,x-5.0f,y,z,0.65f,0.7f,0.65f,dark,new Random(51));
        appendFacetedBoulder(out,x+5.0f,y,z,0.65f,0.7f,0.65f,dark,new Random(52));
    }

    private void appendTrainingWhirlwind(FloatBuilder out,float x,float y,float z) {
        // Overlapping tapered cones create a continuous tilted dust funnel rather than stacked discs.
        appendCone(out,x,y,z,2.35f,2.6f,0xffbda783,12);
        appendCone(out,x+0.28f,y+1.55f,z-0.18f,1.58f,2.65f,0xffd0bd9b,12);
        appendCone(out,x+0.52f,y+3.45f,z-0.32f,0.88f,2.45f,0xffdfcfb3,10);
        appendSphere(out,x+0.62f,y+5.85f,z-0.38f,0.30f,0.48f,0.30f,0xffd7c6a5,3,6);
        for(int i=0;i<5;i++) {
            float a=i*1.256637f;
            float px=x+(float)Math.cos(a)*(1.8f-i*0.18f);
            float pz=z+(float)Math.sin(a)*(1.8f-i*0.18f);
            appendSphere(out,px,y+0.7f+i*0.72f,pz,0.22f,0.20f,0.22f,
                i%2==0?0xffc7b38f:0xffe0cfac,2,5);
        }
    }

    private void appendLavaTrainingPool(FloatBuilder out,float x,float y,float z) {
        int crust=0xff39332f, ember=0xffb84925, lava=0xffff762d, hot=0xffffc15a;
        appendCylinder(out,x,y+0.05f,z,6.4f,0.42f,crust,48);
        appendCylinder(out,x,y+0.18f,z,5.55f,0.10f,ember,48);
        // Polygonal molten surface with alternating hot veins.
        int segments=48;
        for(int i=0;i<segments;i++) {
            double a0=Math.PI*2*i/segments,a1=Math.PI*2*(i+1)/segments;
            float x0=x+(float)Math.cos(a0)*5.35f,z0=z+(float)Math.sin(a0)*5.35f;
            float x1=x+(float)Math.cos(a1)*5.35f,z1=z+(float)Math.sin(a1)*5.35f;
            out.flatTriangle(x,y+0.245f,z,x0,y+0.245f,z0,x1,y+0.245f,z1,
                i%5==0?hot:lava);
        }
        for(int i=0;i<7;i++) {
            float a=i*(float)(Math.PI*2/7);
            float px=x+(float)Math.cos(a)*4.5f,pz=z+(float)Math.sin(a)*4.5f;
            appendSphere(out,px,y+0.32f,pz,0.24f,0.10f,0.34f,hot,2,5);
        }
    }

    private void appendMeditationMat(FloatBuilder out,float x,float y,float z) {
        int mat=0xff76533b, border=0xffc3a16b;
        out.flatTriangle(x-1.3f,y+0.045f,z-0.8f,x+1.3f,y+0.045f,z-0.8f,
            x+1.3f,y+0.045f,z+0.8f,mat);
        out.flatTriangle(x-1.3f,y+0.045f,z-0.8f,x+1.3f,y+0.045f,z+0.8f,
            x-1.3f,y+0.045f,z+0.8f,mat);
        appendCylinder(out,x,y+0.06f,z-0.82f,1.35f,0.055f,border,4);
        appendCylinder(out,x,y+0.06f,z+0.82f,1.35f,0.055f,border,4);
        appendFacetedBoulder(out,x-2.0f,y,z+1.5f,0.42f,0.5f,0.4f,0xff77796f,new Random(63));
    }

    private void appendSakuraTree(FloatBuilder out,float x,float y,float z) {
        int bark=0xff594332, pink=0xffe6a9c2, pale=0xffffd0dc, deep=0xffc982a1;
        appendCylinder(out,x,y,z,0.48f,7.2f,bark,10);
        appendCylinderBetween(out,x,y+4.0f,z,x-2.1f,y+5.4f,z+0.3f,0.24f,bark,8);
        appendCylinderBetween(out,x,y+4.8f,z,x+2.0f,y+5.8f,z-0.4f,0.22f,bark,8);
        appendCylinderBetween(out,x,y+5.7f,z,x-0.9f,y+7.0f,z-1.4f,0.16f,bark,7);
        appendCylinderBetween(out,x,y+5.7f,z,x+1.1f,y+7.1f,z+1.4f,0.16f,bark,7);
        appendSphere(out,x,y+7.5f,z,2.8f,1.65f,2.7f,pink,5,9);
        appendSphere(out,x-2.0f,y+6.2f,z+0.5f,1.55f,1.25f,1.55f,deep,4,8);
        appendSphere(out,x+2.0f,y+6.4f,z-0.6f,1.65f,1.3f,1.55f,pale,4,8);
        appendSphere(out,x+0.2f,y+8.8f,z+0.2f,1.35f,0.85f,1.4f,pale,4,8);
        firstPersonCollisions.addStaticCircle(x,z,0.75f);
    }

    private void appendWisdomMonolith(FloatBuilder out,float x,float y,float z) {
        appendFacetedBoulder(out,x,y,z,1.05f,3.6f,0.85f,0xff626d70,new Random(81));
        appendCylinder(out,x,y+3.45f,z,0.36f,0.10f,0xff9dc2bd,6);
        appendSphere(out,x,y+3.8f,z,0.28f,0.28f,0.28f,0xffb9e2d9,3,6);
        firstPersonCollisions.addStaticCircle(x,z,1.0f);
    }

    private void buildHeightAndBiomeMaps() {
        for (int z = 0; z <= MapGeography.GRID_CELLS_Z; z++) {
            float wz = -HALF_DEPTH + MapGeography.MAP_DEPTH * z / MapGeography.GRID_CELLS_Z;
            for (int x = 0; x <= MapGeography.GRID_CELLS_X; x++) {
                float wx = -HALF_WIDTH + MapGeography.MAP_WIDTH * x / MapGeography.GRID_CELLS_X;
                heightMap[z][x] = MapGeography.terrainHeight(wx, wz);
                biomeMap[z][x] = MapGeography.biomeAt(wx, wz);
            }
        }
    }

    private void buildNormals() {
        float stepX = MapGeography.MAP_WIDTH / MapGeography.GRID_CELLS_X;
        float stepZ = MapGeography.MAP_DEPTH / MapGeography.GRID_CELLS_Z;
        for (int z = 0; z <= MapGeography.GRID_CELLS_Z; z++) {
            int z0 = Math.max(0, z - 1);
            int z1 = Math.min(MapGeography.GRID_CELLS_Z, z + 1);
            for (int x = 0; x <= MapGeography.GRID_CELLS_X; x++) {
                int x0 = Math.max(0, x - 1);
                int x1 = Math.min(MapGeography.GRID_CELLS_X, x + 1);
                float dx = (heightMap[z][x1] - heightMap[z][x0])
                    / Math.max(stepX, (x1 - x0) * stepX);
                float dz = (heightMap[z1][x] - heightMap[z0][x])
                    / Math.max(stepZ, (z1 - z0) * stepZ);
                float nx = -dx, ny = 1f, nz = -dz;
                float inv = 1f / (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
                normalX[z][x] = nx * inv;
                normalY[z][x] = ny * inv;
                normalZ[z][x] = nz * inv;
            }
        }
    }

    private void appendTerrainChunk(FloatBuilder out, int startX, int startZ) {
        for (int z = startZ; z < startZ + MapGeography.CHUNK_CELLS_Z; z++) {
            for (int x = startX; x < startX + MapGeography.CHUNK_CELLS_X; x++) {
                int x1 = x + 1, z1 = z + 1;
                float wx0 = worldX(x), wx1 = worldX(x1);
                float wz0 = worldZ(z), wz1 = worldZ(z1);

                appendTerrainVertex(out, x, z, wx0, wz0);
                appendTerrainVertex(out, x, z1, wx0, wz1);
                appendTerrainVertex(out, x1, z, wx1, wz0);

                appendTerrainVertex(out, x1, z, wx1, wz0);
                appendTerrainVertex(out, x, z1, wx0, wz1);
                appendTerrainVertex(out, x1, z1, wx1, wz1);
            }
        }
    }

    private BiomeMap.Biome sampledBiomeAt(float x, float z) {
        int gx = Math.max(0, Math.min(MapGeography.GRID_CELLS_X,
            Math.round((x + HALF_WIDTH) / MapGeography.MAP_WIDTH * MapGeography.GRID_CELLS_X)));
        int gz = Math.max(0, Math.min(MapGeography.GRID_CELLS_Z,
            Math.round((z + HALF_DEPTH) / MapGeography.MAP_DEPTH * MapGeography.GRID_CELLS_Z)));
        return biomeMap[gz][gx];
    }

    private void appendTerrainVertex(FloatBuilder out, int gx, int gz, float x, float z) {
        float h = heightMap[gz][gx];
        int color = terrainColor(biomeMap[gz][gx], h, x, z, normalY[gz][gx]);
        out.vertex(x, h, z, normalX[gz][gx], normalY[gz][gx], normalZ[gz][gx], color);
    }

    private int terrainColor(BiomeMap.Biome biome, float height, float x, float z, float up) {
        float r, g, b;
        boolean blendsWithDesert = biome == BiomeMap.Biome.DESERT
            || biome == BiomeMap.Biome.PLAINS
            || biome == BiomeMap.Biome.FOREST
            || biome == BiomeMap.Biome.SWAMP;
        float desertInfluence = blendsWithDesert
            ? MapGeography.desertInfluenceAt(x, z) : 0f;
        BiomeMap.Biome paletteBiome = biome == BiomeMap.Biome.DESERT
            ? MapGeography.biomeWithoutDesertAt(x, z) : biome;
        if (paletteBiome == BiomeMap.Biome.DESERT) paletteBiome = BiomeMap.Biome.PLAINS;

        // Alpha encodes the texture family: grass 0.20, transition 0.20-0.36,
        // exposed stone 0.55 and full sand 0.84.
        float surfaceType = 0.20f;
        if (biome == BiomeMap.Biome.MOUNTAINS || biome == BiomeMap.Biome.CANYON) {
            surfaceType = 0.55f;
        } else if (biome == BiomeMap.Biome.RIVERBANK) {
            surfaceType = 0.84f;
        } else if (blendsWithDesert && desertInfluence > 0.001f) {
            float materialBlend = Math.max(0f, Math.min(1f, desertInfluence / 0.94f));
            materialBlend = materialBlend * materialBlend * (3f - 2f * materialBlend);
            surfaceType = desertInfluence >= 0.94f
                ? 0.84f : 0.20f + 0.16f * materialBlend;
        }

        switch (paletteBiome) {
            case MOUNTAINS:
                if (height > 14f) { r = 0.60f; g = 0.61f; b = 0.57f; }
                else if (height > 8f) { r = 0.46f; g = 0.47f; b = 0.42f; }
                else { r = 0.38f; g = 0.40f; b = 0.34f; }
                break;
            case FOREST: r = 0.25f; g = 0.37f; b = 0.23f; break;
            case SWAMP: r = 0.29f; g = 0.38f; b = 0.27f; break;
            case RIVERBANK: r = 0.55f; g = 0.48f; b = 0.35f; break;
            case CANYON: {
                float depth = Math.min(1f,
                    MapGeography.riftDepthAt(x, z) / Math.max(1f, MapGeography.riftDepth()));
                float strata = 0.5f + 0.5f
                    * (float)Math.sin(x * 0.16f + z * 0.11f)
                    * (float)Math.cos(z * 0.13f - x * 0.07f);
                float stoneMix = Math.max(0f, Math.min(1f,
                    0.15f + depth * 0.20f + strata * 0.55f));
                r = 0.43f * (1f - stoneMix) + 0.34f * stoneMix;
                g = 0.31f * (1f - stoneMix) + 0.35f * stoneMix;
                b = 0.22f * (1f - stoneMix) + 0.31f * stoneMix;
                break;
            }
            default: r = 0.39f; g = 0.52f; b = 0.30f; break;
        }

        if (blendsWithDesert && desertInfluence > 0f) {
            float desertBlend = Math.max(0f,
                Math.min(1f, (desertInfluence - 0.025f) / 0.92f));
            desertBlend = desertBlend * desertBlend * (3f - 2f * desertBlend);
            float sandR = 0.66f + 0.018f * (float)Math.sin(x * 0.09f + z * 0.04f);
            float sandG = 0.55f + 0.014f * (float)Math.cos(z * 0.08f);
            float sandB = 0.37f;
            r += (sandR - r) * desertBlend;
            g += (sandG - g) * desertBlend;
            b += (sandB - b) * desertBlend;
        }

        float broadVariation = 0.985f
            + 0.018f * (float)Math.sin(x * 0.052f + z * 0.037f)
            * (float)Math.cos(z * 0.043f - x * 0.029f);
        float slopeShade = 0.84f + 0.16f * Math.max(0f, up);
        float altitudeShade = 1f - Math.max(0f, height) * 0.0025f;
        float shade = broadVariation * slopeShade * altitudeShade;
        if (biome == BiomeMap.Biome.MOUNTAINS && height > 14f) {
            float snow = Math.min(0.20f, (height - 14f) * 0.018f);
            r += snow; g += snow; b += snow;
        }
        return packGroundColor(r * shade, g * shade, b * shade, surfaceType);
    }

    /**
     * Samples the exact piecewise-planar triangle used by the visible terrain mesh.
     * Props placed from MapGeography.terrainHeight() can float above or sink into a
     * grid cell because the rendered ground is interpolated between its grid vertices.
     */
    private float renderedTerrainHeight(float x, float z) {
        float gridX = (x + HALF_WIDTH) / MapGeography.MAP_WIDTH * MapGeography.GRID_CELLS_X;
        float gridZ = (z + HALF_DEPTH) / MapGeography.MAP_DEPTH * MapGeography.GRID_CELLS_Z;
        int cellX = Math.max(0, Math.min(MapGeography.GRID_CELLS_X - 1, (int)Math.floor(gridX)));
        int cellZ = Math.max(0, Math.min(MapGeography.GRID_CELLS_Z - 1, (int)Math.floor(gridZ)));
        float tx = Math.max(0f, Math.min(1f, gridX - cellX));
        float tz = Math.max(0f, Math.min(1f, gridZ - cellZ));

        return MapGeography.interpolateGridCellHeight(
            heightMap[cellZ][cellX],
            heightMap[cellZ][cellX + 1],
            heightMap[cellZ + 1][cellX],
            heightMap[cellZ + 1][cellX + 1],
            tx, tz
        ) - 0.015f;
    }

    private void appendNaturalDecoration(FloatBuilder out, int chunkX, int chunkZ,
                                          int cellX0, int cellZ0) {
        float minX = worldX(cellX0);
        float minZ = worldZ(cellZ0);
        float maxX = worldX(cellX0 + MapGeography.CHUNK_CELLS_X);
        float maxZ = worldZ(cellZ0 + MapGeography.CHUNK_CELLS_Z);
        Random random = new Random(MapGeography.SEED ^ (chunkX * 73856093) ^ (chunkZ * 19349663));

        int treeCount = 0;
        for (int attempt = 0; attempt < 2500 && treeCount < 90; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.FOREST) continue;
            float size = 0.70f + random.nextFloat() * 0.45f;
            appendTree(out, x, renderedTerrainHeight(x, z), z, size, random, BiomeMap.Biome.FOREST);
            treeCount++;
        }

        int meadowTreeCount = 0;
        for (int attempt = 0; attempt < 1100 && meadowTreeCount < 18; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.PLAINS) continue;
            appendTree(out, x, renderedTerrainHeight(x, z), z,
                0.43f + random.nextFloat() * 0.23f, random, BiomeMap.Biome.PLAINS);
            meadowTreeCount++;
        }

        int swampTreeCount = 0;
        for (int attempt = 0; attempt < 1050 && swampTreeCount < 12; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.SWAMP) continue;
            appendTree(out, x, renderedTerrainHeight(x, z), z,
                0.65f + random.nextFloat() * 0.35f, random, BiomeMap.Biome.SWAMP);
            swampTreeCount++;
        }

        int bushCount = 0;
        for (int attempt = 0; attempt < 1550 && bushCount < 68; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            BiomeMap.Biome biome = sampledBiomeAt(x, z);
            if (biome != BiomeMap.Biome.FOREST && biome != BiomeMap.Biome.SWAMP
                && !(biome == BiomeMap.Biome.PLAINS && random.nextFloat() < 0.48f)) continue;
            appendBush(out, x, renderedTerrainHeight(x, z), z,
                0.58f + random.nextFloat() * 0.76f, random);
            bushCount++;
        }

        int rockCount = 0;
        for (int attempt = 0; attempt < 520 && rockCount < 8; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            BiomeMap.Biome biome = sampledBiomeAt(x, z);
            if (biome == BiomeMap.Biome.RIVERBANK || biome == BiomeMap.Biome.CANYON
                || biome == BiomeMap.Biome.DESERT) continue;
            appendRock(out, x, renderedTerrainHeight(x, z), z,
                0.46f + random.nextFloat() * 0.76f, random);
            rockCount++;
        }

        int mountainRockCount = 0;
        for (int attempt = 0; attempt < 380 && mountainRockCount < 7; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.MOUNTAINS) continue;
            appendRock(out, x, renderedTerrainHeight(x, z), z,
                0.82f + random.nextFloat() * 1.15f, random);
            mountainRockCount++;
        }

        // Desert receives angular stones and cacti only: no grass, flowers or leafy bushes.
        int cactusCount = 0;
        for (int attempt = 0; attempt < 820 && cactusCount < 8; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.DESERT) continue;
            appendCactus(out, x, renderedTerrainHeight(x, z), z,
                0.84f + random.nextFloat() * 0.72f, random);
            cactusCount++;
        }

        int desertRockCount = 0;
        for (int attempt = 0; attempt < 680 && desertRockCount < 17; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.DESERT) continue;
            appendDesertRock(out, x, renderedTerrainHeight(x, z), z,
                0.42f + random.nextFloat() * 1.0f, random);
            desertRockCount++;
        }

        int logCount = 0;
        for (int attempt = 0; attempt < 130 && logCount < 2; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            if (sampledBiomeAt(x, z) != BiomeMap.Biome.FOREST) continue;
            appendFallenLog(out, x, renderedTerrainHeight(x, z), z,
                0.72f + random.nextFloat() * 0.72f, random);
            logCount++;
        }

        int flowerCount = 0;
        int grassCount = 0;
        for (int attempt = 0; attempt < 1950 && (flowerCount < 22 || grassCount < 150); attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            BiomeMap.Biome biome = sampledBiomeAt(x, z);
            if (!BiomeMap.supportsGroundCover(biome) && !BiomeMap.supportsFlowers(biome)) continue;
            float ground = renderedTerrainHeight(x, z);
            if (BiomeMap.supportsGroundCover(biome) && grassCount < 150) {
                appendGrassClump(out, x, ground, z, random);
                grassCount++;
            }
            if (BiomeMap.supportsFlowers(biome) && flowerCount < 22
                && random.nextFloat() < 0.60f) {
                appendFlower(out, x, ground, z, random);
                flowerCount++;
            }
        }

        int oreCount = 0;
        for (int attempt = 0; attempt < 360 && oreCount < 2; attempt++) {
            float x = minX + random.nextFloat() * (maxX - minX);
            float z = minZ + random.nextFloat() * (maxZ - minZ);
            BiomeMap.Biome biome = sampledBiomeAt(x, z);
            if (!BiomeMap.supports(biome, BiomeMap.Resource.ORE)) continue;
            appendOreVein(out, x, renderedTerrainHeight(x, z), z,
                0.74f + random.nextFloat() * 0.46f, random);
            oreCount++;
        }

        appendRiftOreForChunk(out, minX, minZ, maxX, maxZ);
    }

    private void appendRiftOreForChunk(FloatBuilder out, float minX, float minZ,
                                       float maxX, float maxZ) {
        // Fixed seed means cluster positions line up across chunk boundaries.
        Random layout = new Random(MapGeography.SEED ^ 0x71f0a123);
        float halfLength = MapGeography.riftHalfLength();
        float acrossLimit = MapGeography.riftFloorHalfWidth() * 0.62f;
        int clusterCount = 7;

        for (int cluster = 0; cluster < clusterCount; cluster++) {
            float centerAlong = (layout.nextFloat() * 1.56f - 0.78f) * halfLength;
            float centerAcross = (layout.nextFloat() * 2f - 1f) * acrossLimit;
            float radiusAlong = (3.4f + layout.nextFloat() * 3.4f)
                * MapGeography.WORLD_SCALE;
            float radiusAcross = (2.1f + layout.nextFloat() * 2.8f)
                * MapGeography.WORLD_SCALE;
            int depositCount = 7 + layout.nextInt(5);

            for (int i = 0; i < depositCount; i++) {
                float angle = layout.nextFloat() * (float)(Math.PI * 2.0);
                float radius = (float)Math.sqrt(layout.nextFloat());
                float along = centerAlong + (float)Math.cos(angle) * radius * radiusAlong;
                float across = centerAcross + (float)Math.sin(angle) * radius * radiusAcross;
                float[] point = MapGeography.riftPointAt(along, across);
                float x = point[0], z = point[1];

                if (x < minX || x >= maxX || z < minZ || z >= maxZ) continue;
                float depth = MapGeography.riftDepthAt(x, z);
                if (depth < MapGeography.riftDepth() * 0.42f) continue;

                float ground = renderedTerrainHeight(x, z);
                Random appearance = new Random(MapGeography.SEED
                    ^ (cluster * 0x45d9f3b) ^ (i * 0x119de1f3));
                appendOreVein(out, x, ground, z,
                    1.05f + appearance.nextFloat() * 0.76f, appearance);
            }
        }
    }

    private void appendTree(FloatBuilder out, float x, float base, float z,
                            float size, Random random, BiomeMap.Biome biome) {
        int start = out.size();
        int selected = TreeSpecies.chooseIndex(biome, random.nextInt(100));
        float collisionRadius = selected == TreeSpecies.SPRUCE ? 0.98f * size
            : (selected == TreeSpecies.PINE ? 0.72f * size
                : (selected == TreeSpecies.WILLOW ? 0.76f * size : 0.22f * size));
        firstPersonCollisions.addStaticCircle(x, z, collisionRadius);
        switch (selected) {
            case TreeSpecies.SPRUCE:
                appendSpruce(out, x, base, z, size, random);
                break;
            case TreeSpecies.OAK:
                appendOak(out, x, base, z, size, random);
                break;
            case TreeSpecies.BIRCH:
                appendBirch(out, x, base, z, size, random);
                break;
            case TreeSpecies.WILLOW:
                appendWillow(out, x, base, z, size, random);
                break;
            default:
                appendPine(out, x, base, z, size, random);
                break;
        }
        resource(out, start, WorldResourceNode.Type.WOOD, x, z, Math.max(2f, 5f * size));
    }

    private void appendSpruce(FloatBuilder out, float x, float base, float z, float size, Random random) {
        float h = TreeSpecies.heightFor(TreeSpecies.SPRUCE, random.nextFloat()) * size;
        float trunk = h * 0.76f;
        int bark = random.nextBoolean() ? 0xff62482f : 0xff76583a;
        int low = random.nextBoolean() ? 0xff244b31 : 0xff2d5937;
        int mid = random.nextBoolean() ? 0xff2f6039 : 0xff386c40;
        int high = random.nextBoolean() ? 0xff477c49 : 0xff54884e;
        appendCylinder(out, x, base, z, 0.145f * size, trunk, bark, 7);
        appendCone(out, x, base + h * 0.13f, z, 1.20f * size, h * 0.47f, low, 9);
        appendCone(out, x, base + h * 0.38f, z, 0.91f * size, h * 0.43f, mid, 9);
        appendCone(out, x, base + h * 0.62f, z, 0.64f * size, h * 0.37f, high, 9);
    }

    private void appendOak(FloatBuilder out, float x, float base, float z,
                           float size, Random random) {
        float h = TreeSpecies.heightFor(TreeSpecies.OAK, random.nextFloat()) * size;
        float trunkHeight = h * 0.66f;
        int bark = random.nextBoolean() ? 0xff684a31 : 0xff79583a;
        int dark = random.nextBoolean() ? 0xff315f37 : 0xff38683b;
        int mid = random.nextBoolean() ? 0xff407546 : 0xff4c8048;
        int light = random.nextBoolean() ? 0xff598d50 : 0xff68945a;
        appendCylinder(out, x, base, z, 0.155f * size, trunkHeight, bark, 7);

        // A broad crown sits directly on the straight trunk; no crooked limb geometry.
        float crownY = base + trunkHeight - 0.12f * size;
        appendSphere(out, x, crownY, z,
            1.02f * size, 0.94f * size, 1.00f * size, dark, 3, 6);
        appendSphere(out, x - 0.62f * size, crownY + 0.12f * size,
            z + 0.08f * size, 0.66f * size, 0.70f * size, 0.65f * size, mid, 3, 6);
        appendSphere(out, x + 0.62f * size, crownY + 0.15f * size,
            z - 0.10f * size, 0.67f * size, 0.72f * size, 0.66f * size, mid, 3, 6);
        appendSphere(out, x + 0.02f * size, crownY + 0.69f * size,
            z + 0.02f * size, 0.62f * size, 0.66f * size, 0.61f * size, light, 3, 6);
    }

    private void appendBirch(FloatBuilder out, float x, float base, float z,
                             float size, Random random) {
        float h = TreeSpecies.heightFor(TreeSpecies.BIRCH, random.nextFloat()) * size;
        float trunkHeight = h * 0.80f;
        float radius = 0.095f * size;
        int bark = random.nextBoolean() ? 0xffc2c0ad : 0xffd0cbb8;
        int leaves = random.nextBoolean() ? 0xff527b48 : 0xff648a53;
        appendCylinder(out, x, base, z, radius, trunkHeight, bark, 7);

        // Keep the characteristic dark horizontal birch rings.
        for (int ring = 0; ring < 3; ring++) {
            float ringY = base + trunkHeight * (0.22f + ring * 0.22f);
            appendCylinder(out, x, ringY, z, radius * 1.055f,
                0.045f * size, 0xff53544b, 7);
        }

        // Broad rounded crown, comparable in volume to the other deciduous trees.
        float crownY = base + trunkHeight - 0.10f * size;
        appendSphere(out, x, crownY, z,
            0.88f * size, 0.90f * size, 0.86f * size, leaves, 3, 6);
        appendSphere(out, x - 0.48f * size, crownY - 0.10f * size,
            z + 0.12f * size, 0.60f * size, 0.62f * size, 0.58f * size,
            adjustColor(leaves, 0.91f), 3, 6);
        appendSphere(out, x + 0.47f * size, crownY - 0.08f * size,
            z - 0.10f * size, 0.61f * size, 0.64f * size, 0.59f * size,
            adjustColor(leaves, 1.06f), 3, 6);
        appendSphere(out, x + 0.02f * size, crownY + 0.48f * size,
            z + 0.02f * size, 0.62f * size, 0.66f * size, 0.60f * size,
            adjustColor(leaves, 1.03f), 3, 6);
    }

    private void appendWillow(FloatBuilder out, float x, float base, float z,
                              float size, Random random) {
        float h = TreeSpecies.heightFor(TreeSpecies.WILLOW, random.nextFloat()) * size;
        float trunkHeight = h * 0.66f;
        int bark = random.nextBoolean() ? 0xff5d4934 : 0xff73553b;
        int dark = random.nextBoolean() ? 0xff345d38 : 0xff3e6c3e;
        int light = random.nextBoolean() ? 0xff668b4c : 0xff789657;
        appendCylinder(out, x, base, z, 0.145f * size, trunkHeight, bark, 7);

        // Willow leaves form one low, rounded silhouette instead of separate hanging branches.
        float crownY = base + trunkHeight - 0.08f * size;
        appendSphere(out, x, crownY, z,
            1.12f * size, 0.72f * size, 1.08f * size, dark, 3, 6);
        appendSphere(out, x - 0.53f * size, crownY - 0.05f * size,
            z + 0.06f * size, 0.56f * size, 0.58f * size, 0.55f * size,
            light, 3, 6);
        appendSphere(out, x + 0.51f * size, crownY - 0.04f * size,
            z - 0.08f * size, 0.57f * size, 0.59f * size, 0.55f * size,
            adjustColor(dark, 1.08f), 3, 6);
    }

    private void appendPine(FloatBuilder out, float x, float base, float z,
                            float size, Random random) {
        float h = TreeSpecies.heightFor(TreeSpecies.PINE, random.nextFloat()) * size;
        float trunkHeight = h * 0.76f;
        int bark = random.nextBoolean() ? 0xff684a31 : 0xff78573a;
        int needles = random.nextBoolean() ? 0xff294e36 : 0xff315b3d;
        int upper = random.nextBoolean() ? 0xff3d7146 : 0xff4b7f4b;
        appendCylinder(out, x, base, z, 0.105f * size, trunkHeight, bark, 7);
        appendCone(out, x, base + h * 0.18f, z,
            0.78f * size, h * 0.76f, needles, 9);
        appendCone(out, x, base + h * 0.53f, z,
            0.43f * size, h * 0.39f, upper, 8);
    }

    private void appendBush(FloatBuilder out, float x, float base, float z,
                            float size, Random random) {
        int start = out.size();
        int dark = random.nextBoolean() ? 0xff315f37 : 0xff386a3b;
        int light = random.nextBoolean() ? 0xff4c7e45 : 0xff5b8b4d;
        appendSphere(out, x, base + 0.43f * size, z,
            0.62f * size, 0.48f * size, 0.56f * size, dark, 3, 6);
        appendSphere(out, x - 0.34f * size, base + 0.38f * size, z + 0.12f * size,
            0.40f * size, 0.40f * size, 0.40f * size, light, 3, 5);
        appendSphere(out, x + 0.35f * size, base + 0.39f * size, z - 0.10f * size,
            0.42f * size, 0.40f * size, 0.41f * size, dark, 3, 5);
        firstPersonCollisions.addStaticCircle(x, z, 0.78f * size, 0.90f * size);
        appendSphere(out,x,base+.88f*size,z,.10f*size,.09f*size,.10f*size,0xffa7273c,3,5);
        resource(out, start, WorldResourceNode.Type.FOOD, x, z, 4f);
    }

    private void appendRock(FloatBuilder out, float x, float base, float z,
                            float size, Random random) {
        int start = out.size();
        int color = random.nextBoolean() ? 0xff777b73 : 0xff85877d;
        appendFacetedBoulder(out, x, base, z,
            0.70f * size, 0.58f * size, 0.62f * size, color, random);
        firstPersonCollisions.addStaticCircle(x, z, 0.72f * size, 0.62f * size);
        resource(out, start, WorldResourceNode.Type.STONE, x, z, Math.max(2f, 4f * size));
    }

    private void appendFacetedBoulder(FloatBuilder out, float x, float base, float z,
                                      float radiusX, float height, float radiusZ,
                                      int baseColor, Random random) {
        final int sides = 6;
        float[] lx = new float[sides], ly = new float[sides], lz = new float[sides];
        float[] ux = new float[sides], uy = new float[sides], uz = new float[sides];
        for (int i = 0; i < sides; i++) {
            float angle = (float)(Math.PI * 2.0 * i / sides)
                + (random.nextFloat() - 0.5f) * 0.16f;
            float c = (float)Math.cos(angle), s = (float)Math.sin(angle);
            float lowerScale = 0.82f + random.nextFloat() * 0.34f;
            float upperScale = 0.48f + random.nextFloat() * 0.30f;
            lx[i] = x + c * radiusX * lowerScale;
            ly[i] = base + height * random.nextFloat() * 0.07f;
            lz[i] = z + s * radiusZ * lowerScale;
            ux[i] = x + c * radiusX * upperScale + (random.nextFloat() - 0.5f) * radiusX * 0.18f;
            uy[i] = base + height * (0.48f + random.nextFloat() * 0.22f);
            uz[i] = z + s * radiusZ * upperScale + (random.nextFloat() - 0.5f) * radiusZ * 0.18f;
        }
        float topX = x + (random.nextFloat() - 0.5f) * radiusX * 0.30f;
        float topZ = z + (random.nextFloat() - 0.5f) * radiusZ * 0.30f;
        float topY = base + height;

        for (int i = 0; i < sides; i++) {
            int next = (i + 1) % sides;
            int tone = markStoneColor(adjustColor(baseColor, 0.82f + random.nextFloat() * 0.30f));
            out.triangleUnflipped(
                lx[i], ly[i], lz[i], ux[i], uy[i], uz[i],
                ux[next], uy[next], uz[next], tone);
            out.triangleUnflipped(
                lx[i], ly[i], lz[i], ux[next], uy[next], uz[next],
                lx[next], ly[next], lz[next],
                markStoneColor(adjustColor(baseColor, 0.78f + random.nextFloat() * 0.32f)));
            out.triangleUnflipped(
                ux[i], uy[i], uz[i], topX, topY, topZ,
                ux[next], uy[next], uz[next],
                markStoneColor(adjustColor(baseColor, 0.90f + random.nextFloat() * 0.32f)));
        }
    }

    private void appendCactus(FloatBuilder out, float x, float base, float z,
                              float size, Random random) {
        firstPersonCollisions.addStaticCircle(x, z, 0.42f * size);
        float height = (2.20f + random.nextFloat() * 1.15f) * size;
        int green = random.nextBoolean() ? 0xff54724a : 0xff607d50;
        int light = 0xff70865a;
        appendTaperedCylinder(out, x, base, z,
            0.22f * size, 0.15f * size, height, green, 10, random);

        if (random.nextBoolean()) {
            float side = random.nextBoolean() ? 1f : -1f;
            float jointY = base + height * (0.42f + random.nextFloat() * 0.10f);
            float armX = x + side * 0.38f * size;
            appendCylinderBetween(out,
                x + side * 0.10f * size, jointY, z,
                armX, jointY + 0.08f * size, z,
                0.145f * size, green, 8);
            appendTaperedCylinder(out, armX, jointY + 0.04f * size, z,
                0.145f * size, 0.105f * size, height * 0.34f, light, 8, random);
            appendSphere(out, x + side * 0.18f * size, jointY + 0.04f * size, z,
                0.15f * size, 0.15f * size, 0.15f * size, green, 3, 5);

            if (random.nextFloat() < 0.48f) {
                float otherSide = -side;
                float secondY = base + height * 0.62f;
                float secondX = x + otherSide * 0.31f * size;
                appendCylinderBetween(out,
                    x + otherSide * 0.09f * size, secondY, z,
                    secondX, secondY + 0.06f * size, z,
                    0.11f * size, green, 7);
                appendTaperedCylinder(out, secondX, secondY + 0.03f * size, z,
                    0.11f * size, 0.075f * size, height * 0.24f, light, 7, random);
            }
        }
    }

    private void appendTaperedCylinder(FloatBuilder out, float x, float base, float z,
                                       float bottomRadius, float topRadius, float height,
                                       int color, int segments, Random random) {
        float topY = base + height;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
            float bx0 = x + c0 * bottomRadius, bz0 = z + s0 * bottomRadius;
            float bx1 = x + c1 * bottomRadius, bz1 = z + s1 * bottomRadius;
            float tx0 = x + c0 * topRadius, tz0 = z + s0 * topRadius;
            float tx1 = x + c1 * topRadius, tz1 = z + s1 * topRadius;
            float nx0 = c0, nz0 = s0, nx1 = c1, nz1 = s1;
            int faceColor = (i & 1) == 0 ? color : adjustColor(color, 1.07f);
            out.vertex(bx0, base, bz0, nx0, 0.10f, nz0, faceColor);
            out.vertex(tx0, topY, tz0, nx0, 0.10f, nz0, faceColor);
            out.vertex(tx1, topY, tz1, nx1, 0.10f, nz1, faceColor);
            out.vertex(bx0, base, bz0, nx0, 0.10f, nz0, faceColor);
            out.vertex(tx1, topY, tz1, nx1, 0.10f, nz1, faceColor);
            out.vertex(bx1, base, bz1, nx1, 0.10f, nz1, faceColor);
            out.flatTriangle(x, topY, z,
                x + c1 * topRadius, topY, z + s1 * topRadius,
                x + c0 * topRadius, topY, z + s0 * topRadius,
                adjustColor(color, 0.90f));
        }
    }

    private void appendCylinderBetween(FloatBuilder out,
                                       float ax, float ay, float az,
                                       float bx, float by, float bz,
                                       float radius, int color, int segments) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float length = Math.max(0.0001f, (float)Math.sqrt(dx * dx + dy * dy + dz * dz));
        dx /= length; dy /= length; dz /= length;

        float rx = 0f, ry = 1f, rz = 0f;
        if (Math.abs(dy) > 0.90f) { rx = 1f; ry = 0f; }
        float ux = dy * rz - dz * ry;
        float uy = dz * rx - dx * rz;
        float uz = dx * ry - dy * rx;
        float uLength = Math.max(0.0001f, (float)Math.sqrt(ux * ux + uy * uy + uz * uz));
        ux /= uLength; uy /= uLength; uz /= uLength;
        float vx = dy * uz - dz * uy;
        float vy = dz * ux - dx * uz;
        float vz = dx * uy - dy * ux;

        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
            float n0x = ux * c0 + vx * s0, n0y = uy * c0 + vy * s0, n0z = uz * c0 + vz * s0;
            float n1x = ux * c1 + vx * s1, n1y = uy * c1 + vy * s1, n1z = uz * c1 + vz * s1;
            float a0x = ax + n0x * radius, a0y = ay + n0y * radius, a0z = az + n0z * radius;
            float b0x = bx + n0x * radius, b0y = by + n0y * radius, b0z = bz + n0z * radius;
            float a1x = ax + n1x * radius, a1y = ay + n1y * radius, a1z = az + n1z * radius;
            float b1x = bx + n1x * radius, b1y = by + n1y * radius, b1z = bz + n1z * radius;
            out.vertex(a0x, a0y, a0z, n0x, n0y, n0z, color);
            out.vertex(b0x, b0y, b0z, n0x, n0y, n0z, color);
            out.vertex(b1x, b1y, b1z, n1x, n1y, n1z, color);
            out.vertex(a0x, a0y, a0z, n0x, n0y, n0z, color);
            out.vertex(b1x, b1y, b1z, n1x, n1y, n1z, color);
            out.vertex(a1x, a1y, a1z, n1x, n1y, n1z, color);
        }
    }

    private void appendDesertRock(FloatBuilder out, float x, float base, float z,
                                  float size, Random random) {
        int start = out.size();
        firstPersonCollisions.addStaticCircle(x, z, 0.68f * size, 0.48f * size);
        int color = random.nextBoolean() ? 0xff9a8058 : 0xffad9166;
        appendFacetedBoulder(out, x, base, z,
            0.66f * size, 0.42f * size, 0.58f * size, color, random);
        resource(out, start, WorldResourceNode.Type.STONE, x, z, Math.max(2f, 3f * size));
    }

    private void appendOreVein(FloatBuilder out, float x, float base, float z,
                               float size, Random random) {
        int start = out.size();
        firstPersonCollisions.addStaticCircle(x, z, 0.60f * size, 0.82f * size);
        int host = random.nextBoolean() ? 0xff4f5551 : 0xff5d625d;
        appendFacetedBoulder(out, x, base, z,
            0.56f * size, 0.30f * size, 0.50f * size, host, random);
        int[] minerals = {0xff67838a, 0xffa07b55, 0xff71818d, 0xff7c8b72};
        int count = 4 + random.nextInt(3);
        for (int i = 0; i < count; i++) {
            float ox = (random.nextFloat() - 0.5f) * 0.62f * size;
            float oz = (random.nextFloat() - 0.5f) * 0.58f * size;
            float crystalBase = base + 0.10f * size;
            float radius = 0.10f + random.nextFloat() * 0.09f;
            float crystalHeight = (0.36f + random.nextFloat() * 0.42f) * size;
            appendCrystal(out, x + ox, crystalBase, z + oz,
                radius * size, crystalHeight, minerals[random.nextInt(minerals.length)], random);
        }
        resource(out, start, WorldResourceNode.Type.ORE, x, z, Math.max(2f, 3f * size));
    }

    private void appendCrystal(FloatBuilder out, float x, float base, float z,
                               float radius, float height, int color, Random random) {
        final int sides = 5;
        float leanX = (random.nextFloat() - 0.5f) * radius * 0.75f;
        float leanZ = (random.nextFloat() - 0.5f) * radius * 0.75f;
        float[] lx = new float[sides], lz = new float[sides];
        float[] ux = new float[sides], uz = new float[sides];
        for (int i = 0; i < sides; i++) {
            float angle = (float)(Math.PI * 2.0 * i / sides);
            float c = (float)Math.cos(angle), s = (float)Math.sin(angle);
            lx[i] = x + c * radius;
            lz[i] = z + s * radius;
            ux[i] = x + leanX + c * radius * 0.58f;
            uz[i] = z + leanZ + s * radius * 0.58f;
        }
        float lowerY = base;
        float upperY = base + height * 0.64f;
        float tipX = x + leanX * 1.55f;
        float tipZ = z + leanZ * 1.55f;
        float tipY = base + height;
        for (int i = 0; i < sides; i++) {
            int next = (i + 1) % sides;
            out.triangleUnflipped(
                lx[i], lowerY, lz[i], ux[i], upperY, uz[i],
                ux[next], upperY, uz[next], adjustColor(color, 0.90f + random.nextFloat() * 0.20f));
            out.triangleUnflipped(
                lx[i], lowerY, lz[i], ux[next], upperY, uz[next],
                lx[next], lowerY, lz[next], adjustColor(color, 0.82f + random.nextFloat() * 0.18f));
            out.triangleUnflipped(
                ux[i], upperY, uz[i], tipX, tipY, tipZ,
                ux[next], upperY, uz[next], adjustColor(color, 1.03f + random.nextFloat() * 0.18f));
        }
    }

    private void appendFallenLog(FloatBuilder out, float x, float base, float z,
                                 float size, Random random) {
        int start = out.size();
        float angle = random.nextFloat() * (float)(Math.PI * 2.0);
        float dx = (float)Math.cos(angle) * 1.55f * size;
        float dz = (float)Math.sin(angle) * 1.55f * size;
        float y = base + 0.16f * size;
        firstPersonCollisions.addStaticCapsule(x - dx, z - dz, x + dx, z + dz,
            0.13f * size, 0.42f * size);
        int bark = random.nextBoolean() ? 0xff654b35 : 0xff76583c;
        appendCylinderBetween(out, x - dx, y, z - dz, x + dx, y + 0.04f * size, z + dz,
            0.13f * size, bark, 7);
        if (random.nextFloat() < 0.55f) {
            appendCylinderBetween(out, x + dx * 0.10f, y + 0.07f * size, z + dz * 0.10f,
                x + dx * 0.52f, y + 0.34f * size, z + dz * 0.52f,
                0.055f * size, adjustColor(bark, 1.12f), 5);
        }
        resource(out, start, WorldResourceNode.Type.WOOD, x, z, Math.max(2f, 2.5f * size));
    }

    private static int adjustColor(int color, float factor) {
        int r = Math.max(0, Math.min(255, Math.round(((color >> 16) & 255) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((color >> 8) & 255) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((color & 255) * factor)));
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    private void appendFlower(FloatBuilder out, float x, float base, float z, Random random) {
        int[] petals = {0xffe6d39a, 0xffd7a6a8, 0xffe8e0c7, 0xffb5a2c2};
        int petal = petals[random.nextInt(petals.length)];
        float stemHeight = 0.24f + random.nextFloat() * 0.16f;
        appendCylinder(out, x, base, z, 0.025f, stemHeight, 0xff668047, 4);
        appendSphere(out, x, base + stemHeight, z,
            0.075f, 0.065f, 0.075f, petal, 4, 6);
    }

    private void appendGrassClump(FloatBuilder out, float x, float base, float z, Random random) {
        for (int i = 0; i < 3; i++) {
            float angle = random.nextFloat() * (float)(Math.PI * 2.0);
            float dx = (float)Math.cos(angle);
            float dz = (float)Math.sin(angle);
            float sideX = -dz * 0.05f;
            float sideZ = dx * 0.05f;
            float lean = 0.07f + random.nextFloat() * 0.06f;
            float h = 0.18f + random.nextFloat() * 0.14f;
            float tx = x + dx * lean;
            float tz = z + dz * lean;
            int color = i == 0 ? 0xff698648 : 0xff829953;
            out.triangle(
                x - sideX, base, z - sideZ,
                x + sideX, base, z + sideZ,
                tx, base + h, tz, color);
        }
    }

    private void appendCylinder(FloatBuilder out, float x, float base, float z,
                                float radius, float height, int color, int segments) {
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            float x0 = (float)Math.cos(a0), z0 = (float)Math.sin(a0);
            float x1 = (float)Math.cos(a1), z1 = (float)Math.sin(a1);
            float yTop = base + height;
            float ax = x + x0 * radius, az = z + z0 * radius;
            float bx = x + x1 * radius, bz = z + z1 * radius;
            float nx0 = x0, nz0 = z0, nx1 = x1, nz1 = z1;
            out.vertex(ax, base, az, nx0, 0f, nz0, color);
            out.vertex(ax, yTop, az, nx0, 0f, nz0, color);
            out.vertex(bx, yTop, bz, nx1, 0f, nz1, color);
            out.vertex(ax, base, az, nx0, 0f, nz0, color);
            out.vertex(bx, yTop, bz, nx1, 0f, nz1, color);
            out.vertex(bx, base, bz, nx1, 0f, nz1, color);
        }
    }

    private void appendCone(FloatBuilder out, float x, float base, float z,
                            float radius, float height, int color, int segments) {
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
            float slope = radius / Math.max(0.01f, height);
            float n0 = 1f / (float)Math.sqrt(c0 * c0 + slope * slope + s0 * s0);
            float n1 = 1f / (float)Math.sqrt(c1 * c1 + slope * slope + s1 * s1);
            float ax = x + c0 * radius, az = z + s0 * radius;
            float bx = x + c1 * radius, bz = z + s1 * radius;
            float tx = x, tz = z, ty = base + height;

            out.vertex(ax, base, az, c0 * n0, slope * n0, s0 * n0, color);
            out.vertex(tx, ty, tz, (c0 + c1) * 0.5f, 0.72f, (s0 + s1) * 0.5f, color);
            out.vertex(bx, base, bz, c1 * n1, slope * n1, s1 * n1, color);
        }
    }

    private void appendSphere(FloatBuilder out, float x, float y, float z,
                              float rx, float ry, float rz, int color, int rings, int sectors) {
        for (int ring = 0; ring < rings; ring++) {
            double lat0 = -Math.PI * 0.5 + Math.PI * ring / rings;
            double lat1 = -Math.PI * 0.5 + Math.PI * (ring + 1) / rings;
            for (int sector = 0; sector < sectors; sector++) {
                double lon0 = Math.PI * 2.0 * sector / sectors;
                double lon1 = Math.PI * 2.0 * (sector + 1) / sectors;
                appendSphereTriangle(out, x, y, z, rx, ry, rz, color, lat0, lon0, lat1, lon0, lat1, lon1);
                appendSphereTriangle(out, x, y, z, rx, ry, rz, color, lat0, lon0, lat1, lon1, lat0, lon1);
            }
        }
    }

    private void appendSphereTriangle(FloatBuilder out, float cx, float cy, float cz,
                                      float rx, float ry, float rz, int color,
                                      double la, double loa, double lb, double lob,
                                      double lc, double loc) {
        appendSphereVertex(out, cx, cy, cz, rx, ry, rz, color, la, loa);
        appendSphereVertex(out, cx, cy, cz, rx, ry, rz, color, lb, lob);
        appendSphereVertex(out, cx, cy, cz, rx, ry, rz, color, lc, loc);
    }

    private void appendSphereVertex(FloatBuilder out, float cx, float cy, float cz,
                                    float rx, float ry, float rz, int color,
                                    double latitude, double longitude) {
        float nx = (float)(Math.cos(latitude) * Math.cos(longitude));
        float ny = (float)Math.sin(latitude);
        float nz = (float)(Math.cos(latitude) * Math.sin(longitude));
        out.vertex(cx + nx * rx, cy + ny * ry, cz + nz * rz,
            nx, ny, nz, color);
    }

    private void appendRiver(FloatBuilder water, float[][] line,
                             float halfWidth, int riverId) {
        int riverColor = riverId == 0 ? 0xff397fa5 : 0xff428cac;
        for (int i = 0; i < line.length - 1; i++) {
            float[] p0 = line[Math.max(0, i - 1)];
            float[] p1 = line[i];
            float[] p2 = line[i + 1];
            float[] p3 = line[Math.min(line.length - 1, i + 2)];
            float tx = p2[0] - p1[0] + (p3[0] - p0[0]) * 0.22f;
            float tz = p2[1] - p1[1] + (p3[1] - p0[1]) * 0.22f;
            float length = Math.max(0.001f, (float)Math.sqrt(tx * tx + tz * tz));
            float nx = -tz / length;
            float nz = tx / length;

            float t0 = i / (float)(line.length - 1);
            float t1 = (i + 1) / (float)(line.length - 1);
            float width0 = halfWidth * (riverId == 0 ? 1f : 1f + 0.33f * t0 * t0);
            float width1 = halfWidth * (riverId == 0 ? 1f : 1f + 0.33f * t1 * t1);
            float y0 = MapGeography.riverSurfaceHeight(riverId, t0);
            float y1 = MapGeography.riverSurfaceHeight(riverId, t1);

            appendWaterQuad(water,
                p1[0] + nx * width0, p1[1] + nz * width0,
                p1[0] - nx * width0, p1[1] - nz * width0,
                p2[0] - nx * width1, p2[1] - nz * width1,
                p2[0] + nx * width1, p2[1] + nz * width1,
                y0, y1, riverColor);
        }
    }

    private void appendWaterQuad(FloatBuilder out,
                                 float ax, float az, float bx, float bz,
                                 float cx, float cz, float dx, float dz,
                                 float y0, float y1, int color) {
        out.triangle(ax, y0, az, bx, y0, bz, cx, y1, cz, color);
        out.triangle(ax, y0, az, cx, y1, cz, dx, y1, dz, color);
    }

    private void appendLakes(FloatBuilder water) {
        float[][] lakes = MapGeography.lakes();
        for (int lakeIndex = 0; lakeIndex < lakes.length; lakeIndex++) {
            float[] lake = lakes[lakeIndex];
            float cx = lake[0], cz = lake[1], rx = lake[2] * 0.94f, rz = lake[3] * 0.94f;
            float surface = MapGeography.lakeSurfaceHeight(lakeIndex);
            int segments = 80;
            int color = lakeIndex == 0 ? 0xff397fa0 : 0xff4289a7;
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2.0 * i / segments;
                double a1 = Math.PI * 2.0 * (i + 1) / segments;
                float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
                float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
                float edge0x = cx + c0 * rx, edge0z = cz + s0 * rz;
                float edge1x = cx + c1 * rx, edge1z = cz + s1 * rz;
                water.flatTriangle(cx, surface, cz,
                    edge0x, surface, edge0z,
                    edge1x, surface, edge1z, color);
            }
        }
    }

    private GpuMesh upload(FloatBuilder builder) {
        if (builder.size() == 0) return null;
        int floatCount = builder.size();
        FloatBuffer buffer = builder.toDirectBuffer();

        int[] ids = new int[1];
        GLES20.glGenBuffers(1, ids, 0);
        if (ids[0] == 0) return null;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0]);
        boundArrayBuffer = ids[0];
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, floatCount * 4, buffer, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        boundArrayBuffer = 0;
        GpuMesh mesh = new GpuMesh(ids[0], floatCount / FLOATS_PER_VERTEX);
        if (!builder.spans.isEmpty()) mesh.spans = builder.spans.toArray(new Span[0]);
        return mesh;
    }

    private void drawMesh(GpuMesh mesh) {
        if (mesh == null || mesh.vertexBuffer == 0 || mesh.vertexCount <= 0) return;
        if (boundArrayBuffer != mesh.vertexBuffer) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, mesh.vertexBuffer);
            boundArrayBuffer = mesh.vertexBuffer;
        }
        GLES20.glVertexAttribPointer(positionAttribute, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0);
        GLES20.glVertexAttribPointer(normalAttribute, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 12);
        GLES20.glVertexAttribPointer(colorAttribute, 4, GLES20.GL_FLOAT, false, STRIDE_BYTES, 24);
        int start = 0;
        if (mesh.spans != null) for (Span span : mesh.spans) {
            if (!span.node.isDepleted()) continue;
            if (span.first > start) GLES20.glDrawArrays(GLES20.GL_TRIANGLES, start, span.first-start);
            start = span.end;
        }
        if (start < mesh.vertexCount) GLES20.glDrawArrays(GLES20.GL_TRIANGLES, start, mesh.vertexCount-start);
    }

    private void drawWildlife(long realtimeNowMs) {
        if (wildlife == null) return;
        wildlife.update(realtimeNowMs);
        int count = wildlife.count();
        ensureAnimalRenderBuffers(wildlife, count);
        float frameSeconds = animalPreviousRenderMs == Long.MIN_VALUE ? 0.14f
            : Math.max(0.001f, Math.min(0.25f, (realtimeNowMs - animalPreviousRenderMs) / 1000f));
        animalPreviousRenderMs = realtimeNowMs;
        float turnBlend = 1f - (float)Math.exp(-9f * frameSeconds);

        for (int i = 0; i < count; i++) {
            float x = wildlife.x(i);
            float z = wildlife.z(i);
            float radius = wildlife.radius(i);
            float dx = x - animalLastX[i];
            float dz = z - animalLastZ[i];
            if (dx * dx + dz * dz > 0.0004f) {
                float targetYaw = (float)Math.atan2(dz, dx);
                if (!animalYawValid[i]) {
                    animalYaw[i] = targetYaw;
                    animalYawValid[i] = true;
                } else {
                    float angleDelta = targetYaw - animalYaw[i];
                    while (angleDelta > Math.PI) angleDelta -= (float)(Math.PI * 2.0);
                    while (angleDelta < -Math.PI) angleDelta += (float)(Math.PI * 2.0);
                    animalYaw[i] += angleDelta * turnBlend;
                }
            }
            animalLastX[i] = x;
            animalLastZ[i] = z;
            float ground = renderedTerrainHeight(x, z);
            if (!isSphereVisible(x, ground + radius * 0.85f, z, radius * 2.0f)) continue;

            boolean walking = wildlife.state(i) == WildlifeSimulation.WANDERING
                || wildlife.state(i) == WildlifeSimulation.ALERT;
            float bob = walking
                ? 0.022f * (float)Math.sin(realtimeNowMs * 0.012f + animalAnimationPhase[i])
                : 0.006f * (float)Math.sin(realtimeNowMs * 0.003f + animalAnimationPhase[i]);
            float rotationDegrees = (float)-Math.toDegrees(animalYaw[i]);
            Matrix.setIdentityM(animalModel, 0);
            Matrix.translateM(animalModel, 0, x, ground + bob, z);
            Matrix.rotateM(animalModel, 0, rotationDegrees, 0f, 1f, 0f);
            Matrix.setRotateM(animalNormalRotation, 0, rotationDegrees, 0f, 1f, 0f);
            GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
            Matrix.scaleM(animalModel, 0, radius, radius, radius);
            Matrix.multiplyMM(animalMvp, 0, viewProjection, 0, animalModel, 0);
            GLES20.glUniformMatrix4fv(matrixUniform, 1, false, animalMvp, 0);

            int modelIndex = (wildlife.colorIndex(i)%animalMeshes.length+animalMeshes.length)%animalMeshes.length;
            GpuMesh model = animalMeshes[modelIndex];
            if (model == null) continue;
            float[] tint = ANIMAL_TINTS[modelIndex];
            GLES20.glUniform4f(tintUniform, tint[0], tint[1], tint[2], tint[3]);
            drawMesh(model);
        }
        Matrix.setIdentityM(animalNormalRotation, 0);
        GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
        GLES20.glUniform4f(tintUniform, 1f, 1f, 1f, 1f);
    }

    /**
     * Allocate render state in chunks instead of reallocating on every birth/death.
     * The simulation currently caps wildlife below this renderer capacity.
     */
    private void ensureAnimalRenderBuffers(WildlifeSimulation simulation, int count) {
        if (animalLastX == null) {
            int capacity = Math.max(ANIMAL_RENDER_CAPACITY, count);
            animalLastX = new float[capacity];
            animalLastZ = new float[capacity];
            animalYaw = new float[capacity];
            animalYawValid = new boolean[capacity];
            animalAnimationPhase = new float[capacity];
            for (int i = 0; i < capacity; i++) {
                animalYaw[i] = (float)(i * 2.3999632);
                animalAnimationPhase[i] = (float)(i * 2.3999632);
                if (i < count) {
                    animalLastX[i] = simulation.x(i);
                    animalLastZ[i] = simulation.z(i);
                }
            }
            animalPreviousCount = count;
        } else if (count > animalLastX.length) {
            int capacity = Math.max(count, animalLastX.length * 2);
            animalLastX = java.util.Arrays.copyOf(animalLastX, capacity);
            animalLastZ = java.util.Arrays.copyOf(animalLastZ, capacity);
            animalYaw = java.util.Arrays.copyOf(animalYaw, capacity);
            animalYawValid = java.util.Arrays.copyOf(animalYawValid, capacity);
            animalAnimationPhase = java.util.Arrays.copyOf(animalAnimationPhase, capacity);
            for (int i = animalPreviousCount; i < capacity; i++) {
                animalYaw[i] = (float)(i * 2.3999632);
                animalAnimationPhase[i] = (float)(i * 2.3999632);
                animalYawValid[i] = false;
            }
        }
        if (count < animalPreviousCount) {
            // Dead entries are compacted by the simulation; reset cached positions after index shifts.
            for (int i = 0; i < count; i++) {
                animalLastX[i] = simulation.x(i);
                animalLastZ[i] = simulation.z(i);
                animalYawValid[i] = false;
            }
        } else if (count > animalPreviousCount) {
            for (int i = animalPreviousCount; i < count; i++) {
                animalLastX[i] = simulation.x(i);
                animalLastZ[i] = simulation.z(i);
                animalYawValid[i] = false;
            }
        }
        animalPreviousCount = count;
    }
    /** Four shared low-poly silhouettes; every animal remains one draw call. */
    private FloatBuilder createAnimalMesh(int species) {
        FloatBuilder mesh = new FloatBuilder(12000);
        float bodyX = species == 1 ? 0.68f : (species == 2 ? 0.56f : 0.62f);
        float bodyY = species == 1 ? 0.34f : (species == 3 ? 0.25f : 0.29f);
        float bodyZ = species == 1 ? 0.37f : (species == 2 ? 0.30f : 0.27f);
        float legHeight = species == 1 ? 0.17f : (species == 0 ? 0.27f : 0.22f);
        float legWidth = species == 1 ? 0.105f : 0.075f;

        appendAnimalEllipsoid(mesh, -0.02f, legHeight + bodyY, 0f,
            bodyX, bodyY, bodyZ);
        if (species == 0) {
            // Deer-like: raised neck, narrow head and tall ears.
            appendAnimalEllipsoid(mesh, 0.48f, 0.67f, 0f, 0.20f, 0.31f, 0.18f);
            appendAnimalEllipsoid(mesh, 0.70f, 0.88f, 0f, 0.23f, 0.17f, 0.17f);
            appendAnimalEllipsoid(mesh, 0.83f, 1.01f, -0.12f, 0.045f, 0.14f, 0.045f);
            appendAnimalEllipsoid(mesh, 0.83f, 1.01f, 0.12f, 0.045f, 0.14f, 0.045f);
            appendAnimalEllipsoid(mesh, -0.70f, legHeight + bodyY + 0.04f, 0f, 0.25f, 0.07f, 0.07f);
        } else if (species == 1) {
            // Boar-like: low, heavy body, broad head and short legs.
            appendAnimalEllipsoid(mesh, 0.50f, legHeight + bodyY + 0.02f, 0f, 0.28f, 0.25f, 0.25f);
            appendAnimalEllipsoid(mesh, 0.77f, legHeight + bodyY - 0.01f, 0f, 0.27f, 0.13f, 0.15f);
            appendAnimalEllipsoid(mesh, -0.72f, legHeight + bodyY + 0.05f, 0f, 0.14f, 0.12f, 0.12f);
            appendAnimalEllipsoid(mesh, 0.58f, legHeight + bodyY + 0.28f, -0.17f, 0.07f, 0.12f, 0.06f);
            appendAnimalEllipsoid(mesh, 0.58f, legHeight + bodyY + 0.28f, 0.17f, 0.07f, 0.12f, 0.06f);
        } else if (species == 2) {
            // Goat-like: compact frame, raised muzzle and short swept horns.
            appendAnimalEllipsoid(mesh, 0.47f, legHeight + bodyY + 0.16f, 0f, 0.19f, 0.24f, 0.17f);
            appendAnimalEllipsoid(mesh, 0.70f, legHeight + bodyY + 0.30f, 0f, 0.21f, 0.16f, 0.16f);
            appendAnimalEllipsoid(mesh, 0.52f, legHeight + bodyY + 0.48f, -0.13f, 0.045f, 0.15f, 0.045f);
            appendAnimalEllipsoid(mesh, 0.52f, legHeight + bodyY + 0.48f, 0.13f, 0.045f, 0.15f, 0.045f);
            appendAnimalEllipsoid(mesh, -0.69f, legHeight + bodyY + 0.05f, 0f, 0.20f, 0.07f, 0.07f);
        } else {
            // Fox-like: lean body, pointed muzzle and large brush tail.
            appendAnimalEllipsoid(mesh, 0.48f, legHeight + bodyY + 0.06f, 0f, 0.20f, 0.19f, 0.16f);
            appendAnimalEllipsoid(mesh, 0.73f, legHeight + bodyY + 0.13f, 0f, 0.23f, 0.13f, 0.12f);
            appendAnimalEllipsoid(mesh, -0.78f, legHeight + bodyY + 0.10f, 0f, 0.36f, 0.16f, 0.16f);
            appendAnimalEllipsoid(mesh, -1.02f, legHeight + bodyY + 0.08f, 0f, 0.16f, 0.13f, 0.13f);
            appendAnimalEllipsoid(mesh, 0.72f, legHeight + bodyY + 0.35f, -0.11f, 0.045f, 0.13f, 0.045f);
            appendAnimalEllipsoid(mesh, 0.72f, legHeight + bodyY + 0.35f, 0.11f, 0.045f, 0.13f, 0.045f);
        }

        float frontLegX = 0.39f, rearLegX = -0.39f, sideZ = 0.19f;
        appendAnimalEllipsoid(mesh, frontLegX, legHeight * 0.5f, -sideZ, legWidth, legHeight * 0.75f, legWidth);
        appendAnimalEllipsoid(mesh, frontLegX, legHeight * 0.5f, sideZ, legWidth, legHeight * 0.75f, legWidth);
        appendAnimalEllipsoid(mesh, rearLegX, legHeight * 0.5f, -sideZ, legWidth, legHeight * 0.75f, legWidth);
        appendAnimalEllipsoid(mesh, rearLegX, legHeight * 0.5f, sideZ, legWidth, legHeight * 0.75f, legWidth);
        return mesh;
    }

    /** Compact shared human silhouette; residents are rendered much smaller than trees. */
    private FloatBuilder createResidentMesh() {
        FloatBuilder mesh = new FloatBuilder(7200);
        appendAnimalEllipsoid(mesh, 0f, 0.91f, 0f, 0.20f, 0.31f, 0.13f);
        appendAnimalEllipsoid(mesh, 0f, 1.37f, 0f, 0.125f, 0.14f, 0.12f);
        appendAnimalEllipsoid(mesh, 0f, 1.12f, 0f, 0.17f, 0.10f, 0.13f);
        appendAnimalEllipsoid(mesh, -0.22f, 0.95f, 0f, 0.075f, 0.26f, 0.075f);
        appendAnimalEllipsoid(mesh, 0.22f, 0.95f, 0f, 0.075f, 0.26f, 0.075f);
        appendAnimalEllipsoid(mesh, -0.105f, 0.34f, 0f, 0.085f, 0.31f, 0.085f);
        appendAnimalEllipsoid(mesh, 0.105f, 0.34f, 0f, 0.085f, 0.31f, 0.085f);
        return mesh;
    }

    private static final String WORLD_KEY = "population_v1";
    private boolean invalidWorld;

    void stageWorld(SharedPreferences.Editor editor) throws org.json.JSONException {
        if (!loadCompleted || invalidWorld) return;
        synchronized (simulationLock) {
            org.json.JSONObject world = residentSimulation.snapshot();
            world.put("wildlife",wildlife.snapshot()).put("clock",residentLastUpdateWorldMs);
            editor.putString(WORLD_KEY,world.toString());
        }
    }

    private void initializeResidentSimulation() {
        residentSimulation = WorldPopulation.create(playerResourceNodes,MapGeography.SEED);
        String raw=getContext().getSharedPreferences("1000_lives_saves",Context.MODE_PRIVATE)
            .getString(WORLD_KEY,null);
        if (raw!=null) try {
            org.json.JSONObject world=new org.json.JSONObject(raw);
            wildlife.restore(world.getJSONObject("wildlife"));
            residentSimulation.restore(world);
            worldClock.restore(world.getLong("clock"),SystemClock.elapsedRealtime());
        } catch (org.json.JSONException | RuntimeException error) {
            invalidWorld=true;
            wildlife=new WildlifeSimulation(MapGeography.SEED);
            residentSimulation=WorldPopulation.create(playerResourceNodes,MapGeography.SEED);
            uiHandler.post(() -> android.widget.Toast.makeText(getContext(),
                "Не удалось загрузить мир. Старая запись сохранена.",android.widget.Toast.LENGTH_LONG).show());
        }
        residentLastUpdateWorldMs = worldClock.getWorldTimeMs(SystemClock.elapsedRealtime());
    }

    private void drawResidents(long worldTimeMs) {
        if (residentSimulation == null || residentMesh == null) return;
        residentSimulation.setFocus(firstPersonEnabled ? playerX : cameraX, firstPersonEnabled ? playerZ : cameraZ);
        boolean syncPredatorDanger = residentLastDangerSyncWorldMs == Long.MIN_VALUE
            || worldTimeMs < residentLastDangerSyncWorldMs
            || worldTimeMs - residentLastDangerSyncWorldMs >= 250L;
        if (syncPredatorDanger) {
            for (int i = 0; i < residentPredatorDangerCount; i++) {
                residentSimulation.removeDangerZone(residentPredatorDangerIds[i]);
            }
            int predatorCount = wildlife == null ? 0 : wildlife.predatorCount();
            if (residentPredatorDangerIds == null || residentPredatorDangerIds.length < predatorCount) {
                residentPredatorDangerIds = new long[Math.max(8, predatorCount)];
            }
            for (int i = 0; i < predatorCount; i++) {
                long dangerId = 20_000_000L + wildlife.predatorId(i);
                residentPredatorDangerIds[i] = dangerId;
                residentSimulation.addDangerZone(new WorldDangerZone(dangerId,
                    wildlife.predatorX(i), wildlife.predatorZ(i), 5f,
                    WorldDangerZone.Kind.PREDATOR));
            }
            residentPredatorDangerCount = predatorCount;
            residentLastDangerSyncWorldMs = worldTimeMs;
        }

        if (residentLastUpdateWorldMs == Long.MIN_VALUE) {
            residentLastUpdateWorldMs = worldTimeMs;
        } else {
            long elapsed = Math.max(0L, worldTimeMs - residentLastUpdateWorldMs);
            if (elapsed > 0L) residentSimulation.advance(Math.min(60f, elapsed / 1000f));
            residentLastUpdateWorldMs = worldTimeMs;
        }

        java.util.List<ResidentProfile> residents = residentSimulation.residentsView();
        int count = residents.size();
        // One fixed-step interpolation sample is shared by every resident this frame.
        float alpha = residentSimulation.interpolationAlpha();
        int rendered = 0;
        for (int i = 0; i < count && rendered < MAX_RESIDENTS_RENDERED; i++) {
            ResidentProfile resident = residents.get(i);
            if (!resident.isAlive()) continue;
            float x = resident.renderX(alpha);
            float z = resident.renderZ(alpha);
            float heading = resident.renderHeadingRadians(alpha);

            float ground = renderedTerrainHeight(x, z);
            float scale = 0.92f;
            if (!isSphereVisible(x, ground + scale * 0.75f, z, scale * 1.8f)) continue;
            float bob = 0.008f * (float)Math.sin(worldTimeMs * 0.004f + i * 1.7f);
            // Resident heading is zero along world +Z; the mesh also faces local +Z.
            // Apply yaw only: no lateral model offset or camera-relative steering.
            float rotationDegrees = (float)Math.toDegrees(heading);
            Matrix.setIdentityM(animalModel, 0);
            Matrix.translateM(animalModel, 0, x, ground + bob, z);
            Matrix.rotateM(animalModel, 0, rotationDegrees, 0f, 1f, 0f);
            Matrix.setRotateM(animalNormalRotation, 0, rotationDegrees, 0f, 1f, 0f);
            GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
            Matrix.scaleM(animalModel, 0, scale, scale, scale);
            Matrix.multiplyMM(animalMvp, 0, viewProjection, 0, animalModel, 0);
            GLES20.glUniformMatrix4fv(matrixUniform, 1, false, animalMvp, 0);
            setResidentTint(resident.profession());
            drawMesh(residentMesh);
            rendered++;
        }
        Matrix.setIdentityM(animalNormalRotation, 0);
        GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
        GLES20.glUniform4f(tintUniform, 1f, 1f, 1f, 1f);
    }

    private void setResidentTint(ResidentProfile.Profession profession) {
        switch (profession) {
            case GATHERER: GLES20.glUniform4f(tintUniform, 0.48f, 0.62f, 0.38f, 1f); break;
            case FARMER: GLES20.glUniform4f(tintUniform, 0.68f, 0.57f, 0.31f, 1f); break;
            case HUNTER: GLES20.glUniform4f(tintUniform, 0.56f, 0.34f, 0.29f, 1f); break;
            case WOODCUTTER: GLES20.glUniform4f(tintUniform, 0.43f, 0.31f, 0.22f, 1f); break;
            case STONECUTTER: GLES20.glUniform4f(tintUniform, 0.55f, 0.55f, 0.58f, 1f); break;
            case MINER: GLES20.glUniform4f(tintUniform, 0.34f, 0.39f, 0.46f, 1f); break;
            case CRAFTSMAN: GLES20.glUniform4f(tintUniform, 0.39f, 0.49f, 0.64f, 1f); break;
            case BUILDER: GLES20.glUniform4f(tintUniform, 0.56f, 0.54f, 0.46f, 1f); break;
            case GUARD: GLES20.glUniform4f(tintUniform, 0.38f, 0.39f, 0.43f, 1f); break;
            case SCHOLAR: GLES20.glUniform4f(tintUniform, 0.52f, 0.43f, 0.64f, 1f); break;
            default: GLES20.glUniform4f(tintUniform, 0.56f, 0.55f, 0.50f, 1f); break;
        }
    }

    /** Shared wolf-like predator silhouette; one draw call per predator. */
    private FloatBuilder createPredatorMesh() {
        FloatBuilder mesh = new FloatBuilder(9000);
        appendAnimalEllipsoid(mesh, -0.03f, 0.43f, 0f, 0.70f, 0.25f, 0.29f);
        appendAnimalEllipsoid(mesh, 0.48f, 0.58f, 0f, 0.24f, 0.27f, 0.20f);
        appendAnimalEllipsoid(mesh, 0.72f, 0.72f, 0f, 0.25f, 0.18f, 0.17f);
        appendAnimalEllipsoid(mesh, 0.94f, 0.67f, 0f, 0.17f, 0.09f, 0.10f);
        appendAnimalEllipsoid(mesh, 0.61f, 0.95f, -0.12f, 0.055f, 0.16f, 0.055f);
        appendAnimalEllipsoid(mesh, 0.61f, 0.95f, 0.12f, 0.055f, 0.16f, 0.055f);
        appendAnimalEllipsoid(mesh, -0.77f, 0.52f, 0f, 0.28f, 0.09f, 0.09f);
        appendAnimalEllipsoid(mesh, 0.39f, 0.20f, -0.18f, 0.085f, 0.23f, 0.085f);
        appendAnimalEllipsoid(mesh, 0.39f, 0.20f, 0.18f, 0.085f, 0.23f, 0.085f);
        appendAnimalEllipsoid(mesh, -0.39f, 0.20f, -0.18f, 0.085f, 0.23f, 0.085f);
        appendAnimalEllipsoid(mesh, -0.39f, 0.20f, 0.18f, 0.085f, 0.23f, 0.085f);
        return mesh;
    }

    private void drawPredators(long realtimeNowMs) {
        if (wildlife == null || predatorMesh == null) return;
        int count = wildlife.predatorCount();
        if (predatorLastX == null || predatorLastX.length < count) {
            int capacity = Math.max(8, Math.max(count, predatorLastX == null ? 0 : predatorLastX.length * 2));
            predatorLastX = predatorLastX == null ? new float[capacity]
                : java.util.Arrays.copyOf(predatorLastX, capacity);
            predatorLastZ = predatorLastZ == null ? new float[capacity]
                : java.util.Arrays.copyOf(predatorLastZ, capacity);
            predatorYaw = predatorYaw == null ? new float[capacity]
                : java.util.Arrays.copyOf(predatorYaw, capacity);
            for (int i = predatorPreviousCount; i < count; i++) {
                predatorLastX[i] = wildlife.predatorX(i);
                predatorLastZ[i] = wildlife.predatorZ(i);
            }
        }
        if (count < predatorPreviousCount) {
            for (int i = 0; i < count; i++) {
                predatorLastX[i] = wildlife.predatorX(i);
                predatorLastZ[i] = wildlife.predatorZ(i);
            }
        }
        for (int i = 0; i < count; i++) {
            float x = wildlife.predatorX(i);
            float z = wildlife.predatorZ(i);
            float dx = x - predatorLastX[i];
            float dz = z - predatorLastZ[i];
            if (dx * dx + dz * dz > 0.0004f) {
                predatorYaw[i] = (float)Math.atan2(dz, dx);
            }
            predatorLastX[i] = x;
            predatorLastZ[i] = z;
            float radius = wildlife.predatorRadius(i) * 1.12f;
            float ground = renderedTerrainHeight(x, z);
            if (!isSphereVisible(x, ground + radius * 0.8f, z, radius * 2.2f)) continue;

            Matrix.setIdentityM(animalModel, 0);
            Matrix.translateM(animalModel, 0, x, ground, z);
            float rotationDegrees = (float)-Math.toDegrees(predatorYaw[i]);
            Matrix.rotateM(animalModel, 0, rotationDegrees, 0f, 1f, 0f);
            Matrix.setRotateM(animalNormalRotation, 0, rotationDegrees, 0f, 1f, 0f);
            GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
            Matrix.scaleM(animalModel, 0, radius, radius, radius);
            Matrix.multiplyMM(animalMvp, 0, viewProjection, 0, animalModel, 0);
            GLES20.glUniformMatrix4fv(matrixUniform, 1, false, animalMvp, 0);

            if (wildlife.predatorIsHunting(i)) {
                GLES20.glUniform4f(tintUniform, 0.48f, 0.34f, 0.29f, 1f);
            } else {
                GLES20.glUniform4f(tintUniform, 0.34f, 0.36f, 0.34f, 1f);
            }
            drawMesh(predatorMesh);
        }
        predatorPreviousCount = count;
        Matrix.setIdentityM(animalNormalRotation, 0);
        GLES20.glUniformMatrix4fv(normalRotationUniform, 1, false, animalNormalRotation, 0);
        GLES20.glUniform4f(tintUniform, 1f, 1f, 1f, 1f);
    }

    private static void appendAnimalEllipsoid(FloatBuilder out, float cx, float cy, float cz,
                                               float sx, float sy, float sz) {
        final int rings = 6;
        final int sectors = 8;
        for (int ring = 0; ring < rings; ring++) {
            float phi0 = (float)(-Math.PI * 0.5 + Math.PI * ring / rings);
            float phi1 = (float)(-Math.PI * 0.5 + Math.PI * (ring + 1) / rings);
            for (int sector = 0; sector < sectors; sector++) {
                float theta0 = (float)(Math.PI * 2.0 * sector / sectors);
                float theta1 = (float)(Math.PI * 2.0 * (sector + 1) / sectors);
                appendAnimalVertex(out, cx, cy, cz, sx, sy, sz, phi0, theta0);
                appendAnimalVertex(out, cx, cy, cz, sx, sy, sz, phi1, theta0);
                appendAnimalVertex(out, cx, cy, cz, sx, sy, sz, phi1, theta1);
                appendAnimalVertex(out, cx, cy, cz, sx, sy, sz, phi0, theta0);
                appendAnimalVertex(out, cx, cy, cz, sx, sy, sz, phi1, theta1);
                appendAnimalVertex(out, cx, cy, cz, sx, sy, sz, phi0, theta1);
            }
        }
    }

    private static void appendAnimalVertex(FloatBuilder out, float cx, float cy, float cz,
                                           float sx, float sy, float sz,
                                           float latitude, float longitude) {
        float horizontal = (float)Math.cos(latitude);
        float nx = horizontal * (float)Math.cos(longitude);
        float ny = (float)Math.sin(latitude);
        float nz = horizontal * (float)Math.sin(longitude);
        float normalX = nx / sx;
        float normalY = ny / sy;
        float normalZ = nz / sz;
        float length = Math.max(0.0001f, (float)Math.sqrt(
            normalX * normalX + normalY * normalY + normalZ * normalZ));
        out.vertex(cx + nx * sx, cy + ny * sy, cz + nz * sz,
            normalX / length, normalY / length, normalZ / length, 0xffffffff);
    }

    private boolean isVisible(Chunk chunk) {
        for (int i = 0; i < 6; i++) {
            int p = i * 4;
            float distance = frustum[p] * chunk.x + frustum[p + 1] * chunk.y
                + frustum[p + 2] * chunk.z + frustum[p + 3];
            if (distance < -chunk.radius) return false;
        }
        return true;
    }

    /** Frustum-culls wildlife using a conservative bound around the complete silhouette. */
    private boolean isSphereVisible(float x, float y, float z, float radius) {
        for (int i = 0; i < 6; i++) {
            int p = i * 4;
            float distance = frustum[p] * x + frustum[p + 1] * y
                + frustum[p + 2] * z + frustum[p + 3];
            if (distance < -radius) return false;
        }
        return true;
    }

    private void extractFrustum(float[] m) {
        setPlane(0, m[3] + m[0], m[7] + m[4], m[11] + m[8], m[15] + m[12]);
        setPlane(1, m[3] - m[0], m[7] - m[4], m[11] - m[8], m[15] - m[12]);
        setPlane(2, m[3] + m[1], m[7] + m[5], m[11] + m[9], m[15] + m[13]);
        setPlane(3, m[3] - m[1], m[7] - m[5], m[11] - m[9], m[15] - m[13]);
        setPlane(4, m[3] + m[2], m[7] + m[6], m[11] + m[10], m[15] + m[14]);
        setPlane(5, m[3] - m[2], m[7] - m[6], m[11] - m[10], m[15] - m[14]);
    }

    private void setPlane(int index, float a, float b, float c, float d) {
        float length = Math.max(0.0001f, (float)Math.sqrt(a * a + b * b + c * c));
        int p = index * 4;
        frustum[p] = a / length;
        frustum[p + 1] = b / length;
        frustum[p + 2] = c / length;
        frustum[p + 3] = d / length;
    }

    private int createProgram() {
        String vertex =
            "attribute vec3 aPosition;\n" +
            "attribute vec3 aNormal;\n" +
            "attribute vec4 aColor;\n" +
            "uniform mat4 uMvp;\n" +
            "uniform mat4 uNormalRotation;\n" +
            "uniform vec3 uLightDirection;\n" +
            "uniform float uAmbientLight;\n" +
            "uniform float uSunIntensity;\n" +
            "uniform vec4 uTintColor;\n" +
            "varying vec4 vColor;\n" +
            "varying float vLight;\n" +
            "varying vec3 vWorldPosition;\n" +
            "void main(){ gl_Position=uMvp*vec4(aPosition,1.0); " +
            "vec3 n=normalize((uNormalRotation*vec4(aNormal,0.0)).xyz); float d=max(dot(n,normalize(uLightDirection)),0.0); " +
            "vLight=uAmbientLight+uSunIntensity*d; vColor=aColor*uTintColor; vWorldPosition=aPosition; }";
        String fragment =
            "precision mediump float;\n" +
            "varying vec4 vColor;\n" +
            "varying float vLight;\n" +
            "varying vec3 vWorldPosition;\n" +
            "float hash21(vec2 p){ return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453); }\n" +
            "float valueNoise(vec2 p){ " +
            "vec2 i=floor(p); vec2 f=fract(p); f=f*f*(3.0-2.0*f); " +
            "float a=hash21(i); float b=hash21(i+vec2(1.0,0.0)); " +
            "float c=hash21(i+vec2(0.0,1.0)); float d=hash21(i+vec2(1.0,1.0)); " +
            "return mix(mix(a,b,f.x),mix(c,d,f.x),f.y); }\n" +
            "void main(){ " +
            "vec2 p=vWorldPosition.xz; " +
            "float broad=valueNoise(p*0.11); " +
            "float middle=valueNoise(p*0.42); " +
            "float fine=valueNoise(p*1.20); " +
            "float fleck=hash21(floor(p*2.7)); " +
            "float furrow=sin(p.x*1.35+sin(p.y*0.39)*1.1)*0.5+0.5; " +
            "float grassGrain=(broad-0.5)*0.105+(middle-0.5)*0.080+" +
            "(fine-0.5)*0.050+(fleck-0.5)*0.026+(furrow-0.5)*0.020; " +
            "float stoneCoarse=valueNoise(p*0.82); " +
            "float stoneFine=valueNoise(p*2.75); " +
            "float stoneFleck=hash21(floor(p*4.2)); " +
            "float stoneRidge=sin((p.x+p.y*0.22)*0.45+stoneCoarse*2.0)*0.5+0.5; " +
            "float stoneGrain=(stoneCoarse-0.5)*0.105+(stoneFine-0.5)*0.075+" +
            "(stoneFleck-0.5)*0.055+(stoneRidge-0.5)*0.035; " +
            "float dune=sin(p.x*0.62+valueNoise(p*0.12)*3.0+sin(p.y*0.35)*0.7)*0.5+0.5; " +
            "float sandFine=valueNoise(p*2.0); " +
            "float sandFleck=hash21(floor(p*5.5)); " +
            "float sandGrain=(dune-0.5)*0.070+(sandFine-0.5)*0.030+" +
            "(sandFleck-0.5)*0.022; " +
            "float grassMask=1.0-smoothstep(0.20,0.36,vColor.a); " +
            "float transitionSand=smoothstep(0.20,0.36,vColor.a)*" +
            "(1.0-smoothstep(0.38,0.46,vColor.a)); " +
            "float stoneMask=smoothstep(0.48,0.52,vColor.a)*" +
            "(1.0-smoothstep(0.60,0.66,vColor.a)); " +
            "float solidSand=smoothstep(0.72,0.82,vColor.a); " +
            "float sandMask=clamp(transitionSand+solidSand,0.0,1.0); " +
            "float groundMask=1.0-smoothstep(0.90,0.98,vColor.a); " +
            "float grain=grassGrain*grassMask+stoneGrain*stoneMask+sandGrain*sandMask; " +
            "vec3 ground=vColor.rgb*(1.0+grain*groundMask); " +
            "ground*=1.0-(0.025*grassMask+0.045*stoneMask+0.018*sandMask)*" +
            "smoothstep(0.88,0.99,stoneFleck)*groundMask; " +
            "vec3 shaded=ground*vLight; " +
            "gl_FragColor=vec4(shaded,1.0); }";
        int vs = compileShader(GLES20.GL_VERTEX_SHADER, vertex);
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment);
        int result = GLES20.glCreateProgram();
        GLES20.glAttachShader(result, vs);
        GLES20.glAttachShader(result, fs);
        GLES20.glLinkProgram(result);
        int[] status = new int[1];
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        if (status[0] == 0) {
            String error = GLES20.glGetProgramInfoLog(result);
            GLES20.glDeleteProgram(result);
            throw new IllegalStateException("Map shader link failed: " + error);
        }
        return result;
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
            throw new IllegalStateException("Map shader compile failed: " + error);
        }
        return shader;
    }

    private static float worldX(int gridX) {
        return -HALF_WIDTH + MapGeography.MAP_WIDTH * gridX / MapGeography.GRID_CELLS_X;
    }

    private static float worldZ(int gridZ) {
        return -HALF_DEPTH + MapGeography.MAP_DEPTH * gridZ / MapGeography.GRID_CELLS_Z;
    }

    private static int packColor(float r, float g, float b) {
        int ri = Math.max(0, Math.min(255, Math.round(r * 255f)));
        int gi = Math.max(0, Math.min(255, Math.round(g * 255f)));
        int bi = Math.max(0, Math.min(255, Math.round(b * 255f)));
        return 0xff000000 | (ri << 16) | (gi << 8) | bi;
    }

    // Alpha stores the terrain material: 0.25 grass, 0.55 stone, 0.78 sand.
    private static int markStoneColor(int color) {
        return 0x8c000000 | (color & 0x00ffffff);
    }

    private static int packGroundColor(float r, float g, float b, float surfaceType) {
        int ri = Math.max(0, Math.min(255, Math.round(r * 255f)));
        int gi = Math.max(0, Math.min(255, Math.round(g * 255f)));
        int bi = Math.max(0, Math.min(255, Math.round(b * 255f)));
        int alpha = Math.max(0, Math.min(255, Math.round(surfaceType * 255f)));
        return (alpha << 24) | (ri << 16) | (gi << 8) | bi;
    }

    private static final class Span {
        final WorldResourceNode node;
        final int first, end;
        Span(WorldResourceNode node, int first, int end) {
            this.node=node; this.first=first; this.end=end;
        }
    }

    private static final class GpuMesh {
        Span[] spans;
        final int vertexBuffer;
        final int vertexCount;
        GpuMesh(int vertexBuffer, int vertexCount) {
            this.vertexBuffer = vertexBuffer;
            this.vertexCount = vertexCount;
        }
    }

    private static final class Chunk {
        final GpuMesh mesh;
        final float x, y, z, radius;
        Chunk(GpuMesh mesh, float x, float y, float z, float radius) {
            this.mesh = mesh;
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
        }
    }

    private static final class FloatBuilder {
        final java.util.ArrayList<Span> spans = new java.util.ArrayList<>();
        private float[] data;
        private int size;
        FloatBuilder(int initialCapacity) {
            data = new float[Math.max(128, initialCapacity)];
        }
        int size() { return size; }
        FloatBuffer toDirectBuffer() {
            FloatBuffer buffer = ByteBuffer.allocateDirect(size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
            buffer.put(data, 0, size);
            buffer.position(0);
            return buffer;
        }
        private void ensure(int count) {
            int required = size + count;
            if (required > data.length) {
                int next = Math.max(required, data.length + (data.length >> 1));
                float[] grown = new float[next];
                System.arraycopy(data, 0, grown, 0, size);
                data = grown;
            }
        }
        void vertex(float x, float y, float z, float nx, float ny, float nz, int color) {
            ensure(FLOATS_PER_VERTEX);
            data[size++] = x;
            data[size++] = y;
            data[size++] = z;
            data[size++] = nx;
            data[size++] = ny;
            data[size++] = nz;
            data[size++] = ((color >> 16) & 255) / 255f;
            data[size++] = ((color >> 8) & 255) / 255f;
            data[size++] = (color & 255) / 255f;
            data[size++] = ((color >>> 24) & 255) / 255f;
        }
        void triangle(float ax, float ay, float az,
                      float bx, float by, float bz,
                      float cx, float cy, float cz, int color) {
            float ux = bx - ax, uy = by - ay, uz = bz - az;
            float vx = cx - ax, vy = cy - ay, vz = cz - az;
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float length = Math.max(0.0001f, (float)Math.sqrt(nx * nx + ny * ny + nz * nz));
            nx /= length; ny /= length; nz /= length;
            if (ny < 0f) { nx = -nx; ny = -ny; nz = -nz; }
            vertex(ax, ay, az, nx, ny, nz, color);
            vertex(bx, by, bz, nx, ny, nz, color);
            vertex(cx, cy, cz, nx, ny, nz, color);
        }
        void triangleUnflipped(float ax, float ay, float az,
                               float bx, float by, float bz,
                               float cx, float cy, float cz, int color) {
            float ux = bx - ax, uy = by - ay, uz = bz - az;
            float vx = cx - ax, vy = cy - ay, vz = cz - az;
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float length = Math.max(0.0001f, (float)Math.sqrt(nx * nx + ny * ny + nz * nz));
            nx /= length; ny /= length; nz /= length;
            vertex(ax, ay, az, nx, ny, nz, color);
            vertex(bx, by, bz, nx, ny, nz, color);
            vertex(cx, cy, cz, nx, ny, nz, color);
        }
        void flatTriangle(float ax, float ay, float az,
                          float bx, float by, float bz,
                          float cx, float cy, float cz, int color) {
            vertex(ax, ay, az, 0f, 1f, 0f, color);
            vertex(bx, by, bz, 0f, 1f, 0f, color);
            vertex(cx, cy, cz, 0f, 1f, 0f, color);
        }
    }

    private static float pointerDistance(MotionEvent event) {
        if (event.getPointerCount() < 2) return 0f;
        float dx = event.getX(1) - event.getX(0);
        float dy = event.getY(1) - event.getY(0);
        return (float)Math.sqrt(dx * dx + dy * dy);
    }

    private static float pointerAngle(MotionEvent event) {
        if (event.getPointerCount() < 2) return 0f;
        return (float)Math.atan2(event.getY(1) - event.getY(0),
            event.getX(1) - event.getX(0));
    }

    private void pickResidentAt(float screenX, float screenY, long id) {
        ResidentSelectionListener listener = residentSelectionListener;
        if (listener == null || residentSimulation == null || width <= 0 || height <= 0) return;
        java.util.List<ResidentProfile> residents = residentSimulation.residentsView();
        float[] point = new float[4];
        float bestDistanceSquared = Float.MAX_VALUE;
        ResidentProfile best = null;
        float hitRadius = 46f * getResources().getDisplayMetrics().density;
        float maxDistanceSquared = hitRadius * hitRadius;
        int limit = residents.size();
        float alpha = residentSimulation.interpolationAlpha();
        float[] input = new float[4];
        for (int i = 0; i < limit; i++) {
            ResidentProfile resident = residents.get(i);
            if (!resident.isAlive()) continue;
            if (id >= 0) {
                if (resident.id() != id) continue;
                best = resident;
                bestDistanceSquared = 0;
                break;
            }
            float x = resident.renderX(alpha), z = resident.renderZ(alpha);
            input[0] = x; input[1] = renderedTerrainHeight(x,z)+1f; input[2] = z; input[3] = 1f;
            Matrix.multiplyMV(point, 0, viewProjection, 0, input, 0);
            float clipW = point[3];
            if (clipW <= 0.001f) continue;
            float ndcX = point[0] / clipW;
            float ndcY = point[1] / clipW;
            float ndcZ = point[2] / clipW;
            if (ndcZ < -1f || ndcZ > 1f || ndcX < -1.2f || ndcX > 1.2f
                    || ndcY < -1.2f || ndcY > 1.2f) continue;
            float px = (ndcX * 0.5f + 0.5f) * width;
            float py = (1f - (ndcY * 0.5f + 0.5f)) * height;
            float dx = px - screenX;
            float dy = py - screenY;
            float distanceSquared = dx * dx + dy * dy;
            if (distanceSquared < bestDistanceSquared) {
                bestDistanceSquared = distanceSquared;
                best = resident;
            }
        }
        if (best != null && bestDistanceSquared <= maxDistanceSquared) {
            final ResidentProfile selected = best;
            final ResidentDecisionEngine.Goal goal = residentSimulation.goalOf(selected.id());
            final float relation = selected.partnerId() < 0L ? 0f
                : residentSimulation.relationship(selected.id(), selected.partnerId());
            uiHandler.post(() -> {
                ResidentSelectionListener current = residentSelectionListener;
                if (current != null) current.onResidentSelected(selected, goal, relation);
            });
        } else {
            uiHandler.post(() -> {
                ResidentSelectionListener current = residentSelectionListener;
                if (current != null) current.onSelectionCleared();
            });
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = x;
                downY = lastY = y;
                moved = false;
                multiTouchGesture = false;
                pinchDistance = 0f;
                twoFingerAngle = 0f;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() >= 2) {
                    multiTouchGesture = true;
                    pinchDistance = pointerDistance(event);
                    twoFingerAngle = pointerAngle(event);
                    moved = true;
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() >= 2) {
                    if (firstPersonEnabled) {
                        pinchDistance = 0f;
                        twoFingerAngle = 0f;
                        requestRender();
                        return true;
                    }
                    float nextDistance = pointerDistance(event);
                    float nextAngle = pointerAngle(event);
                    if (pinchDistance > 0f && nextDistance > 0f) {
                        cameraDistance *= pinchDistance / nextDistance;
                        cameraDistance = Math.max(MIN_CAMERA_DISTANCE, Math.min(1450f, cameraDistance));
                    }
                    float delta = nextAngle - twoFingerAngle;
                    while (delta > Math.PI) delta -= (float)(Math.PI * 2.0);
                    while (delta < -Math.PI) delta += (float)(Math.PI * 2.0);
                    cameraYaw += delta * 1.12f;
                    pinchDistance = nextDistance;
                    twoFingerAngle = nextAngle;
                    moved = true;
                } else {
                    float dx = x - lastX;
                    float dy = y - lastY;
                    if (Math.abs(x - downX) + Math.abs(y - downY) > 8f) moved = true;
                    if (firstPersonEnabled) {
                        if (moved) {
                            playerYaw += dx * 0.0065f;
                            playerPitch = Math.max(-0.65f, Math.min(0.65f,
                                playerPitch - dy * 0.0045f));
                        }
                    } else if (moved) {
                        float scale = cameraDistance / Math.max(1, height) * 1.55f;
                        float rightX = (float)Math.cos(cameraYaw);
                        float rightZ = -(float)Math.sin(cameraYaw);
                        float forwardX = -(float)Math.sin(cameraYaw);
                        float forwardZ = -(float)Math.cos(cameraYaw);
                        cameraX += (-dx * rightX + dy * forwardX) * scale;
                        cameraZ += (-dx * rightZ + dy * forwardZ) * scale;
                        cameraX = Math.max(-HALF_WIDTH + 8f, Math.min(HALF_WIDTH - 8f, cameraX));
                        cameraZ = Math.max(-HALF_DEPTH + 8f, Math.min(HALF_DEPTH - 8f, cameraZ));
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
                    downX = lastX;
                    downY = lastY;
                    moved = false;
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (!moved && !multiTouchGesture) {
                    final float tapX = x;
                    final float tapY = y;
                    handleMapTap(tapX, tapY);
                }
                pinchDistance = 0f;
                twoFingerAngle = 0f;
                requestRender();
                return true;

            case MotionEvent.ACTION_CANCEL:
                pinchDistance = 0f;
                twoFingerAngle = 0f;
                multiTouchGesture = false;
                requestRender();
                return true;

            default:
                return true;
        }
    }
}
