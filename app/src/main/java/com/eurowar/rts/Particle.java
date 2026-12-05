package com.eurowar.rts;

/**
 * 3D visual effects: explosions, shockwaves, smoke plumes, sparks, tread marks, floating labels.
 */
public class Particle {
    public enum Kind {
        FIRE,
        SMOKE,
        SPARK,
        SHOCKWAVE,
        CRATER,
        TREAD,
        TEXT
    }

    public final Kind kind;
    public float x;
    public float y;
    public float z; // 3D height above ground
    public float vx;
    public float vy;
    public float vz;
    public float gravity;
    public float size;
    public float endSize;
    public float angle;
    public float life;
    public float maxLife;
    public int color;
    public String text;

    public Particle(Kind kind, float x, float y, float vx, float vy,
                    float size, float endSize, float maxLife, int color) {
        this(kind, x, y, 0f, vx, vy, 0f, 0f, size, endSize, maxLife, color);
    }

    public Particle(Kind kind, float x, float y, float z,
                    float vx, float vy, float vz, float gravity,
                    float size, float endSize, float maxLife, int color) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.gravity = gravity;
        this.size = size;
        this.endSize = endSize;
        this.maxLife = maxLife;
        this.life = maxLife;
        this.color = color;
    }

    public void update(float dt) {
        x += vx * dt;
        y += vy * dt;
        z += vz * dt;
        vz -= gravity * dt;
        if (z < 0f) {
            z = 0f;
            vz = -vz * 0.25f;
        }
        if (kind == Kind.FIRE || kind == Kind.SMOKE || kind == Kind.SPARK) {
            float damp = 1f - Math.min(0.9f, dt * 2.2f);
            vx *= damp;
            vy *= damp;
            if (kind == Kind.SMOKE) {
                vz += 18f * dt; // buoyancy
            }
        }
        life -= dt;
    }

    public float progress() {
        if (maxLife <= 0f) return 1f;
        return 1f - Math.max(0f, life / maxLife);
    }

    public boolean isDead() {
        return life <= 0f;
    }
}


