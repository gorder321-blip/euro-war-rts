package com.eurowar.rts;

import android.graphics.RectF;

/**
 * Fog of war for the human player.
 *
 * A coarse grid over the whole battlefield stores what the player's vehicles can currently see.
 * Visibility is computed by casting rays from every friendly vehicle: a ray stops at the first
 * building it meets, so everything behind houses stays hidden. The player's own deployment zone is
 * always visible. Values are smoothed over time so the fog edge fades instead of popping.
 *
 * The grid is uploaded to the GPU as a small luminance texture and used by the terrain shader
 * (dark = hidden), and also drawn on the minimap.
 */
public class FogOfWar {
    public static final float CELL = 25f;
    public static final int RAY_COUNT = 240;

    public final int cols;
    public final int rows;
    /** Smoothed visibility 0..1 per cell. */
    public final float[] value;
    /** Same data as 8-bit luminance for the GL texture (0 = hidden, 255 = visible). */
    public final byte[] pixels;
    /** Incremented whenever pixels were refreshed. */
    public int version = 0;

    private final boolean[] target;
    private final VillageMap map;
    private final float[] cosTable = new float[RAY_COUNT];
    private final float[] sinTable = new float[RAY_COUNT];
    private float accum = 0f;
    private boolean snapNext = true;

    public FogOfWar(VillageMap map) {
        this.map = map;
        this.cols = (int) Math.ceil(VillageMap.WIDTH / CELL);
        this.rows = (int) Math.ceil(VillageMap.HEIGHT / CELL);
        this.value = new float[cols * rows];
        this.pixels = new byte[cols * rows];
        this.target = new boolean[cols * rows];
        for (int i = 0; i < RAY_COUNT; i++) {
            double a = (Math.PI * 2.0 * i) / RAY_COUNT;
            cosTable[i] = (float) Math.cos(a);
            sinTable[i] = (float) Math.sin(a);
        }
    }

    /** Forget everything (new battle): fog snaps to the new state on the next update. */
    public void reset() {
        java.util.Arrays.fill(value, 0f);
        java.util.Arrays.fill(target, false);
        snapNext = true;
        accum = 1f;
    }

    public void update(float dt, GameEngine engine) {
        accum += dt;
        if (accum >= 0.10f) {
            accum = 0f;
            recompute(engine);
        }

        float k = snapNext ? 1f : Math.min(1f, dt * 10f);
        for (int i = 0; i < value.length; i++) {
            float t = target[i] ? 1f : 0f;
            float v = value[i];
            if (v != t) {
                v += (t - v) * k;
                if (Math.abs(t - v) < 0.01f) v = t;
                value[i] = v;
            }
            pixels[i] = (byte) (int) (v * 255f);
        }
        snapNext = false;
        version++;
    }

    private void recompute(GameEngine engine) {
        java.util.Arrays.fill(target, false);

        // Own deployment zone is always known territory
        RectF zone = map.getDeploymentZone(engine.playerFaction);
        markRect(zone.left, zone.top, zone.right, zone.bottom);

        boolean[] houseSeen = new boolean[map.houses.size()];

        for (int i = 0; i < engine.units.size(); i++) {
            Unit u = engine.units.get(i);
            if (!u.alive || u.faction != engine.playerFaction) continue;
            float range = u.type.visionRange;

            // Small always-visible disc around the vehicle itself
            markDisc(u.x, u.y, Math.min(70f, range));

            for (int r = 0; r < RAY_COUNT; r++) {
                float dx = cosTable[r];
                float dy = sinTable[r];
                float hit = map.castRay(u.x, u.y, dx, dy, range);
                if (map.lastRayHitHouse >= 0) {
                    houseSeen[map.lastRayHitHouse] = true;
                }
                // Light the ground up to (just past) the first wall hit
                float end = Math.min(range, hit + CELL * 0.4f);
                for (float s = 0f; s <= end; s += CELL * 0.5f) {
                    markPoint(u.x + dx * s, u.y + dy * s);
                }
            }
        }

        // Buildings that were hit are visible as a whole (walls and roof), but not what is behind them
        for (int h = 0; h < houseSeen.length; h++) {
            if (!houseSeen[h]) continue;
            RectF r = map.houses.get(h).rect;
            markRect(r.left - 4f, r.top - 4f, r.right + 4f, r.bottom + 4f);
        }
    }

    private void markPoint(float x, float y) {
        int cx = (int) (x / CELL);
        int cy = (int) (y / CELL);
        if (cx < 0 || cy < 0 || cx >= cols || cy >= rows) return;
        target[cy * cols + cx] = true;
    }

    private void markDisc(float x, float y, float radius) {
        int c0 = Math.max(0, (int) ((x - radius) / CELL));
        int c1 = Math.min(cols - 1, (int) ((x + radius) / CELL));
        int r0 = Math.max(0, (int) ((y - radius) / CELL));
        int r1 = Math.min(rows - 1, (int) ((y + radius) / CELL));
        float rr = radius * radius;
        for (int cy = r0; cy <= r1; cy++) {
            for (int cx = c0; cx <= c1; cx++) {
                float px = (cx + 0.5f) * CELL - x;
                float py = (cy + 0.5f) * CELL - y;
                if (px * px + py * py <= rr) target[cy * cols + cx] = true;
            }
        }
    }

    private void markRect(float left, float top, float right, float bottom) {
        int c0 = Math.max(0, (int) (left / CELL));
        int c1 = Math.min(cols - 1, (int) (right / CELL));
        int r0 = Math.max(0, (int) (top / CELL));
        int r1 = Math.min(rows - 1, (int) (bottom / CELL));
        for (int cy = r0; cy <= r1; cy++) {
            for (int cx = c0; cx <= c1; cx++) {
                target[cy * cols + cx] = true;
            }
        }
    }

    /** Smoothed visibility (0..1) at a world position. */
    public float visibilityAt(float x, float y) {
        int cx = (int) (x / CELL);
        int cy = (int) (y / CELL);
        if (cx < 0 || cy < 0 || cx >= cols || cy >= rows) return 0f;
        return value[cy * cols + cx];
    }

    public boolean isVisible(float x, float y) {
        return visibilityAt(x, y) > 0.5f;
    }
}
