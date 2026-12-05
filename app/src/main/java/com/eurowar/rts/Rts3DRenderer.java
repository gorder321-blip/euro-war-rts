package com.eurowar.rts;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * OpenGL ES 2.0 3D renderer for EuroWar RTS.
 * Renders the 3D village battlefield, detailed real-life tanks and BMPs,
 * 3D tracer projectiles, 3D explosions/smoke, tactical rings, and handles 3D raycasting.
 */
public class Rts3DRenderer implements GLSurfaceView.Renderer {

    private final GameEngine engine;
    private final Object engineLock;
    private final Runnable onFrameDrawn;

    private World3DBuilder world3D;
    private TankModelBuilder tankModels;

    // Reusable dynamic primitive meshes
    private GlMesh unitCubeMesh;
    private GlMesh sphereMesh;
    private GlMesh ringMesh;
    private GlMesh discMesh;

    // Shader handles
    private int program;
    private int aPosLoc, aNormalLoc, aColorLoc;
    private int uMvpLoc, uModelLoc, uTintLoc, uFogColorLoc, uCamPosLoc, uAlphaLoc, uUnlitLoc;
    private int uFogTexLoc, uFogOnLoc, uFogApplyLoc, uMapSizeLoc;

    // Fog-of-war texture (one luminance texel per FogOfWar cell)
    private int fogTexId = 0;
    private java.nio.ByteBuffer fogBuffer;

    // Muted overcast sky / distance haze color
    private static final float SKY_R = 0.50f, SKY_G = 0.55f, SKY_B = 0.58f;

    // Matrices
    private final float[] projMatrix = new float[16];
    private final float[] viewMatrix = new float[16];
    private final float[] vpMatrix = new float[16];
    private final float[] invVpMatrix = new float[16];
    private final float[] modelMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];

    // Thread-safe snapshot of VP & invVP for touch raycasting on UI thread
    private final Object matrixLock = new Object();
    private final float[] snapVpMatrix = new float[16];
    private final float[] snapInvVpMatrix = new float[16];
    private boolean snapMatricesValid = false;
    private int viewWidth = 1280;
    private int viewHeight = 720;

    private long lastNs = 0L;
    private float animTime = 0f;

    // Showcase units for live 3D menu background
    private final Unit[] menuShowcase = new Unit[4];

    private static final String VERTEX_SHADER =
        "uniform mat4 uMVP;\n" +
        "uniform mat4 uModel;\n" +
        "attribute vec3 aPos;\n" +
        "attribute vec3 aNormal;\n" +
        "attribute vec3 aColor;\n" +
        "varying vec3 vColor;\n" +
        "varying vec3 vNormal;\n" +
        "varying vec3 vWorldPos;\n" +
        "void main() {\n" +
        "    vec4 wp = uModel * vec4(aPos, 1.0);\n" +
        "    vWorldPos = wp.xyz;\n" +
        "    vNormal = normalize((uModel * vec4(aNormal, 0.0)).xyz);\n" +
        "    vColor = aColor;\n" +
        "    gl_Position = uMVP * vec4(aPos, 1.0);\n" +
        "}\n";

    private static final String FRAGMENT_SHADER =
        "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
        "precision highp float;\n" +
        "#else\n" +
        "precision mediump float;\n" +
        "#endif\n" +
        "uniform vec3 uTint;\n" +
        "uniform vec3 uFogColor;\n" +
        "uniform vec3 uCamPos;\n" +
        "uniform float uAlpha;\n" +
        "uniform float uUnlit;\n" +
        "uniform sampler2D uFogTex;\n" +
        "uniform float uFogOn;\n" +
        "uniform float uFogApply;\n" +
        "uniform vec2 uMapSize;\n" +
        "varying vec3 vColor;\n" +
        "varying vec3 vNormal;\n" +
        "varying vec3 vWorldPos;\n" +
        "void main() {\n" +
        "    vec3 n = normalize(vNormal);\n" +
        // low, warm overcast-afternoon sun
        "    vec3 sunDir = normalize(vec3(0.46, 0.62, 0.34));\n" +
        "    float diff = max(dot(n, sunDir), 0.0);\n" +
        "    float hemi = 0.34 + 0.10 * n.y;\n" +
        "    vec3 viewDir = normalize(uCamPos - vWorldPos);\n" +
        "    vec3 halfVec = normalize(sunDir + viewDir);\n" +
        "    float spec = pow(max(dot(n, halfVec), 0.0), 18.0) * 0.05;\n" +
        "    float shade = mix(hemi + 0.50 * diff, 1.0, uUnlit);\n" +
        // desaturate the albedo a little so colors look dull and real instead of cartoon-bright
        "    float lum = dot(vColor, vec3(0.299, 0.587, 0.114));\n" +
        "    vec3 albedo = mix(vec3(lum), vColor, 0.78) * 0.90;\n" +
        "    vec3 baseCol = albedo * uTint * shade + vec3(spec * (1.0 - uUnlit));\n" +
        // fog of war: hidden ground / buildings become dark and cold
        "    if (uFogOn > 0.5 && uFogApply > 0.5) {\n" +
        "        float vis = texture2D(uFogTex, vWorldPos.xz / uMapSize).r;\n" +
        "        vec3 hidden = baseCol * 0.34 * vec3(0.86, 0.94, 1.08);\n" +
        "        baseCol = mix(hidden, baseCol, vis);\n" +
        "    }\n" +
        // atmospheric haze toward the horizon
        "    float dist = length(vWorldPos - uCamPos);\n" +
        "    float fog = clamp((dist - 900.0) / 1900.0, 0.0, 0.72);\n" +
        "    vec3 finalCol = mix(baseCol, uFogColor, fog * (1.0 - uUnlit * 0.7));\n" +
        "    gl_FragColor = vec4(finalCol, uAlpha);\n" +
        "}\n";

    public Rts3DRenderer(GameEngine engine, Object engineLock, Runnable onFrameDrawn) {
        this.engine = engine;
        this.engineLock = engineLock;
        this.onFrameDrawn = onFrameDrawn;

        // 4 real-life vehicles staged in the central village square for the 3D menu backdrop
        menuShowcase[0] = new Unit(Faction.UKRAINE, UnitType.TANK, 1725f, 1060f, 0.15f);
        menuShowcase[1] = new Unit(Faction.UKRAINE, UnitType.BMP, 1715f, 1135f, -0.10f);
        menuShowcase[2] = new Unit(Faction.RUSSIA, UnitType.TANK, 1875f, 1065f, (float) Math.PI - 0.15f);
        menuShowcase[3] = new Unit(Faction.RUSSIA, UnitType.BMP, 1885f, 1140f, (float) Math.PI + 0.12f);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(SKY_R, SKY_G, SKY_B, 1.0f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glCullFace(GLES20.GL_BACK);

        program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        aPosLoc = GLES20.glGetAttribLocation(program, "aPos");
        aNormalLoc = GLES20.glGetAttribLocation(program, "aNormal");
        aColorLoc = GLES20.glGetAttribLocation(program, "aColor");
        uMvpLoc = GLES20.glGetUniformLocation(program, "uMVP");
        uModelLoc = GLES20.glGetUniformLocation(program, "uModel");
        uTintLoc = GLES20.glGetUniformLocation(program, "uTint");
        uFogColorLoc = GLES20.glGetUniformLocation(program, "uFogColor");
        uCamPosLoc = GLES20.glGetUniformLocation(program, "uCamPos");
        uAlphaLoc = GLES20.glGetUniformLocation(program, "uAlpha");
        uUnlitLoc = GLES20.glGetUniformLocation(program, "uUnlit");
        uFogTexLoc = GLES20.glGetUniformLocation(program, "uFogTex");
        uFogOnLoc = GLES20.glGetUniformLocation(program, "uFogOn");
        uFogApplyLoc = GLES20.glGetUniformLocation(program, "uFogApply");
        uMapSizeLoc = GLES20.glGetUniformLocation(program, "uMapSize");

        createFogTexture();

        world3D = new World3DBuilder(engine.map);
        world3D.uploadAll();

        tankModels = new TankModelBuilder();
        tankModels.uploadAll();

        unitCubeMesh = new GlMesh(36);
        unitCubeMesh.addBox(0f, 0f, 0f, 1f, 1f, 1f, 0xFFFFFFFF);
        unitCubeMesh.uploadToGpu();

        sphereMesh = new GlMesh(400);
        sphereMesh.addSphere(0f, 0f, 0f, 1f, 1f, 1f, 6, 10, 0xFFFFFFFF);
        sphereMesh.uploadToGpu();

        ringMesh = new GlMesh(160);
        ringMesh.addRingY(0f, 0f, 0f, 0.84f, 1.0f, 24, 0xFFFFFFFF);
        ringMesh.uploadToGpu();

        discMesh = new GlMesh(80);
        discMesh.addCylinderY(0f, 0f, 0f, 1f, 1f, 0.05f, 16, 0xFFFFFFFF);
        discMesh.uploadToGpu();

        lastNs = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewWidth = Math.max(1, width);
        viewHeight = Math.max(1, height);
        GLES20.glViewport(0, 0, viewWidth, viewHeight);
        float aspect = (float) viewWidth / (float) viewHeight;
        Matrix.perspectiveM(projMatrix, 0, 44f, aspect, 18f, 6500f);

        synchronized (engineLock) {
            engine.setScreenSize(viewWidth, viewHeight);
        }
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = (now - lastNs) / 1_000_000_000f;
        lastNs = now;
        if (dt > 0.05f) dt = 0.05f;
        if (dt < 0f) dt = 0.016f;
        animTime += dt;

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(program);
        GLES20.glUniform3f(uFogColorLoc, SKY_R, SKY_G, SKY_B);

        float targetX, targetZ, camDist, pitchDeg, yawDeg;
        boolean isMenu;

        synchronized (engineLock) {
            engine.update(dt);
            isMenu = (engine.state == GameEngine.GameState.MENU);
            if (isMenu) {
                targetX = 1800f;
                targetZ = 1100f;
                camDist = 235f;
                pitchDeg = 27f;
                yawDeg = animTime * 11f;
            } else {
                targetX = engine.camX;
                targetZ = engine.camY;
                camDist = engine.camDist;
                pitchDeg = engine.camPitchDeg;
                yawDeg = engine.camYawDeg;
            }
            if (!isMenu) {
                uploadFogTextureIfChanged();
            }
        }

        // Fog-of-war texture on unit 0 (shader samples it for terrain, houses, trees)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fogTexId);
        GLES20.glUniform1i(uFogTexLoc, 0);
        GLES20.glUniform1f(uFogOnLoc, isMenu ? 0.0f : 1.0f);
        GLES20.glUniform2f(uMapSizeLoc, engine.fog.cols * FogOfWar.CELL, engine.fog.rows * FogOfWar.CELL);
        GLES20.glUniform1f(uFogApplyLoc, 0.0f);

        double pitchRad = Math.toRadians(pitchDeg);
        double yawRad = Math.toRadians(yawDeg);
        float horiz = (float) (camDist * Math.cos(pitchRad));
        float eyeY = (float) (camDist * Math.sin(pitchRad));
        float eyeX = targetX + (float) (horiz * Math.sin(yawRad));
        float eyeZ = targetZ + (float) (horiz * Math.cos(yawRad));

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, targetX, 0f, targetZ, 0f, 1f, 0f);
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0);
        Matrix.invertM(invVpMatrix, 0, vpMatrix, 0);

        synchronized (matrixLock) {
            System.arraycopy(vpMatrix, 0, snapVpMatrix, 0, 16);
            System.arraycopy(invVpMatrix, 0, snapInvVpMatrix, 0, 16);
            snapMatricesValid = true;
        }

        GLES20.glUniform3f(uCamPosLoc, eyeX, eyeY, eyeZ);

        // 1. Opaque pass: terrain, houses, foliage, vehicles
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUniform1f(uAlphaLoc, 1.0f);
        GLES20.glUniform1f(uUnlitLoc, 0.0f);
        GLES20.glUniform3f(uTintLoc, 1.0f, 1.0f, 1.0f);

        Matrix.setIdentityM(modelMatrix, 0);
        GLES20.glUniform1f(uFogApplyLoc, 1.0f);
        drawMeshWithModel(world3D.terrainMesh, modelMatrix);
        drawMeshWithModel(world3D.buildingsMesh, modelMatrix);
        drawMeshWithModel(world3D.foliageMesh, modelMatrix);
        GLES20.glUniform1f(uFogApplyLoc, 0.0f);

        synchronized (engineLock) {
            if (isMenu) {
                for (Unit u : menuShowcase) {
                    drawVehicle(u);
                }
            } else {
                for (int i = 0; i < engine.units.size(); i++) {
                    Unit vu = engine.units.get(i);
                    if (isUnitShown(vu)) drawVehicle(vu);
                }
                drawProjectilesLocked();
            }

            // 2. Translucent pass: shadows, selection rings, orders, particles
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glDepthMask(false);

            // Static building/tree shadows
            GLES20.glUniform1f(uUnlitLoc, 1.0f);
            GLES20.glUniform3f(uTintLoc, 1.0f, 1.0f, 1.0f);
            GLES20.glUniform1f(uAlphaLoc, 0.28f);
            Matrix.setIdentityM(modelMatrix, 0);
            drawMeshWithModel(world3D.shadowMesh, modelMatrix);

            if (!isMenu) {
                drawUnitShadowsAndRingsLocked();
                drawOrderMarkersLocked();
                drawParticlesLocked();
            } else {
                for (Unit u : menuShowcase) {
                    drawGroundShadow(u.x, u.y, u.type.radius * 1.15f);
                }
            }

            GLES20.glDepthMask(true);
            GLES20.glDisable(GLES20.GL_BLEND);
        }

        if (onFrameDrawn != null) {
            onFrameDrawn.run();
        }
    }

    // -------------------------------------------------------------------------
    // Fog of war helpers
    // -------------------------------------------------------------------------

    private int lastFogVersion = -1;

    private void createFogTexture() {
        FogOfWar fw = engine.fog;
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        fogTexId = ids[0];
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fogTexId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        fogBuffer = java.nio.ByteBuffer.allocateDirect(fw.cols * fw.rows);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, fw.cols, fw.rows, 0,
                GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, fogBuffer);
        lastFogVersion = -1;
    }

    /** Must be called on the GL thread while holding the engine lock. */
    private void uploadFogTextureIfChanged() {
        FogOfWar fw = engine.fog;
        if (fw.version == lastFogVersion) return;
        lastFogVersion = fw.version;
        fogBuffer.clear();
        fogBuffer.put(fw.pixels);
        fogBuffer.position(0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fogTexId);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, fw.cols, fw.rows,
                GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, fogBuffer);
    }

    /** Enemy vehicles hidden in the fog (and wrecks / shots / smoke in unseen ground) are not drawn. */
    private boolean isUnitShown(Unit u) {
        if (u.faction == engine.playerFaction) return true;
        if (u.alive) return engine.isVisibleToPlayer(u);
        return engine.isPointVisibleToPlayer(u.x, u.y);
    }

    private void drawVehicle(Unit u) {
        TankModelBuilder.VehicleRig rig = tankModels.getRig(u.faction, u.type);

        if (u.alive) {
            GLES20.glUniform3f(uTintLoc, 1.0f, 1.0f, 1.0f);
        } else {
            // Charred blackened wreck
            GLES20.glUniform3f(uTintLoc, 0.18f, 0.17f, 0.16f);
        }
        GLES20.glUniform1f(uAlphaLoc, 1.0f);
        GLES20.glUniform1f(uUnlitLoc, 0.0f);

        float bodyDeg = (float) -Math.toDegrees(u.bodyAngle);
        float turretDeg = (float) -Math.toDegrees(u.turretAngle + (u.alive ? 0f : 0.38f));

        // 1. Hull
        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.translateM(modelMatrix, 0, u.x, 0f, u.y);
        Matrix.rotateM(modelMatrix, 0, bodyDeg, 0f, 1f, 0f);
        if (!u.alive) {
            Matrix.rotateM(modelMatrix, 0, 6.5f, 1f, 0f, 0f);
        }
        drawMeshWithModel(rig.hull, modelMatrix);

        // Compute world position of turret pivot (transformed by hull matrix)
        float cosB = (float) Math.cos(u.bodyAngle);
        float sinB = (float) Math.sin(u.bodyAngle);
        float turWorldX = u.x + rig.turretPivotX * cosB;
        float turWorldZ = u.y + rig.turretPivotX * sinB;

        // 2. Turret
        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.translateM(modelMatrix, 0, turWorldX, rig.turretPivotY, turWorldZ);
        Matrix.rotateM(modelMatrix, 0, turretDeg, 0f, 1f, 0f);
        if (!u.alive) {
            Matrix.rotateM(modelMatrix, 0, 8f, 0f, 0f, 1f);
        }
        drawMeshWithModel(rig.turret, modelMatrix);

        // 3. Barrel (with live firing recoil along local -X!)
        Matrix.translateM(modelMatrix, 0, rig.barrelOffsetX - u.recoil, rig.barrelOffsetY, 0f);
        drawMeshWithModel(rig.barrel, modelMatrix);

        // 4. Muzzle flash starburst
        if (u.alive && u.flashTimer > 0f) {
            float fScale = (u.type == UnitType.TANK ? 5.2f : 2.8f) * (u.flashTimer / 0.11f);
            float muzzleOffset = rig.muzzleDistFromTurret - rig.barrelOffsetX;
            Matrix.translateM(modelMatrix, 0, muzzleOffset, 0f, 0f);
            Matrix.scaleM(modelMatrix, 0, fScale * 1.4f, fScale, fScale);
            GLES20.glUniform1f(uUnlitLoc, 1.0f);
            GLES20.glUniform3f(uTintLoc, 1.0f, 0.85f, 0.30f);
            drawMeshWithModel(sphereMesh, modelMatrix);
            GLES20.glUniform1f(uUnlitLoc, 0.0f);
        }
    }

    private void drawProjectilesLocked() {
        GLES20.glUniform1f(uUnlitLoc, 1.0f);
        for (int i = 0; i < engine.projectiles.size(); i++) {
            Projectile p = engine.projectiles.get(i);
            if (!p.active) continue;
            if (p.ownerFaction != engine.playerFaction && !engine.isPointVisibleToPlayer(p.x, p.y)) continue;

            float yH = (p.sourceType == UnitType.TANK) ? 13.4f : 10.9f;
            float deg = (float) -Math.toDegrees(p.angle);
            float len = (p.sourceType == UnitType.TANK) ? 13f : 8.5f;
            float thick = (p.sourceType == UnitType.TANK) ? 1.35f : 0.85f;

            // Bright tracer core
            Matrix.setIdentityM(modelMatrix, 0);
            Matrix.translateM(modelMatrix, 0, p.x, yH, p.y);
            Matrix.rotateM(modelMatrix, 0, deg, 0f, 1f, 0f);
            Matrix.scaleM(modelMatrix, 0, len, thick, thick);
            if (p.ownerFaction == Faction.UKRAINE) {
                GLES20.glUniform3f(uTintLoc, 1.0f, 0.88f, 0.25f);
            } else {
                GLES20.glUniform3f(uTintLoc, 1.0f, 0.45f, 0.15f);
            }
            drawMeshWithModel(unitCubeMesh, modelMatrix);

            // Trailing tail
            Matrix.setIdentityM(modelMatrix, 0);
            Matrix.translateM(modelMatrix, 0, p.x - (float) Math.cos(p.angle) * len * 0.9f,
                    yH, p.y - (float) Math.sin(p.angle) * len * 0.9f);
            Matrix.rotateM(modelMatrix, 0, deg, 0f, 1f, 0f);
            Matrix.scaleM(modelMatrix, 0, len * 1.4f, thick * 0.6f, thick * 0.6f);
            GLES20.glUniform3f(uTintLoc, 1.0f, 0.60f, 0.15f);
            drawMeshWithModel(unitCubeMesh, modelMatrix);
        }
        GLES20.glUniform1f(uUnlitLoc, 0.0f);
    }

    private void drawGroundShadow(float x, float z, float radius) {
        GLES20.glUniform3f(uTintLoc, 0.08f, 0.10f, 0.07f);
        GLES20.glUniform1f(uAlphaLoc, 0.36f);
        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.translateM(modelMatrix, 0, x - 8.5f, 0.25f, z - 6.5f);
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius * 0.82f);
        drawMeshWithModel(discMesh, modelMatrix);
    }

    private void drawUnitShadowsAndRingsLocked() {
        GLES20.glUniform1f(uUnlitLoc, 1.0f);
        for (int i = 0; i < engine.units.size(); i++) {
            Unit u = engine.units.get(i);
            if (!isUnitShown(u)) continue;
            drawGroundShadow(u.x, u.y, u.type.radius * 1.15f);

            if (!u.alive) continue;

            // Spawn pulse ring
            if (u.spawnPulse > 0f) {
                float r = u.type.radius + (1f - u.spawnPulse) * 26f;
                GLES20.glUniform3f(uTintLoc, 0.35f, 0.95f, 0.45f);
                GLES20.glUniform1f(uAlphaLoc, u.spawnPulse * 0.85f);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, u.x, 0.55f, u.y);
                Matrix.scaleM(modelMatrix, 0, r, 1f, r);
                drawMeshWithModel(ringMesh, modelMatrix);
            }

            // Selection ring
            if (u.selected) {
                float pulse = 1.0f + 0.06f * (float) Math.sin(animTime * 6f);
                float r = (u.type.radius + 7.5f) * pulse;
                GLES20.glUniform3f(uTintLoc, 0.35f, 1.0f, 0.45f);
                GLES20.glUniform1f(uAlphaLoc, 0.88f);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, u.x, 0.65f, u.y);
                Matrix.scaleM(modelMatrix, 0, r, 1f, r);
                drawMeshWithModel(ringMesh, modelMatrix);
            } else {
                // Subtle faction ring on ground for instant tactical readability
                float r = u.type.radius + 3.5f;
                if (u.faction == Faction.UKRAINE) {
                    GLES20.glUniform3f(uTintLoc, 0.22f, 0.62f, 1.0f);
                } else {
                    GLES20.glUniform3f(uTintLoc, 0.96f, 0.28f, 0.22f);
                }
                GLES20.glUniform1f(uAlphaLoc, 0.45f);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, u.x, 0.42f, u.y);
                Matrix.scaleM(modelMatrix, 0, r, 1f, r);
                drawMeshWithModel(ringMesh, modelMatrix);
            }
        }
    }

    private void drawOrderMarkersLocked() {
        GLES20.glUniform1f(uUnlitLoc, 1.0f);
        for (int i = 0; i < engine.units.size(); i++) {
            Unit u = engine.units.get(i);
            if (!u.alive || !u.selected) continue;

            if (u.hasMoveOrder) {
                drawGroundLine(u.x, u.y, u.moveTargetX, u.moveTargetY, 1.5f, 0.35f, 1.0f, 0.45f, 0.65f);
                drawGroundRing(u.moveTargetX, u.moveTargetY, 11f, 0.35f, 1.0f, 0.45f, 0.85f);
            }
            if (u.attackTarget != null && u.attackTarget.alive && u.explicitOrder) {
                drawGroundLine(u.x, u.y, u.attackTarget.x, u.attackTarget.y, 1.8f, 1.0f, 0.28f, 0.22f, 0.72f);
                float pulseR = u.attackTarget.type.radius + 9f + 3f * (float) Math.sin(animTime * 8f);
                drawGroundRing(u.attackTarget.x, u.attackTarget.y, pulseR, 1.0f, 0.25f, 0.20f, 0.90f);
            }
            if (u.hasGroundFireOrder) {
                drawGroundLine(u.x, u.y, u.fireTargetX, u.fireTargetY, 1.6f, 1.0f, 0.65f, 0.20f, 0.75f);
                drawGroundRing(u.fireTargetX, u.fireTargetY, 15f, 1.0f, 0.65f, 0.20f, 0.90f);
            }
        }
    }

    private void drawGroundLine(float x1, float z1, float x2, float z2, float width,
                                float r, float g, float b, float alpha) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len < 2f) return;
        float deg = (float) -Math.toDegrees(Math.atan2(dz, dx));
        GLES20.glUniform3f(uTintLoc, r, g, b);
        GLES20.glUniform1f(uAlphaLoc, alpha);
        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.translateM(modelMatrix, 0, (x1 + x2) * 0.5f, 0.55f, (z1 + z2) * 0.5f);
        Matrix.rotateM(modelMatrix, 0, deg, 0f, 1f, 0f);
        Matrix.scaleM(modelMatrix, 0, len, 0.2f, width);
        drawMeshWithModel(unitCubeMesh, modelMatrix);
    }

    private void drawGroundRing(float x, float z, float radius, float r, float g, float b, float alpha) {
        GLES20.glUniform3f(uTintLoc, r, g, b);
        GLES20.glUniform1f(uAlphaLoc, alpha);
        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.translateM(modelMatrix, 0, x, 0.62f, z);
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius);
        drawMeshWithModel(ringMesh, modelMatrix);
    }

    private void drawParticlesLocked() {
        GLES20.glUniform1f(uUnlitLoc, 1.0f);
        for (int i = 0; i < engine.particles.size(); i++) {
            Particle p = engine.particles.get(i);
            if (p.kind == Particle.Kind.TEXT) continue;
            if (!engine.isPointVisibleToPlayer(p.x, p.y)) continue;

            float prog = p.progress();
            float sz = p.size + (p.endSize - p.size) * prog;
            float alpha = 1f - prog;
            float cr = GlMesh.red(p.color);
            float cg = GlMesh.green(p.color);
            float cb = GlMesh.blue(p.color);

            if (p.kind == Particle.Kind.CRATER) {
                GLES20.glUniform3f(uTintLoc, cr, cg, cb);
                GLES20.glUniform1f(uAlphaLoc, 0.65f * alpha);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, p.x, 0.30f, p.y);
                Matrix.scaleM(modelMatrix, 0, sz, 1f, sz);
                drawMeshWithModel(discMesh, modelMatrix);
            } else if (p.kind == Particle.Kind.TREAD) {
                GLES20.glUniform3f(uTintLoc, cr, cg, cb);
                GLES20.glUniform1f(uAlphaLoc, 0.35f * alpha);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, p.x, 0.28f, p.y);
                Matrix.rotateM(modelMatrix, 0, (float) -Math.toDegrees(p.angle), 0f, 1f, 0f);
                Matrix.scaleM(modelMatrix, 0, 7f, 0.1f, 3.4f);
                drawMeshWithModel(unitCubeMesh, modelMatrix);
            } else if (p.kind == Particle.Kind.SHOCKWAVE) {
                drawGroundRing(p.x, p.y, sz, cr, cg, cb, alpha * 0.9f);
            } else if (p.kind == Particle.Kind.FIRE || p.kind == Particle.Kind.SMOKE) {
                GLES20.glUniform3f(uTintLoc, cr, cg, cb);
                GLES20.glUniform1f(uAlphaLoc, (p.kind == Particle.Kind.SMOKE ? 0.55f : 0.92f) * alpha);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, p.x, Math.max(1f, p.z), p.y);
                Matrix.scaleM(modelMatrix, 0, sz, sz, sz);
                drawMeshWithModel(sphereMesh, modelMatrix);
            } else if (p.kind == Particle.Kind.SPARK) {
                GLES20.glUniform3f(uTintLoc, cr, cg, cb);
                GLES20.glUniform1f(uAlphaLoc, alpha);
                Matrix.setIdentityM(modelMatrix, 0);
                Matrix.translateM(modelMatrix, 0, p.x, Math.max(0.5f, p.z), p.y);
                Matrix.scaleM(modelMatrix, 0, sz, sz, sz);
                drawMeshWithModel(unitCubeMesh, modelMatrix);
            }
        }
    }

    private void drawMeshWithModel(GlMesh mesh, float[] model) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0);
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, model, 0);
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0);
        mesh.draw(aPosLoc, aNormalLoc, aColorLoc);
    }

    // -------------------------------------------------------------------------
    // 3D Raycasting & Screen Projection (Thread-safe for UI touch handling)
    // -------------------------------------------------------------------------

    public boolean screenToGround(float sx, float sy, float[] outMapXY) {
        float[] inv = new float[16];
        int w, h;
        synchronized (matrixLock) {
            if (!snapMatricesValid) return false;
            System.arraycopy(snapInvVpMatrix, 0, inv, 0, 16);
            w = viewWidth;
            h = viewHeight;
        }
        float ndcX = (2f * sx / w) - 1f;
        float ndcY = 1f - (2f * sy / h);

        float[] nearIn = {ndcX, ndcY, -1f, 1f};
        float[] farIn = {ndcX, ndcY, 1f, 1f};
        float[] nearOut = new float[4];
        float[] farOut = new float[4];

        Matrix.multiplyMV(nearOut, 0, inv, 0, nearIn, 0);
        Matrix.multiplyMV(farOut, 0, inv, 0, farIn, 0);

        if (Math.abs(nearOut[3]) < 1e-5f || Math.abs(farOut[3]) < 1e-5f) return false;
        float nx = nearOut[0] / nearOut[3];
        float ny = nearOut[1] / nearOut[3];
        float nz = nearOut[2] / nearOut[3];
        float fx = farOut[0] / farOut[3];
        float fy = farOut[1] / farOut[3];
        float fz = farOut[2] / farOut[3];

        float dy = fy - ny;
        if (Math.abs(dy) < 1e-5f) return false;
        float t = -ny / dy;
        if (t < 0f) return false;

        outMapXY[0] = nx + t * (fx - nx);
        outMapXY[1] = nz + t * (fz - nz);
        return true;
    }

    public boolean projectToScreen(float wx, float wy, float wz, float[] outScreenXY) {
        float[] vp = new float[16];
        int w, h;
        synchronized (matrixLock) {
            if (!snapMatricesValid) return false;
            System.arraycopy(snapVpMatrix, 0, vp, 0, 16);
            w = viewWidth;
            h = viewHeight;
        }
        float[] in = {wx, wy, wz, 1f};
        float[] out = new float[4];
        Matrix.multiplyMV(out, 0, vp, 0, in, 0);
        if (out[3] <= 0.01f) return false;
        float ndcX = out[0] / out[3];
        float ndcY = out[1] / out[3];
        outScreenXY[0] = (ndcX + 1f) * 0.5f * w;
        outScreenXY[1] = (1f - ndcY) * 0.5f * h;
        return true;
    }

    public Unit pickUnitAtScreen(float sx, float sy, Faction factionFilter, float camDist) {
        float[] proj = new float[2];
        float maxPixelDist = Math.max(34f, Math.min(72f, 24000f / Math.max(200f, camDist)));
        float maxDistSq = maxPixelDist * maxPixelDist;

        Unit best = null;
        float bestDistSq = maxDistSq;
        List<Unit> units = engine.units;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.alive) continue;
            if (factionFilter != null && u.faction != factionFilter) continue;
            if (!engine.isVisibleToPlayer(u)) continue;
            if (!projectToScreen(u.x, 8f, u.y, proj)) continue;
            float dx = proj[0] - sx;
            float dy = proj[1] - sy;
            float dSq = dx * dx + dy * dy;
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = u;
            }
        }
        return best;
    }

    private int buildProgram(String vsSrc, String fsSrc) {
        int vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc);
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc);
        int prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, vs);
        GLES20.glAttachShader(prog, fs);
        GLES20.glLinkProgram(prog);
        return prog;
    }

    private int compileShader(int type, String src) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, src);
        GLES20.glCompileShader(shader);
        return shader;
    }
}


