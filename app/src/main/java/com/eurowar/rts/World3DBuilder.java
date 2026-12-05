package com.eurowar.rts;

import android.graphics.RectF;

/**
 * Builds static 3D OpenGL meshes for the Eastern European village battlefield ("Село Степовое"):
 * terrain, plowed fields, asphalt & dirt roads, village square, pond, whitewashed houses with
 * pitched gable roofs and fences, trees, haystacks, and ground shadows.
 */
public class World3DBuilder {
    public final GlMesh terrainMesh;
    public final GlMesh buildingsMesh;
    public final GlMesh foliageMesh;
    public final GlMesh shadowMesh;

    public World3DBuilder(VillageMap map) {
        terrainMesh = buildTerrain(map);
        buildingsMesh = buildBuildings(map);
        foliageMesh = buildFoliage(map);
        shadowMesh = buildStaticShadows(map);
    }

    public void uploadAll() {
        terrainMesh.uploadToGpu();
        buildingsMesh.uploadToGpu();
        foliageMesh.uploadToGpu();
        shadowMesh.uploadToGpu();
    }

    private GlMesh buildTerrain(VillageMap map) {
        GlMesh m = new GlMesh(6000);

        // 1. Outer countryside hills beyond playable bounds (no void edges)
        int outerGrass = 0xFF4C6835;
        int hillGrass = 0xFF425C2E;
        float pad = 950f;
        float W = VillageMap.WIDTH;
        float H = VillageMap.HEIGHT;

        // Outer flat skirt
        m.addQuad(-pad, -0.35f, -pad, W + pad, -0.35f, -pad, W + pad, -0.35f, 0f, -pad, -0.35f, 0f, outerGrass);
        m.addQuad(-pad, -0.35f, H, W + pad, -0.35f, H, W + pad, -0.35f, H + pad, -pad, -0.35f, H + pad, outerGrass);
        m.addQuad(-pad, -0.35f, 0f, 0f, -0.35f, 0f, 0f, -0.35f, H, -pad, -0.35f, H, outerGrass);
        m.addQuad(W, -0.35f, 0f, W + pad, -0.35f, 0f, W + pad, -0.35f, H, W, -0.35f, H, outerGrass);

        // Distant perimeter hills for scenic 3D skyline
        int hillsX = (int) ((W + 600f) / 280f) + 1;
        int hillsZ = (int) ((H + 400f) / 280f) + 1;
        for (int i = 0; i < hillsX; i++) {
            float hx = -200f + i * 280f;
            m.addCylinderY(hx, -0.4f, -340f - (i % 3) * 85f, 220f, 70f, 38f + (i % 2) * 18f, 8, hillGrass);
            m.addCylinderY(hx + 80f, -0.4f, H + 340f + (i % 3) * 85f, 220f, 70f, 36f + (i % 2) * 16f, 8, hillGrass);
        }
        for (int i = 0; i < hillsZ; i++) {
            float hz = -100f + i * 280f;
            m.addCylinderY(-360f - (i % 2) * 90f, -0.4f, hz, 220f, 70f, 40f, 8, hillGrass);
            m.addCylinderY(W + 360f + (i % 2) * 90f, -0.4f, hz, 220f, 70f, 40f, 8, hillGrass);
        }

        // 2. Playable grass grid with subtle natural variation
        int cols = (int) (W / 200f);
        int rows = (int) (H / 200f);
        float cellW = W / cols;
        float cellH = H / rows;
        int[] grassShades = {0xFF566F3D, 0xFF5B7641, 0xFF526B39, 0xFF5E7A44, 0xFF4F6838};
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                float x0 = c * cellW, x1 = (c + 1) * cellW;
                float z0 = r * cellH, z1 = (r + 1) * cellH;
                int col = grassShades[(r * 3 + c * 7 + (r * c) % 3) % grassShades.length];
                m.addQuad(x0, 0f, z1, x1, 0f, z1, x1, 0f, z0, x0, 0f, z0, col);
            }
        }

        // 3. Agricultural fields (plowed dark soil with 3D furrow strips or golden wheat)
        for (VillageMap.FieldPatch fp : map.fields) {
            RectF r = fp.rect;
            int baseCol = fp.plowed ? 0xFF54402C : 0xFF978545;
            addGroundRect(m, r.left, r.top, r.right, r.bottom, 0.06f, baseCol);

            if (fp.plowed) {
                int ridgeCol = 0xFF4A3523;
                for (float z = r.top + 10f; z < r.bottom - 6f; z += 14f) {
                    m.addBox((r.left + r.right) * 0.5f, 0.25f, z,
                            r.width() - 12f, 0.35f, 4.5f, ridgeCol);
                }
            } else {
                int cropCol = 0xFFA89550;
                for (float x = r.left + 14f; x < r.right - 10f; x += 24f) {
                    m.addBox(x, 0.25f, (r.top + r.bottom) * 0.5f,
                            8f, 0.4f, r.height() - 14f, cropCol);
                }
            }
        }

        // 4. Roads (dirt first, then main asphalt road slightly higher)
        for (VillageMap.RoadRect road : map.roads) {
            RectF r = road.rect;
            if (!road.mainAsphalt) {
                addGroundRect(m, r.left, r.top, r.right, r.bottom, 0.12f, 0xFF8D7452);
                // Wheel ruts
                if (r.width() > r.height()) {
                    float cy = r.centerY();
                    addGroundRect(m, r.left, cy - 16f, r.right, cy - 8f, 0.14f, 0xFF755F42);
                    addGroundRect(m, r.left, cy + 8f, r.right, cy + 16f, 0.14f, 0xFF755F42);
                } else {
                    float cx = r.centerX();
                    addGroundRect(m, cx - 16f, r.top, cx - 8f, r.bottom, 0.14f, 0xFF755F42);
                    addGroundRect(m, cx + 8f, r.top, cx + 16f, r.bottom, 0.14f, 0xFF755F42);
                }
            }
        }
        for (VillageMap.RoadRect road : map.roads) {
            if (road.mainAsphalt) {
                RectF r = road.rect;
                // Gravel shoulders
                addGroundRect(m, r.left, r.top - 7f, r.right, r.bottom + 7f, 0.15f, 0xFF6B6353);
                // Asphalt surface
                addGroundRect(m, r.left, r.top, r.right, r.bottom, 0.20f, 0xFF3E4348);
                // Dashed center lane line
                float cy = r.centerY();
                for (float x = 25f; x < W - 25f; x += 54f) {
                    addGroundRect(m, x, cy - 1.8f, x + 28f, cy + 1.8f, 0.24f, 0xFFE6E9EC);
                }
            }
        }

        // 5. Village Square (cobblestone plaza)
        RectF sq = map.villageSquare;
        addGroundRect(m, sq.left - 5f, sq.top - 5f, sq.right + 5f, sq.bottom + 5f, 0.22f, 0xFF5D5B55);
        addGroundRect(m, sq.left, sq.top, sq.right, sq.bottom, 0.28f, 0xFF838077);
        // Decorative stone cross-walk pattern on square
        addGroundRect(m, sq.centerX() - 18f, sq.top + 8f, sq.centerX() + 18f, sq.bottom - 8f, 0.31f, 0xFF918E84);
        addGroundRect(m, sq.left + 8f, sq.centerY() - 18f, sq.right - 8f, sq.centerY() + 18f, 0.31f, 0xFF918E84);

        // 6. Village Pond (muddy bank + shimmering blue water + reeds)
        RectF p = map.pondRect;
        addGroundRect(m, p.left - 10f, p.top - 10f, p.right + 10f, p.bottom + 10f, 0.10f, 0xFF7A6A4E);
        addGroundRect(m, p.left, p.top, p.right, p.bottom, 0.18f, 0xFF2F5A6C);
        addGroundRect(m, p.left + 16f, p.top + 14f, p.right - 16f, p.bottom - 14f, 0.21f, 0xFF3A6A7C);
        // Pond bank reeds
        int reedCount = Math.max(6, (int) ((p.width() - 24f) / 16f));
        for (int i = 0; i < reedCount; i++) {
            float rx = p.left + 12f + i * 16f;
            m.addBox(rx, 2.2f, p.top - 4f, 2.2f, 4.4f, 2.2f, 0xFF45662B);
            m.addBox(rx + 4f, 2.0f, p.bottom + 4f, 2.2f, 4.0f, 2.2f, 0xFF45662B);
        }

        // 7. Deployment Zone borders on the ground (Ukraine West, Russia East)
        addZoneBorder(m, VillageMap.UKRAINE_ZONE, 0xFF2B88E5, 0xFFF4C41A);
        addZoneBorder(m, VillageMap.RUSSIA_ZONE, 0xFFD93C32, 0xFFEAECEF);

        return m;
    }

    private void addZoneBorder(GlMesh m, RectF z, int primaryCol, int accentCol) {
        float y = 0.35f;
        float t = 5.0f;
        // Solid corner pillars + dashed side lines
        for (float x = z.left; x < z.right - 20f; x += 48f) {
            addGroundRect(m, x, z.top - t * 0.5f, Math.min(z.right, x + 26f), z.top + t * 0.5f, y, primaryCol);
            addGroundRect(m, x, z.bottom - t * 0.5f, Math.min(z.right, x + 26f), z.bottom + t * 0.5f, y, primaryCol);
        }
        for (float pz = z.top; pz < z.bottom - 20f; pz += 48f) {
            addGroundRect(m, z.left - t * 0.5f, pz, z.left + t * 0.5f, Math.min(z.bottom, pz + 26f), y, primaryCol);
            addGroundRect(m, z.right - t * 0.5f, pz, z.right + t * 0.5f, Math.min(z.bottom, pz + 26f), y, primaryCol);
        }
        // Subtle 3D corner marker stakes
        float[][] corners = {{z.left, z.top}, {z.right, z.top}, {z.left, z.bottom}, {z.right, z.bottom}};
        for (float[] c : corners) {
            m.addCylinderY(c[0], 0f, c[1], 3.2f, 2.2f, 16f, 6, primaryCol);
            m.addBox(c[0], 17.5f, c[1], 5.5f, 3.2f, 5.5f, accentCol);
        }
    }

    private GlMesh buildBuildings(VillageMap map) {
        GlMesh m = new GlMesh(6000);
        int stoneBase = 0xFF6B6862;
        int wallCream = 0xFFD6CFBE;
        int wallWarm = 0xFFCFC5B0;
        int windowFrame = 0xFF4A392B;
        int windowGlass = 0xFF26323C;
        int doorWood = 0xFF63422B;
        int chimneyBrick = 0xFF8C4233;
        int fenceWood = 0xFF8A6842;

        for (int idx = 0; idx < map.houses.size(); idx++) {
            VillageMap.House h = map.houses.get(idx);
            RectF r = h.rect;
            float cx = r.centerX();
            float cz = r.centerY();
            float w = r.width();
            float d = r.height();

            // Stone foundation
            m.addBox(cx, 1.8f, cz, w + 1.5f, 3.6f, d + 1.5f, stoneBase);
            // Main plastered cottage walls
            int wallCol = (idx % 2 == 0) ? wallCream : wallWarm;
            m.addBox(cx, 13.0f, cz, w, 19.0f, d, wallCol);

            // Windows & door along +Z and -Z walls
            for (int side = -1; side <= 1; side += 2) {
                float wz = cz + side * (d * 0.5f + 0.35f);
                for (int wi = -1; wi <= 1; wi += 2) {
                    float wx = cx + wi * (w * 0.27f);
                    m.addBox(wx, 14.0f, wz, 10.5f, 8.2f, 0.7f, windowFrame);
                    m.addBox(wx, 14.0f, wz + side * 0.15f, 8.2f, 6.2f, 0.6f, windowGlass);
                }
            }
            // Front door on +Z wall
            m.addBox(cx, 10.0f, cz + d * 0.5f + 0.35f, 9.5f, 13.5f, 0.8f, doorWood);

            // Windows along +X and -X walls
            for (int side = -1; side <= 1; side += 2) {
                float wx = cx + side * (w * 0.5f + 0.35f);
                m.addBox(wx, 14.0f, cz, 0.7f, 8.2f, 10.5f, windowFrame);
                m.addBox(wx + side * 0.15f, 14.0f, cz, 0.6f, 6.2f, 8.2f, windowGlass);
            }

            // Overhanging pitched gable roof
            m.addGableRoof(cx, 22.4f, cz, w + 7.5f, d + 7.5f, 13.5f,
                    h.ridgeHorizontal, h.roofColor, wallCol);

            // Brick chimney
            m.addBox(cx + w * 0.22f, 32.0f, cz - d * 0.15f, 5.2f, 12.0f, 5.2f, chimneyBrick);
            m.addBox(cx + w * 0.22f, 38.4f, cz - d * 0.15f, 6.2f, 1.4f, 6.2f, stoneBase);

            // Yard wooden picket fence
            if (h.hasYard) {
                RectF yr = h.yardRect;
                // Posts & rails with gate opening in front (+Z)
                addFenceSegment(m, yr.left, yr.top, yr.right, yr.top, fenceWood);
                addFenceSegment(m, yr.left, yr.top, yr.left, yr.bottom, fenceWood);
                addFenceSegment(m, yr.right, yr.top, yr.right, yr.bottom, fenceWood);
                addFenceSegment(m, yr.left, yr.bottom, cx - 16f, yr.bottom, fenceWood);
                addFenceSegment(m, cx + 16f, yr.bottom, yr.right, yr.bottom, fenceWood);
            }
        }
        return m;
    }

    private void addFenceSegment(GlMesh m, float x1, float z1, float x2, float z2, int col) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len < 4f) return;
        float yaw = (float) Math.atan2(-dz, dx);
        // Horizontal rails
        m.addBoxRotY((x1 + x2) * 0.5f, 2.2f, (z1 + z2) * 0.5f, len, 0.9f, 0.8f, yaw, col);
        m.addBoxRotY((x1 + x2) * 0.5f, 4.6f, (z1 + z2) * 0.5f, len, 0.9f, 0.8f, yaw, col);
        // Posts
        int steps = Math.max(2, (int) (len / 18f) + 1);
        for (int i = 0; i < steps; i++) {
            float t = (float) i / (steps - 1);
            float px = x1 + dx * t;
            float pz = z1 + dz * t;
            m.addBox(px, 3.0f, pz, 1.8f, 6.0f, 1.8f, col);
        }
    }

    private GlMesh buildFoliage(VillageMap map) {
        GlMesh m = new GlMesh(6000);
        int trunkCol = 0xFF5A402A;

        // 3D Village & Forest Trees
        for (VillageMap.Tree t : map.trees) {
            float r = t.radius;
            m.addCylinderY(t.x, 0f, t.y, r * 0.16f, r * 0.11f, r * 0.95f, 7, trunkCol);
            // 3 stacked foliage tiers
            m.addCylinderY(t.x, r * 0.72f, t.y, r * 0.95f, r * 0.45f, r * 0.85f, 8, t.color);
            m.addCylinderY(t.x, r * 1.28f, t.y, r * 0.72f, r * 0.25f, r * 0.80f, 8, lightenColor(t.color, 12));
            m.addCylinderY(t.x, r * 1.82f, t.y, r * 0.42f, 0.2f, r * 0.65f, 8, lightenColor(t.color, 22));
        }

        // 3D Golden Haystacks in fields
        for (VillageMap.Haystack hs : map.haystacks) {
            float r = hs.radius;
            m.addCylinderY(hs.x, 0f, hs.y, r * 0.92f, r * 0.82f, r * 0.62f, 10, 0xFFA68A42);
            m.addCylinderY(hs.x, r * 0.62f, hs.y, r * 0.82f, 0.8f, r * 0.62f, 10, 0xFFB89C4B);
        }
        return m;
    }

    private GlMesh buildStaticShadows(VillageMap map) {
        GlMesh m = new GlMesh(1200);
        int shadowCol = 0xFF1A2215;

        for (VillageMap.House h : map.houses) {
            RectF r = h.rect;
            // Sun is toward +X, +Z, so shadows fall toward -X, -Z
            addGroundRect(m, r.left - 28f, r.top - 22f, r.right - 6f, r.bottom - 4f, 0.26f, shadowCol);
        }
        for (VillageMap.Tree t : map.trees) {
            m.addCylinderY(t.x - 14f, 0.24f, t.y - 11f, t.radius * 0.9f, t.radius * 0.9f, 0.05f, 8, shadowCol);
        }
        for (VillageMap.Haystack hs : map.haystacks) {
            m.addCylinderY(hs.x - 7f, 0.24f, hs.y - 6f, hs.radius * 0.95f, hs.radius * 0.95f, 0.05f, 8, shadowCol);
        }
        return m;
    }

    private static void addGroundRect(GlMesh m, float left, float top, float right, float bottom,
                                      float y, int col) {
        m.addQuad(left, y, bottom, right, y, bottom, right, y, top, left, y, top, col);
    }

    private static int lightenColor(int argb, int delta) {
        int r = Math.min(255, ((argb >> 16) & 0xFF) + delta);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + delta);
        int b = Math.min(255, (argb & 0xFF) + delta);
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }
}

