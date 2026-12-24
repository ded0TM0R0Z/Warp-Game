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
        0xffd5ae84, 0xff78b77e, 0xffae8e72,
        0xffa45d4e, 0xffc49b63, 0xff9889d5
    };
    private static final String[] RACES = {
        "Люди", "Эльфы", "Дворфы", "Орки", "Зверолюды", "Духи"
    };
    private static final String[] JOBS = {
        "Фермер", "Кузнец", "Маг", "Охотник", "Торговец", "Страж"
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
    private int population = 1000;
    private int selected = -1;
    private float dayProgress = 0f;
    private float cameraX = 0f;
    private float cameraZ = 0f;
    private float cameraDistance = 34f;
    private float downX, downY, lastX, lastY;
    private float pinchDistance = 0f;
    private boolean touchMoved = false;
    private long lastFrameNs = 0L;
    private long lastNotifyNs = 0L;
    private String eventText = "Первые поселения просыпаются. Начинается новая эпоха.";

    private final float[][] treeData = new float[78][3];

    public WorldView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("1000_lives_world", Context.MODE_PRIVATE);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        loadWorld();
        createAgents();
        createTrees();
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
        prefs.edit()
            .putLong("day", day)
            .putInt("population", population)
            .apply();
    }

    private void loadWorld() {
        day = Math.max(1L, prefs.getLong("day", 1L));
        population = Math.max(1, prefs.getInt("population", 1000));
    }

    private void createAgents() {
        agents.clear();
        for (int i = 0; i < 105; i++) {
            int settlement = i % 3;
            float cx = settlement == 0 ? -10f : settlement == 1 ? 10f : 0f;
            float cz = settlement == 0 ? -5f : settlement == 1 ? -5f : 8f;
            float x = cx + (random.nextFloat() - 0.5f) * 5.2f;
            float z = cz + (random.nextFloat() - 0.5f) * 4.0f;
            Agent agent = new Agent(i, x, z, i % 6, 16 + random.nextInt(50), JOBS[i % JOBS.length]);
            chooseTarget(agent);
            agents.add(agent);
        }
    }

    private void createTrees() {
        Random r = new Random(44221L);
        for (int i = 0; i < treeData.length; i++) {
            float x = -16f + r.nextFloat() * 32f;
            float z = -11f + r.nextFloat() * 22f;
            if (Math.abs(x + 10f) < 4f && Math.abs(z + 5f) < 4f) x += 5f;
            if (Math.abs(x - 10f) < 4f && Math.abs(z + 5f) < 4f) z += 5f;
            if (Math.abs(x) < 4f && Math.abs(z - 8f) < 4f) x -= 5f;
            treeData[i][0] = x;
            treeData[i][1] = z;
            treeData[i][2] = 0.75f + r.nextFloat() * 0.65f;
        }
    }

    private void chooseTarget(Agent a) {
        float homeX = a.id % 3 == 0 ? -10f : a.id % 3 == 1 ? 10f : 0f;
        float homeZ = a.id % 3 == 0 ? -5f : a.id % 3 == 1 ? -5f : 8f;
        a.targetX = homeX + (random.nextFloat() - 0.5f) * 6f;
        a.targetZ = homeZ + (random.nextFloat() - 0.5f) * 5f;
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
        ground = createGround(18f, 13.5f, 24);
        lastFrameNs = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES20.glViewport(0, 0, width, height);
        Matrix.perspectiveM(projection, 0, 43f, (float) width / (float) height, 0.1f, 120f);
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        long now = System.nanoTime();
        float dt = Math.min(0.08f, Math.max(0f, (now - lastFrameNs) / 1_000_000_000f));
        lastFrameNs = now;

        if (!paused) updateSimulation(dt);

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        float eyeY = cameraDistance * 0.72f;
        float eyeZ = cameraDistance * 0.94f;
        Matrix.setLookAtM(view, 0,
            cameraX, eyeY, cameraZ + eyeZ,
            cameraX, 0f, cameraZ,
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
                int change = random.nextInt(11) - 5;
                if (change < 0 && population < 100) change = 1;
                population = Math.max(1, population + change);
                String[] events = {
                    "Весенние дожди помогли урожаю. Запасы поселений пополнились.",
                    "В лесу нашли залежи светящихся кристаллов. Маги изучают находку.",
                    "Каменный брод открыл новый торговый путь между поселениями.",
                    "В окрестностях заметили стаю опасных существ. Стража усилена.",
                    "Мастерская дворфов освоила новую технику обработки металла.",
                    "Из Сумеречной рощи пришёл странный магический сигнал."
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

    private void drawWorld() {
        draw(cube, 0xff183344, 0f, -0.75f, 0f, 80f, 0.35f, 80f, 0f);
        draw(ground, 0xff496c4d, 0f, -0.015f, 0f, 1f, 1f, 1f, 0f);

        // Raised terrain and the distant mountain ridge.
        draw(cone, 0xff536c66, -13f, 0f, -8.8f, 6.5f, 6.5f, 5.0f, -12f);
        draw(cone, 0xff65766d, -6.2f, 0f, -10.5f, 5.2f, 5.7f, 4.5f, 8f);
        draw(cone, 0xff52645f, 2.0f, 0f, -10.7f, 6.5f, 7.5f, 5.2f, -6f);
        draw(cone, 0xff718074, 10.2f, 0f, -9.0f, 7.0f, 6.0f, 5.0f, 14f);
        draw(sphere, 0xff55715a, -15.0f, 0.0f, 5.0f, 4.2f, 2.0f, 3.2f, 0f);
        draw(sphere, 0xff60785a, 14.5f, 0.0f, 7.0f, 4.0f, 1.8f, 3.5f, 0f);

        // River, banks and roads.
        drawStrip(-19f, -2.0f, -12f, 0.8f, 2.0f, 0xff244e63);
        drawStrip(-12f, 0.8f, -5f, 2.0f, 2.0f, 0xff244e63);
        drawStrip(-5f, 2.0f, 2f, -0.1f, 2.0f, 0xff244e63);
        drawStrip(2f, -0.1f, 10f, 1.5f, 2.0f, 0xff244e63);
        drawStrip(10f, 1.5f, 19f, -1.4f, 2.0f, 0xff244e63);
        drawStrip(-19f, -2.0f, -12f, 0.8f, 0.62f, 0xff4b9ab2);
        drawStrip(-12f, 0.8f, -5f, 2.0f, 0.62f, 0xff4b9ab2);
        drawStrip(-5f, 2.0f, 2f, -0.1f, 0.62f, 0xff4b9ab2);
        drawStrip(2f, -0.1f, 10f, 1.5f, 0.62f, 0xff4b9ab2);
        drawStrip(10f, 1.5f, 19f, -1.4f, 0.62f, 0xff4b9ab2);

        drawStrip(-10f, -5f, 0f, 8f, 0.42f, 0xff9a805d);
        drawStrip(0f, 8f, 10f, -5f, 0.42f, 0xff9a805d);
        drawStrip(-10f, -5f, 10f, -5f, 0.42f, 0xff9a805d);

        drawSettlement(-10f, -5f, 0);
        drawSettlement(10f, -5f, 1);
        drawSettlement(0f, 8f, 2);

        for (float[] t : treeData) {
            float s = t[2];
            draw(cylinder, 0xff634a32, t[0], 0f, t[1], 0.17f*s, 1.05f*s, 0.17f*s, 0f);
            draw(cone, 0xff26583d, t[0], 0.72f*s, t[1], 1.15f*s, 2.5f*s, 1.15f*s, 0f);
            draw(cone, 0xff34754b, t[0], 1.35f*s, t[1], 0.82f*s, 1.9f*s, 0.82f*s, 0f);
        }

        for (int i = 0; i < 8; i++) {
            float x = -14f + i * 4f;
            float z = (i % 2 == 0) ? 2.7f : 5.1f;
            draw(cone, 0xff9879d8, x, 0.02f, z, 0.36f, 1.25f, 0.36f, i * 17f);
            draw(cone, 0xffc7b1ff, x, 0.55f, z, 0.15f, 0.75f, 0.15f, i * 17f);
        }

        for (Agent a : agents) drawAgent(a);
    }

    private void drawSettlement(float cx, float cz, int style) {
        for (int i = 0; i < 9; i++) {
            float x = cx + (i % 3 - 1) * 1.75f;
            float z = cz + (i / 3 - 1) * 1.55f;
            drawHouse(x, z, style, i);
        }
        draw(cylinder, 0xff8e744e, cx, 0f, cz - 3.1f, 0.13f, 1.1f, 0.13f, 0f);
        draw(cone, 0xffd7b56e, cx, 0.95f, cz - 3.1f, 0.85f, 1.1f, 0.85f, 0f);
    }

    private void drawHouse(float x, float z, int style, int index) {
        int wall = style == 1 ? 0xff858983 : (style == 2 ? 0xff7c786e : 0xffa9815b);
        int roof = style == 2 ? 0xff536778 : (style == 1 ? 0xff665348 : 0xff754b43);
        draw(cube, wall, x, 0.55f, z, 1.35f, 1.1f + (index % 2) * 0.12f, 1.2f, 0f);
        draw(cone, roof, x, 1.08f, z, 1.65f, 1.15f, 1.48f, 45f);
        draw(cube, 0xff4d392f, x, 0.32f, z + 0.61f, 0.28f, 0.64f, 0.045f, 0f);
        draw(cube, 0xffe6c27b, x - 0.42f, 0.72f, z + 0.615f, 0.22f, 0.25f, 0.05f, 0f);
    }

    private void drawAgent(Agent a) {
        float bob = (float) Math.sin(a.animation) * 0.07f;
        draw(sphere, 0x50101915, a.x, 0.035f, a.z, 0.34f, 0.025f, 0.27f, 0f);
        if (a.id == selected) {
            draw(ring, 0xffffd77b, a.x, 0.08f, a.z, 0.78f, 1f, 0.78f, 0f);
        }
        draw(sphere, RACE_COLORS[a.race], a.x, 0.55f + bob, a.z, 0.27f, 0.43f, 0.24f, 0f);
        draw(sphere, 0xffe5c4a0, a.x, 1.08f + bob, a.z, 0.205f, 0.205f, 0.205f, 0f);
        draw(sphere, a.race == 1 ? 0xff396c4a : 0xff49382e,
            a.x, 1.23f + bob, a.z, 0.19f, 0.07f, 0.19f, 0f);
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
        float[] center = {0f, 0f, 0f};
        for (int i = 0; i < segments; i++) {
            double a0 = 2.0 * Math.PI * i / segments;
            double a1 = 2.0 * Math.PI * (i+1) / segments;
            float[] p0 = {(float)Math.cos(a0)*rx, 0f, (float)Math.sin(a0)*rz};
            float[] p1 = {(float)Math.cos(a1)*rx, 0f, (float)Math.sin(a1)*rz};
            addTriangle(v, center, p0, p1);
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
        if (selected < 0 || selected >= agents.size()) {
            return "НАБЛЮДЕНИЕ\nКоснись жителя на карте, чтобы открыть его профиль.";
        }
        Agent a = agents.get(selected);
        return "ЖИТЕЛЬ #" + (a.id + 1) + "\n" +
            RACES[a.race] + "  •  " + a.age + " лет\n" +
            a.job + "  •  Магический потенциал: " + (a.id % 5 + 1) + "/5";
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
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() >= 2) {
                    pinchDistance = pointerDistance(event);
                }
                touchMoved = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() >= 2) {
                    float next = pointerDistance(event);
                    if (pinchDistance > 0f && next > 0f) {
                        cameraDistance *= pinchDistance / next;
                        cameraDistance = Math.max(21f, Math.min(52f, cameraDistance));
                    }
                    pinchDistance = next;
                    touchMoved = true;
                } else {
                    float dx = x - lastX;
                    float dy = y - lastY;
                    if (Math.abs(x - downX) + Math.abs(y - downY) > 10f) touchMoved = true;
                    cameraX -= dx * cameraDistance / Math.max(1, width) * 1.7f;
                    cameraZ += dy * cameraDistance / Math.max(1, height) * 1.7f;
                    lastX = x;
                    lastY = y;
                }
                requestRender();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                pinchDistance = 0f;
                return true;
            case MotionEvent.ACTION_UP:
                if (!touchMoved) selectAt(x, y);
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
        return (float) Math.sqrt(dx*dx + dy*dy);
    }

    private static class Agent {
        final int id;
        final int race;
        final int age;
        final String job;
        float x, z, targetX, targetZ, animation;
        Agent(int id, float x, float z, int race, int age, String job) {
            this.id = id;
            this.x = x;
            this.z = z;
            this.race = race;
            this.age = age;
            this.job = job;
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
