package com.eurowar.rts;

import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Eastern European Village ("Село Степовое") tactical RTS map.
 * Designed with wide combat streets, village square, cover houses, pond, fields, and opposing deployment zones.
 */
public class VillageMap {
    public static final float WIDTH = 3600f;
    public static final float HEIGHT = 2200f;

    public static final float ZONE_MIN_Y = 60f;
    public static final float ZONE_MAX_Y = HEIGHT - 60f;

    // West = Ukraine, East = Russia
    public static final RectF UKRAINE_ZONE = new RectF(45f, ZONE_MIN_Y, 560f, ZONE_MAX_Y);
    public static final RectF RUSSIA_ZONE = new RectF(WIDTH - 560f, ZONE_MIN_Y, WIDTH - 45f, ZONE_MAX_Y);

    public static class RoadRect {
        public final RectF rect;
        public final boolean mainAsphalt;

        public RoadRect(float left, float top, float right, float bottom, boolean mainAsphalt) {
            this.rect = new RectF(left, top, right, bottom);
            this.mainAsphalt = mainAsphalt;
        }
    }

    public static class FieldPatch {
        public final RectF rect;
        public final boolean plowed;
        public final float furrowAngle;

        public FieldPatch(float left, float top, float right, float bottom, boolean plowed, float furrowAngle) {
            this.rect = new RectF(left, top, right, bottom);
            this.plowed = plowed;
            this.furrowAngle = furrowAngle;
        }
    }

    public static class House {
        public final RectF rect;
        public final RectF yardRect;
        public final int roofColor;
        public final int roofShadeColor;
        public final boolean ridgeHorizontal;
        public final boolean hasYard;

        public House(float x, float y, float w, float h, int roofColor, int roofShadeColor,
                     boolean ridgeHorizontal, boolean hasYard) {
            this.rect = new RectF(x, y, x + w, y + h);
            this.yardRect = new RectF(x - 22f, y - 18f, x + w + 22f, y + h + 18f);
            this.roofColor = roofColor;
            this.roofShadeColor = roofShadeColor;
            this.ridgeHorizontal = ridgeHorizontal;
            this.hasYard = hasYard;
        }
    }

    public static class Tree {
        public final float x;
        public final float y;
        public final float radius;
        public final int color;

        public Tree(float x, float y, float radius, int color) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.color = color;
        }
    }

    public static class Haystack {
        public final float x;
        public final float y;
        public final float radius;

        public Haystack(float x, float y, float radius) {
            this.x = x;
            this.y = y;
            this.radius = radius;
        }
    }

    public final List<FieldPatch> fields = new ArrayList<>();
    public final List<RoadRect> roads = new ArrayList<>();
    public final RectF villageSquare = new RectF(1670f, 995f, 1930f, 1205f);
    public final RectF pondRect = new RectF(1880f, 650f, 2090f, 770f);
    public final List<House> houses = new ArrayList<>();
    public final List<Tree> trees = new ArrayList<>();
    public final List<Haystack> haystacks = new ArrayList<>();

    public VillageMap() {
        buildTerrain();
    }

    private void buildTerrain() {
        final float cy = HEIGHT * 0.5f;           // 1100: main asphalt road axis
        final float northY = 470f;                // north dirt road axis
        final float southY = HEIGHT - 470f;       // south dirt road axis
        final float[] crossX = {1050f, 1800f, 2550f};

        // ---- Roads ----
        roads.add(new RoadRect(0f, cy - 48f, WIDTH, cy + 48f, true));
        roads.add(new RoadRect(300f, northY - 38f, WIDTH - 300f, northY + 38f, false));
        roads.add(new RoadRect(300f, southY - 38f, WIDTH - 300f, southY + 38f, false));
        for (float cx : crossX) {
            roads.add(new RoadRect(cx - 34f, northY - 38f, cx + 34f, southY + 38f, false));
        }
        // Entry connectors in deployment zones
        roads.add(new RoadRect(300f, northY - 38f, 368f, southY + 38f, false));
        roads.add(new RoadRect(WIDTH - 368f, northY - 38f, WIDTH - 300f, southY + 38f, false));
        // Outer ring lanes through the fields
        roads.add(new RoadRect(700f, 200f, 2900f, 262f, false));
        roads.add(new RoadRect(700f, HEIGHT - 262f, 2900f, HEIGHT - 200f, false));

        // ---- Fields around outskirts ----
        Random frng = new Random(777L);
        float[][] fieldBlocks = {
            {90f, 90f, 520f, 380f}, {90f, 1820f, 520f, 2110f},
            {WIDTH - 520f, 90f, WIDTH - 90f, 380f}, {WIDTH - 520f, 1820f, WIDTH - 90f, 2110f},
            {640f, 290f, 1000f, 420f}, {1100f, 290f, 1380f, 420f}, {1480f, 290f, 1750f, 420f},
            {1850f, 290f, 2120f, 420f}, {2220f, 290f, 2500f, 420f}, {2600f, 290f, 2960f, 420f},
            {640f, HEIGHT - 420f, 1000f, HEIGHT - 290f}, {1100f, HEIGHT - 420f, 1380f, HEIGHT - 290f},
            {1480f, HEIGHT - 420f, 1750f, HEIGHT - 290f}, {1850f, HEIGHT - 420f, 2120f, HEIGHT - 290f},
            {2220f, HEIGHT - 420f, 2500f, HEIGHT - 290f}, {2600f, HEIGHT - 420f, 2960f, HEIGHT - 290f},
        };
        for (float[] fb : fieldBlocks) {
            boolean plowed = frng.nextFloat() < 0.65f;
            fields.add(new FieldPatch(fb[0], fb[1], fb[2], fb[3], plowed, 0f));
        }

        // ---- Houses: village blocks between cross streets, denser toward the center ----
        int[] roofTops = {0xFF8E4A36, 0xFF5D656D, 0xFF45586A, 0xFF7A5738};
        int[] roofShades = {0xFF6A3828, 0xFF444B52, 0xFF2F4152, 0xFF5A3F29};
        Random hrng = new Random(20260705L);

        // Village blocks (x ranges between cross streets) split into north and south bands by the main road
        float[][] blockX = {{650f, 985f}, {1120f, 1730f}, {1870f, 2480f}, {2615f, 2950f}};
        float[][] bands = {
            {northY + 38f + 36f, cy - 48f - 40f},
            {cy + 48f + 40f, southY - 38f - 36f}
        };
        int colorIdx = 0;
        for (float[] bxr : blockX) {
            float x0 = bxr[0];
            float x1 = bxr[1];
            for (float[] band : bands) {
                float y0 = band[0];
                float y1 = band[1];
                float bandH = y1 - y0;
                int rows = Math.max(2, (int) (bandH / 150f));
                int cols = Math.max(1, (int) ((x1 - x0) / 130f));
                float cellW = (x1 - x0) / cols;
                float cellH = bandH / rows;
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < cols; c++) {
                        if (hrng.nextFloat() < 0.22f) continue; // fire lanes between buildings
                        float w = 70f + hrng.nextFloat() * 36f;
                        float h = 52f + hrng.nextFloat() * 26f;
                        float hx = x0 + c * cellW + (cellW - w) * (0.15f + 0.7f * hrng.nextFloat());
                        float hy = y0 + r * cellH + (cellH - h) * (0.15f + 0.7f * hrng.nextFloat());
                        RectF test = new RectF(hx - 24f, hy - 20f, hx + w + 24f, hy + h + 20f);
                        if (RectF.intersects(test, villageSquare) || RectF.intersects(test, pondRect)) continue;
                        boolean ok = true;
                        for (House o : houses) {
                            if (RectF.intersects(test, o.yardRect)) { ok = false; break; }
                        }
                        if (!ok) continue;
                        int ci = colorIdx++ % roofTops.length;
                        boolean ridgeH = hrng.nextFloat() < 0.7f;
                        boolean yard = hrng.nextFloat() < 0.5f;
                        houses.add(new House(hx, hy, w, h, roofTops[ci], roofShades[ci], ridgeH, yard));
                    }
                }
            }
        }

        // Houses lining the village square so the plaza is enclosed and view is blocked behind them
        float[][] squareHouses = {
            {1560f, 880f, 84f, 56f}, {2040f, 880f, 84f, 56f},
            {1560f, 1264f, 84f, 56f}, {2040f, 1264f, 84f, 56f}
        };
        for (int i = 0; i < squareHouses.length; i++) {
            float[] sh = squareHouses[i];
            RectF test = new RectF(sh[0] - 24f, sh[1] - 20f, sh[0] + sh[2] + 24f, sh[1] + sh[3] + 20f);
            boolean ok = true;
            for (House o : houses) {
                if (RectF.intersects(test, o.yardRect)) { ok = false; break; }
            }
            if (ok) {
                houses.add(new House(sh[0], sh[1], sh[2], sh[3], roofTops[i % 4], roofShades[i % 4], true, false));
            }
        }

        // ---- Haystacks in fields ----
        for (FieldPatch fp : fields) {
            if (!fp.plowed && frng.nextFloat() < 0.8f) {
                haystacks.add(new Haystack(fp.rect.centerX() + (frng.nextFloat() - 0.5f) * 80f,
                        fp.rect.centerY() + (frng.nextFloat() - 0.5f) * 30f, 16f + frng.nextFloat() * 4f));
            }
        }

        // ---- Trees: perimeter forest belts, orchards, tree lines along roads ----
        Random rng = new Random(202604L);
        int[] treeColors = {0xFF2B4A25, 0xFF30572A, 0xFF23401E, 0xFF38602F};
        for (int i = 0; i < 70; i++) {
            float tx = 60f + i * 50f + (rng.nextFloat() - 0.5f) * 20f;
            trees.add(new Tree(tx, 26f + rng.nextFloat() * 28f, 18f + rng.nextFloat() * 8f,
                    treeColors[i % treeColors.length]));
            trees.add(new Tree(tx, HEIGHT - 26f - rng.nextFloat() * 28f, 18f + rng.nextFloat() * 8f,
                    treeColors[(i + 1) % treeColors.length]));
        }
        // Orchards: scattered clusters between houses (skip anything on roads / inside houses)
        for (int i = 0; i < 260; i++) {
            float tx = 640f + rng.nextFloat() * (WIDTH - 1280f);
            float ty = 330f + rng.nextFloat() * (HEIGHT - 660f);
            float tr = 15f + rng.nextFloat() * 6f;
            if (isOnRoad(tx, ty)) continue;
            if (pondRect.contains(tx, ty)) continue;
            boolean blocked = false;
            for (House h : houses) {
                if (RectF.intersects(new RectF(tx - tr, ty - tr, tx + tr, ty + tr), h.yardRect)) { blocked = true; break; }
            }
            if (blocked) continue;
            trees.add(new Tree(tx, ty, tr, treeColors[i % treeColors.length]));
        }
    }

    public RectF getDeploymentZone(Faction faction) {
        return faction == Faction.UKRAINE ? UKRAINE_ZONE : RUSSIA_ZONE;
    }

    public boolean isInDeploymentZone(Faction faction, float x, float y) {
        return getDeploymentZone(faction).contains(x, y);
    }

    public boolean isSpawnClear(float x, float y, float radius) {
        float pad = radius + 6f;
        if (x < pad || x > WIDTH - pad || y < pad || y > HEIGHT - pad) return false;
        for (House h : houses) {
            if (circleIntersectsRect(x, y, pad, h.rect)) return false;
        }
        if (circleIntersectsRect(x, y, pad, pondRect)) return false;
        return true;
    }

    public boolean isOnRoad(float x, float y) {
        for (RoadRect r : roads) {
            if (r.rect.contains(x, y)) return true;
        }
        return villageSquare.contains(x, y);
    }

    public void resolveObstacles(Unit unit) {
        float r = unit.type.radius;
        if (unit.x < r + 14f) unit.x = r + 14f;
        if (unit.x > WIDTH - r - 14f) unit.x = WIDTH - r - 14f;
        if (unit.y < r + 34f) unit.y = r + 34f;
        if (unit.y > HEIGHT - r - 34f) unit.y = HEIGHT - r - 34f;

        for (House h : houses) {
            pushOutOfRect(unit, h.rect, r);
        }
        pushOutOfRect(unit, pondRect, r);
    }

    private void pushOutOfRect(Unit unit, RectF rect, float r) {
        float closestX = Math.max(rect.left, Math.min(unit.x, rect.right));
        float closestY = Math.max(rect.top, Math.min(unit.y, rect.bottom));
        float dx = unit.x - closestX;
        float dy = unit.y - closestY;
        float distSq = dx * dx + dy * dy;

        if (distSq < r * r) {
            if (distSq > 0.0001f) {
                float dist = (float) Math.sqrt(distSq);
                float overlap = r - dist;
                unit.x += (dx / dist) * overlap;
                unit.y += (dy / dist) * overlap;
            } else {
                // Center is inside rect; push toward nearest edge
                float leftPen = unit.x - rect.left;
                float rightPen = rect.right - unit.x;
                float topPen = unit.y - rect.top;
                float bottomPen = rect.bottom - unit.y;
                float minPen = Math.min(Math.min(leftPen, rightPen), Math.min(topPen, bottomPen));
                if (minPen == leftPen) unit.x = rect.left - r;
                else if (minPen == rightPen) unit.x = rect.right + r;
                else if (minPen == topPen) unit.y = rect.top - r;
                else unit.y = rect.bottom + r;
            }
        }
    }

    /**
     * Computes a gentle steering nudge so vehicles naturally route around houses and the pond.
     */
    public void computeObstacleAvoidance(float x, float y, float dirX, float dirY, float radius, float[] outSteer) {
        float steerX = 0f;
        float steerY = 0f;
        float lookAhead = radius + 48f;
        float probeX = x + dirX * lookAhead;
        float probeY = y + dirY * lookAhead;

        for (House h : houses) {
            float cx = h.rect.centerX();
            float cy = h.rect.centerY();
            float expand = radius + 24f;
            if (probeX >= h.rect.left - expand && probeX <= h.rect.right + expand &&
                probeY >= h.rect.top - expand && probeY <= h.rect.bottom + expand) {
                float dx = x - cx;
                float dy = y - cy;
                float len = (float) Math.sqrt(dx * dx + dy * dy);
                if (len > 0.01f) {
                    steerX += (dx / len) * 1.4f;
                    steerY += (dy / len) * 1.4f;
                }
            }
        }

        float pcx = pondRect.centerX();
        float pcy = pondRect.centerY();
        float expand = radius + 28f;
        if (probeX >= pondRect.left - expand && probeX <= pondRect.right + expand &&
            probeY >= pondRect.top - expand && probeY <= pondRect.bottom + expand) {
            float dx = x - pcx;
            float dy = y - pcy;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len > 0.01f) {
                steerX += (dx / len) * 1.6f;
                steerY += (dy / len) * 1.6f;
            }
        }

        outSteer[0] = steerX;
        outSteer[1] = steerY;
    }

    public boolean hasLineOfSight(float x1, float y1, float x2, float y2) {
        for (House h : houses) {
            if (segmentIntersectsRect(x1, y1, x2, y2, h.rect)) {
                return false;
            }
        }
        return true;
    }

    public boolean hitsBuilding(float x1, float y1, float x2, float y2) {
        for (House h : houses) {
            if (segmentIntersectsRect(x1, y1, x2, y2, h.rect)) {
                return true;
            }
        }
        return false;
    }

    private static boolean circleIntersectsRect(float cx, float cy, float r, RectF rect) {
        float closestX = Math.max(rect.left, Math.min(cx, rect.right));
        float closestY = Math.max(rect.top, Math.min(cy, rect.bottom));
        float dx = cx - closestX;
        float dy = cy - closestY;
        return dx * dx + dy * dy <= r * r;
    }

    // Liang-Barsky segment-AABB intersection (no allocations: called many times per frame)
    private static boolean segmentIntersectsRect(float x1, float y1, float x2, float y2, RectF r) {
        // Quick bounding-box reject
        if (Math.max(x1, x2) < r.left || Math.min(x1, x2) > r.right ||
            Math.max(y1, y2) < r.top || Math.min(y1, y2) > r.bottom) {
            return false;
        }
        float dx = x2 - x1;
        float dy = y2 - y1;
        float t0 = 0f;
        float t1 = 1f;

        // Left / right
        if (Math.abs(dx) < 1e-6f) {
            if (x1 < r.left || x1 > r.right) return false;
        } else {
            float ta = (r.left - x1) / dx;
            float tb = (r.right - x1) / dx;
            float tn = Math.min(ta, tb);
            float tf = Math.max(ta, tb);
            if (tn > t0) t0 = tn;
            if (tf < t1) t1 = tf;
            if (t0 > t1) return false;
        }
        // Top / bottom
        if (Math.abs(dy) < 1e-6f) {
            if (y1 < r.top || y1 > r.bottom) return false;
        } else {
            float ta = (r.top - y1) / dy;
            float tb = (r.bottom - y1) / dy;
            float tn = Math.min(ta, tb);
            float tf = Math.max(ta, tb);
            if (tn > t0) t0 = tn;
            if (tf < t1) t1 = tf;
            if (t0 > t1) return false;
        }
        return t0 <= t1;
    }

    /** Index of the house hit by the last castRay() call, or -1 if the ray was not blocked. */
    public int lastRayHitHouse = -1;

    /**
     * Casts a ray from (ox, oy) in the (unit-length) direction (dx, dy) and returns the distance
     * to the first building it enters, or maxDist if nothing blocks it.
     */
    public float castRay(float ox, float oy, float dx, float dy, float maxDist) {
        float best = maxDist;
        lastRayHitHouse = -1;
        for (int i = 0; i < houses.size(); i++) {
            RectF r = houses.get(i).rect;
            float tMin = 0f;
            float tMax = best;

            if (Math.abs(dx) < 1e-6f) {
                if (ox < r.left || ox > r.right) continue;
            } else {
                float ta = (r.left - ox) / dx;
                float tb = (r.right - ox) / dx;
                float tn = Math.min(ta, tb);
                float tf = Math.max(ta, tb);
                if (tn > tMin) tMin = tn;
                if (tf < tMax) tMax = tf;
                if (tMin > tMax) continue;
            }
            if (Math.abs(dy) < 1e-6f) {
                if (oy < r.top || oy > r.bottom) continue;
            } else {
                float ta = (r.top - oy) / dy;
                float tb = (r.bottom - oy) / dy;
                float tn = Math.min(ta, tb);
                float tf = Math.max(ta, tb);
                if (tn > tMin) tMin = tn;
                if (tf < tMax) tMax = tf;
                if (tMin > tMax) continue;
            }
            if (tMin < best) {
                best = tMin;
                lastRayHitHouse = i;
            }
        }
        return best;
    }
}


