package com.eurowar.rts;

/**
 * Builds detailed 3D procedural meshes for the 4 real-life armored vehicles:
 *  - Ukraine: T-64BM "Bulat" (Tank) & BMP-2 (IFV)
 *  - Russia:  T-72B3M (Tank) & BMP-3 (IFV)
 *
 * Local coordinate convention:
 *   +X = Forward, +Y = Up (0 = ground contact), +Z = Right, -Z = Left.
 */
public class TankModelBuilder {

    public static class VehicleRig {
        public GlMesh hull;
        public GlMesh turret;
        public GlMesh barrel;
        public float turretPivotX;
        public float turretPivotY;
        public float barrelOffsetX;
        public float barrelOffsetY;
        public float muzzleDistFromTurret;
    }

    public final VehicleRig uaTank;
    public final VehicleRig uaBmp;
    public final VehicleRig ruTank;
    public final VehicleRig ruBmp;

    public TankModelBuilder() {
        uaTank = buildT64BM();
        uaBmp = buildBmp2Ua();
        ruTank = buildT72B3M();
        ruBmp = buildBmp3Ru();
    }

    public VehicleRig getRig(Faction faction, UnitType type) {
        if (faction == Faction.UKRAINE) {
            return type == UnitType.TANK ? uaTank : uaBmp;
        } else {
            return type == UnitType.TANK ? ruTank : ruBmp;
        }
    }

    public void uploadAll() {
        uploadRig(uaTank);
        uploadRig(uaBmp);
        uploadRig(ruTank);
        uploadRig(ruBmp);
    }

    private void uploadRig(VehicleRig rig) {
        rig.hull.uploadToGpu();
        rig.turret.uploadToGpu();
        rig.barrel.uploadToGpu();
    }

    // -------------------------------------------------------------------------
    // 1. UKRAINE TANK: T-64BM "Bulat"
    // -------------------------------------------------------------------------
    private VehicleRig buildT64BM() {
        VehicleRig rig = new VehicleRig();
        int base = 0xFF4F6337;
        int dark = 0xFF394A26;
        int light = 0xFF6B7E4A;
        int eraCol = 0xFF5A6F40;
        int trackCol = 0xFF232620;
        int wheelCol = 0xFF3E4B2E;
        int gunMetal = 0xFF2C312C;
        int whiteId = 0xFFEDEFE8;

        // HULL
        GlMesh h = new GlMesh(2400);
        // Tracks & 6 small T-64 road wheels per side
        addTankRunningGear(h, 40f, 9.6f, 6, 2.1f, 3.0f, trackCol, wheelCol, dark);

        // Main lower/mid hull tub
        h.addBox(-1.5f, 5.4f, 0f, 37.5f, 5.2f, 16.4f, dark);
        // Upper hull deck
        h.addBox(-2.0f, 8.9f, 0f, 34.5f, 2.6f, 17.6f, base);
        // Sloped front glacis
        h.addTaperedBoxOffset(16.5f, 3.5f, 0f, 11.5f, 16.8f, 6.2f, 16.8f, -2.6f, 6.7f, base);
        // Splash guard V-strip on glacis
        h.addBoxRotY(16.5f, 9.2f, -2.5f, 0.9f, 1.0f, 5.8f, 0.36f, dark);
        h.addBoxRotY(16.5f, 9.2f, 2.5f, 0.9f, 1.0f, 5.8f, -0.36f, dark);

        // Nozh / Kontakt-5 ERA bricks on upper front glacis
        for (int row = 0; row < 2; row++) {
            float rx = 18.2f - row * 3.0f;
            float ry = 7.4f + row * 1.8f;
            for (int col = -2; col <= 2; col++) {
                h.addBoxRotZ(rx, ry, col * 3.1f, 2.3f, 1.25f, 2.8f, -0.42f, (col + row) % 2 == 0 ? eraCol : light);
            }
        }

        // Armored side skirts with Nozh ERA side modules
        for (int s = -1; s <= 1; s += 2) {
            float sz = s * 10.9f;
            h.addBox(-1.5f, 6.3f, sz, 36.0f, 4.4f, 1.0f, dark);
            for (int p = 0; p < 6; p++) {
                float px = 12.5f - p * 4.8f;
                h.addBox(px, 7.2f, sz + s * 0.45f, 4.1f, 2.8f, 0.65f, (p % 2 == 0) ? eraCol : light);
            }
            // Front mudguards & twin headlights
            h.addBox(18.0f, 7.2f, s * 9.5f, 4.8f, 1.0f, 3.4f, dark);
            h.addCylinderX(19.6f, 8.6f, s * 6.8f, 0.65f, 0.65f, 1.2f, 8, 0xFFEEE8C0);
        }

        // Driver periscope & hatch
        h.addBox(12.2f, 10.4f, 0f, 3.4f, 0.8f, 4.4f, dark);
        // Rear engine deck cooling grilles
        h.addBox(-13.5f, 10.35f, 0f, 9.5f, 0.5f, 12.5f, 0xFF22291E);
        // Two rear external fuel drums
        h.addCylinderZ(-20.8f, 8.8f, -5.0f, 2.1f, 6.2f, 10, dark);
        h.addCylinderZ(-20.8f, 8.8f, 5.0f, 2.1f, 6.2f, 10, dark);

        // Ukrainian tactical pixel patches + White ID cross on engine deck
        h.addBox(-6.5f, 10.3f, -5.5f, 5.0f, 0.3f, 4.2f, light);
        h.addBox(4.0f, 10.3f, 5.2f, 4.5f, 0.3f, 4.0f, light);
        addWhiteCrossY(h, -13.5f, 10.68f, 0f, 4.2f, 1.1f, whiteId);

        rig.hull = h;

        // TURRET (local origin = pivot)
        GlMesh t = new GlMesh(1600);
        rig.turretPivotX = 1.5f;
        rig.turretPivotY = 10.3f;

        // Main low-profile cast/welded turret body
        t.addTaperedBox(-0.8f, 0.0f, 0f, 18.2f, 17.4f, 14.2f, 13.8f, 5.4f, base);
        t.addSphere(-1.0f, 2.7f, 0f, 9.2f, 3.1f, 8.8f, 6, 12, base);
        // Cheek Nozh ERA wedge armor blocks
        for (int s = -1; s <= 1; s += 2) {
            t.addBoxRotY(7.4f, 2.4f, s * 4.9f, 5.2f, 3.9f, 3.1f, s * 0.44f, eraCol);
            t.addBoxRotY(4.2f, 2.5f, s * 7.7f, 5.0f, 3.6f, 2.2f, s * 0.18f, light);
            // Tucha 81mm smoke launchers (4 tubes per side)
            for (int k = 0; k < 3; k++) {
                t.addBoxRotY(3.0f - k * 1.1f, 3.1f, s * 9.0f, 1.8f, 0.65f, 0.65f, s * 0.25f, gunMetal);
            }
        }
        // Luna IR searchlight right of gun + Gunner sight left
        t.addCylinderX(8.4f, 3.0f, 3.3f, 1.15f, 1.15f, 1.8f, 10, 0xFF202520);
        t.addCylinderX(9.35f, 3.0f, 3.3f, 0.9f, 0.9f, 0.25f, 10, 0xFF552222);
        t.addBox(4.8f, 5.5f, -3.6f, 2.8f, 1.6f, 2.4f, dark); // gunner sight

        // Commander cupola + NSVT 12.7mm AA machine gun
        t.addCylinderY(-1.8f, 5.0f, 4.1f, 2.6f, 2.4f, 1.4f, 10, dark);
        t.addBox(-1.4f, 7.2f, 4.3f, 1.4f, 1.1f, 0.9f, gunMetal);
        t.addCylinderX(1.6f, 7.3f, 4.3f, 0.24f, 0.20f, 5.8f, 6, gunMetal);
        // Loader hatch & rear stowage rack
        t.addCylinderY(-1.8f, 5.0f, -4.0f, 2.2f, 2.2f, 0.8f, 10, light);
        t.addBox(-10.4f, 2.6f, 0f, 3.8f, 2.9f, 11.2f, dark);
        // White Ukrainian cross on turret roof
        addWhiteCrossY(t, -4.5f, 5.95f, 0f, 3.8f, 1.0f, whiteId);

        rig.turret = t;

        // BARREL (local origin = breech pivot at turret front)
        GlMesh b = new GlMesh(400);
        rig.barrelOffsetX = 8.6f;
        rig.barrelOffsetY = 3.1f;
        rig.muzzleDistFromTurret = 36.0f;

        // Mantlet collar
        b.addBox(0.8f, 0f, 0f, 2.8f, 2.2f, 3.0f, dark);
        // 125mm KBA-3 barrel + thermal shroud + central bore evacuator
        b.addCylinderX(13.5f, 0f, 0f, 0.72f, 0.56f, 26.5f, 10, base);
        b.addCylinderX(12.0f, 0f, 0f, 1.12f, 1.12f, 4.6f, 10, light); // bore evacuator
        b.addCylinderX(26.8f, 0f, 0f, 0.64f, 0.64f, 1.2f, 10, gunMetal); // muzzle collar
        b.addBox(26.2f, 0.85f, 0f, 0.4f, 0.6f, 0.25f, gunMetal); // MRS sensor
        rig.barrel = b;

        return rig;
    }

    // -------------------------------------------------------------------------
    // 2. UKRAINE BMP: BMP-2
    // -------------------------------------------------------------------------
    private VehicleRig buildBmp2Ua() {
        VehicleRig rig = new VehicleRig();
        int base = 0xFF53683B;
        int dark = 0xFF394A26;
        int light = 0xFF6E824D;
        int trackCol = 0xFF232620;
        int wheelCol = 0xFF404E30;
        int gunMetal = 0xFF2A2F2A;
        int whiteId = 0xFFEDEFE8;

        GlMesh h = new GlMesh(1800);
        addTankRunningGear(h, 34f, 8.2f, 6, 1.85f, 2.4f, trackCol, wheelCol, dark);

        // Main hull lower/mid
        h.addBox(-2.0f, 4.5f, 0f, 30.0f, 4.0f, 14.4f, dark);
        // Sharp boat-like amphibious nose
        h.addTaperedBoxOffset(15.2f, 3.0f, 0f, 9.5f, 14.2f, 4.5f, 13.8f, -2.5f, 5.0f, base);
        // Front ribbed trim vane
        h.addBoxRotZ(17.8f, 7.6f, 0f, 2.8f, 0.5f, 12.6f, -0.35f, light);
        // Sloped upper troop hull
        h.addTaperedBox(-2.5f, 6.2f, 0f, 28.0f, 16.0f, 25.0f, 13.4f, 2.4f, base);
        // Engine louvres on front right + driver hatches left
        h.addBox(8.5f, 8.55f, 3.0f, 6.0f, 0.45f, 4.8f, 0xFF22291E);
        h.addBox(7.2f, 8.7f, -3.5f, 3.2f, 0.5f, 3.2f, dark);
        // Mudguards & rear troop doors
        for (int s = -1; s <= 1; s += 2) {
            h.addBox(-1.5f, 5.8f, s * 9.0f, 32.0f, 0.9f, 2.2f, dark);
            // Firing port bulges
            for (int p = 0; p < 3; p++) {
                h.addBox(-4.0f - p * 4.2f, 7.3f, s * 7.4f, 1.4f, 0.9f, 0.7f, light);
            }
            // Rear troop doors
            h.addBox(-16.2f, 6.2f, s * 3.1f, 1.0f, 3.8f, 5.4f, dark);
        }
        // White UA tactical cross on rear roof
        addWhiteCrossY(h, -11.5f, 8.75f, 0f, 3.5f, 0.9f, whiteId);
        rig.hull = h;

        // TURRET (flat hexagonal BMP-2 turret)
        GlMesh t = new GlMesh(900);
        rig.turretPivotX = -2.0f;
        rig.turretPivotY = 8.6f;

        t.addTaperedBox(0f, 0f, 0f, 11.5f, 11.8f, 8.8f, 9.2f, 3.6f, base);
        t.addCylinderY(0f, 0f, 0f, 6.2f, 4.9f, 3.5f, 6, light);
        // Cupolas & optics
        t.addCylinderY(-1.2f, 3.5f, 2.2f, 1.6f, 1.6f, 0.7f, 8, dark);
        t.addCylinderY(-1.2f, 3.5f, -2.2f, 1.5f, 1.5f, 0.7f, 8, dark);
        t.addBox(3.4f, 3.9f, -1.8f, 1.6f, 1.0f, 1.5f, gunMetal);
        // Smoke dischargers (3 per side)
        for (int s = -1; s <= 1; s += 2) {
            t.addBoxRotY(2.2f, 2.0f, s * 5.6f, 2.2f, 0.9f, 0.8f, s * 0.35f, gunMetal);
        }
        // Roof-mounted Konkurs ATGM launcher tube on pylon
        t.addBox(-0.6f, 4.3f, 2.2f, 0.7f, 1.6f, 0.7f, dark);
        t.addCylinderX(0.6f, 5.4f, 2.2f, 0.72f, 0.72f, 8.2f, 8, 0xFF3E4A2C);
        addWhiteCrossY(t, -1.5f, 3.75f, 0f, 2.6f, 0.7f, whiteId);
        rig.turret = t;

        // BARREL: 30mm 2A42 autocannon
        GlMesh b = new GlMesh(250);
        rig.barrelOffsetX = 4.6f;
        rig.barrelOffsetY = 2.1f;
        rig.muzzleDistFromTurret = 25.5f;

        b.addBox(0.6f, 0f, 0f, 2.0f, 1.4f, 1.8f, dark);
        b.addCylinderX(10.5f, 0f, 0f, 0.42f, 0.28f, 20.5f, 8, gunMetal);
        b.addCylinderX(20.6f, 0f, 0f, 0.50f, 0.42f, 1.4f, 8, gunMetal); // muzzle brake
        rig.barrel = b;

        return rig;
    }

    // -------------------------------------------------------------------------
    // 3. RUSSIA TANK: T-72B3M
    // -------------------------------------------------------------------------
    private VehicleRig buildT72B3M() {
        VehicleRig rig = new VehicleRig();
        int base = 0xFF3A492E;
        int dark = 0xFF27321E;
        int mid = 0xFF495A3A;
        int eraCol = 0xFF324127;
        int trackCol = 0xFF20221E;
        int wheelCol = 0xFF344229;
        int gunMetal = 0xFF262A26;
        int logWood = 0xFF7D5935;
        int whiteId = 0xFFE6E9E4;

        GlMesh h = new GlMesh(2400);
        // 6 LARGE T-72 road wheels per side
        addTankRunningGear(h, 40.5f, 9.8f, 6, 2.75f, 3.1f, trackCol, wheelCol, dark);

        // Hull tub & upper deck
        h.addBox(-1.5f, 5.5f, 0f, 38.0f, 5.2f, 16.6f, dark);
        h.addBox(-2.0f, 9.0f, 0f, 35.0f, 2.6f, 17.8f, base);
        // Sloped front glacis
        h.addTaperedBoxOffset(16.8f, 3.5f, 0f, 11.8f, 17.0f, 6.4f, 17.0f, -2.6f, 6.8f, base);
        // Kontakt-5 ERA tiles on glacis
        for (int row = 0; row < 2; row++) {
            float rx = 18.4f - row * 3.1f;
            float ry = 7.4f + row * 1.85f;
            for (int col = -2; col <= 2; col++) {
                h.addBoxRotZ(rx, ry, col * 3.15f, 2.4f, 1.3f, 2.85f, -0.42f, eraCol);
            }
        }

        // Side skirts + Relikt ERA side modules + rear slat armor
        for (int s = -1; s <= 1; s += 2) {
            float sz = s * 11.1f;
            h.addBox(-1.5f, 6.3f, sz, 36.5f, 4.5f, 1.0f, dark);
            for (int p = 0; p < 4; p++) {
                float px = 11.5f - p * 4.8f;
                h.addBox(px, 7.2f, sz + s * 0.5f, 4.2f, 3.0f, 0.7f, mid);
            }
            // Rear slat cage strips
            for (int bar = 0; bar < 3; bar++) {
                h.addBox(-13.0f, 5.7f + bar * 1.3f, sz + s * 0.55f, 9.5f, 0.35f, 0.35f, dark);
            }
            // Front mudguards & armored headlights
            h.addBox(18.2f, 7.2f, s * 9.6f, 4.8f, 1.0f, 3.4f, dark);
            h.addCylinderX(19.8f, 8.7f, s * 6.9f, 0.65f, 0.65f, 1.2f, 8, 0xFFEAE3B5);
        }

        // Rear engine grille + two fuel drums + SIGNATURE WOODEN UNDITCHING LOG
        h.addBox(-13.5f, 10.45f, 0f, 9.5f, 0.5f, 12.6f, 0xFF1D2419);
        h.addCylinderZ(-20.9f, 8.9f, -5.0f, 2.1f, 6.2f, 10, dark);
        h.addCylinderZ(-20.9f, 8.9f, 5.0f, 2.1f, 6.2f, 10, dark);
        h.addCylinderZ(-19.0f, 11.4f, 0f, 1.15f, 17.0f, 10, logWood); // unditching log!
        // Tactical white ID band on rear deck & side skirts
        h.addBox(-10.5f, 10.65f, 0f, 1.6f, 0.25f, 12.0f, whiteId);

        rig.hull = h;

        // TURRET
        GlMesh t = new GlMesh(1600);
        rig.turretPivotX = 1.5f;
        rig.turretPivotY = 10.4f;

        // Cast rounded turret core
        t.addSphere(-1.2f, 2.6f, 0f, 9.4f, 3.4f, 9.0f, 7, 14, base);
        t.addTaperedBox(-1.0f, 0.0f, 0f, 17.0f, 16.5f, 13.0f, 13.0f, 4.8f, base);

        // Kontakt-5 clamshell ERA wedges jutting forward on turret cheeks
        for (int s = -1; s <= 1; s += 2) {
            t.addBoxRotY(7.8f, 2.3f, s * 4.5f, 5.4f, 4.1f, 3.2f, s * 0.48f, eraCol);
            t.addBoxRotY(4.4f, 2.5f, s * 7.8f, 5.2f, 3.6f, 2.1f, s * 0.16f, mid);
            // 81mm Tucha smoke launchers
            for (int k = 0; k < 4; k++) {
                t.addBoxRotY(2.6f - k * 0.9f, 3.2f, s * 9.2f, 1.8f, 0.6f, 0.6f, s * 0.28f, gunMetal);
            }
        }
        // Sosna-U thermal sight armored housing (left roof)
        t.addBox(4.8f, 5.7f, -3.7f, 3.2f, 1.9f, 2.6f, mid);
        t.addBox(6.3f, 5.8f, -3.7f, 0.4f, 1.3f, 1.8f, 0xFF1A2024);

        // Commander cupola + 12.7mm Kord AA machine gun
        t.addCylinderY(-1.8f, 5.2f, 4.2f, 2.5f, 2.3f, 1.3f, 10, dark);
        t.addBox(-1.4f, 7.2f, 4.3f, 1.4f, 1.1f, 0.9f, gunMetal);
        t.addCylinderX(1.7f, 7.3f, 4.3f, 0.24f, 0.20f, 6.0f, 6, gunMetal);

        // Rear snorkel tube & stowage bustle
        t.addBox(-10.5f, 2.6f, 0f, 3.4f, 2.8f, 11.4f, dark);
        t.addCylinderZ(-11.8f, 4.5f, 0f, 0.85f, 13.5f, 8, mid);
        t.addBox(-4.5f, 6.05f, 0f, 1.6f, 0.3f, 7.6f, whiteId);

        rig.turret = t;

        // BARREL: 125mm 2A46M-5
        GlMesh b = new GlMesh(400);
        rig.barrelOffsetX = 8.9f;
        rig.barrelOffsetY = 3.1f;
        rig.muzzleDistFromTurret = 36.8f;

        b.addBox(0.8f, 0f, 0f, 2.8f, 2.2f, 3.0f, dark);
        b.addCylinderX(13.8f, 0f, 0f, 0.72f, 0.56f, 27.2f, 10, base);
        b.addCylinderX(12.5f, 0f, 0f, 1.12f, 1.12f, 4.6f, 10, mid); // bore evacuator
        b.addCylinderX(27.4f, 0f, 0f, 0.64f, 0.64f, 1.2f, 10, gunMetal);
        rig.barrel = b;

        return rig;
    }

    // -------------------------------------------------------------------------
    // 4. RUSSIA BMP: BMP-3 (Twin 100mm + 30mm turret)
    // -------------------------------------------------------------------------
    private VehicleRig buildBmp3Ru() {
        VehicleRig rig = new VehicleRig();
        int base = 0xFF3A492E;
        int dark = 0xFF27321E;
        int mid = 0xFF4A5C3B;
        int trackCol = 0xFF20221E;
        int wheelCol = 0xFF344229;
        int gunMetal = 0xFF262A26;
        int whiteId = 0xFFE6E9E4;

        GlMesh h = new GlMesh(1800);
        addTankRunningGear(h, 35f, 8.8f, 6, 1.95f, 2.5f, trackCol, wheelCol, dark);

        // Wider amphibious hull
        h.addBox(-1.5f, 4.7f, 0f, 31.5f, 4.2f, 15.6f, dark);
        // Flat-angled wide amphibious bow + trim vane
        h.addTaperedBoxOffset(15.2f, 3.1f, 0f, 9.2f, 15.4f, 4.8f, 15.0f, -2.2f, 5.2f, base);
        h.addBoxRotZ(17.9f, 7.6f, 0f, 2.6f, 0.5f, 14.0f, -0.32f, mid);
        // Upper hull & twin bow PKT machine gun blisters
        h.addTaperedBox(-1.8f, 6.4f, 0f, 29.5f, 16.8f, 27.0f, 14.2f, 2.5f, base);
        for (int s = -1; s <= 1; s += 2) {
            h.addBox(12.2f, 8.3f, s * 4.8f, 3.0f, 1.1f, 2.2f, dark);
            h.addCylinderX(14.5f, 8.3f, s * 4.8f, 0.22f, 0.18f, 2.6f, 6, gunMetal);
            // Side skirts
            h.addBox(-1.5f, 6.0f, s * 9.5f, 33.0f, 1.4f, 2.0f, dark);
            // Rear hydro-jet ports
            h.addCylinderX(-17.4f, 5.3f, s * 4.4f, 1.1f, 1.1f, 1.2f, 8, gunMetal);
        }
        // Central driver hatch & rear deck louvers
        h.addBox(10.5f, 9.0f, 0f, 3.0f, 0.5f, 3.0f, dark);
        h.addBox(-11.5f, 8.95f, 0f, 7.5f, 0.4f, 11.0f, 0xFF1D2419);
        h.addBox(-8.5f, 9.05f, 0f, 1.4f, 0.25f, 10.5f, whiteId);
        rig.hull = h;

        // TURRET (rounded-conical BMP-3 turret)
        GlMesh t = new GlMesh(900);
        rig.turretPivotX = 1.2f;
        rig.turretPivotY = 8.9f;

        t.addCylinderY(0f, 0f, 0f, 6.8f, 4.7f, 3.6f, 12, base);
        t.addBox(-0.6f, 1.8f, 0f, 10.2f, 3.2f, 9.6f, base);
        // Sight & cupolas
        t.addCylinderY(-1.4f, 3.6f, 2.2f, 1.6f, 1.6f, 0.7f, 8, dark);
        t.addCylinderY(-1.4f, 3.6f, -2.2f, 1.5f, 1.5f, 0.7f, 8, dark);
        t.addBox(3.4f, 4.0f, -2.0f, 1.8f, 1.1f, 1.6f, gunMetal);
        // 3+3 smoke launchers
        for (int s = -1; s <= 1; s += 2) {
            t.addBoxRotY(2.6f, 2.0f, s * 6.0f, 2.3f, 0.9f, 0.8f, s * 0.35f, gunMetal);
        }
        t.addBox(-1.5f, 3.75f, 0f, 1.3f, 0.25f, 6.5f, whiteId);
        rig.turret = t;

        // BARREL: Twin 100mm 2A70 gun-launcher + 30mm 2A72 autocannon!
        GlMesh b = new GlMesh(350);
        rig.barrelOffsetX = 5.4f;
        rig.barrelOffsetY = 2.1f;
        rig.muzzleDistFromTurret = 26.5f;

        b.addBox(0.5f, 0f, 0.4f, 2.0f, 1.7f, 3.4f, dark);
        // 100mm main gun-launcher (thicker, shorter)
        b.addCylinderX(8.8f, 0f, 0f, 0.72f, 0.62f, 16.5f, 10, mid);
        b.addCylinderX(17.1f, 0f, 0f, 0.76f, 0.76f, 0.8f, 10, gunMetal);
        // Coaxial 30mm 2A72 autocannon (longer, thinner, right beside 100mm!)
        b.addCylinderX(10.8f, 0f, 1.35f, 0.36f, 0.26f, 20.5f, 8, gunMetal);
        b.addCylinderX(21.1f, 0f, 1.35f, 0.42f, 0.38f, 1.0f, 8, gunMetal);
        rig.barrel = b;

        return rig;
    }

    private void addTankRunningGear(GlMesh m, float trackLen, float zOffset, int numWheels,
                                    float wheelR, float trackWidth,
                                    int trackCol, int wheelCol, int darkCol) {
        float halfLen = trackLen * 0.5f;
        for (int s = -1; s <= 1; s += 2) {
            float tz = s * zOffset;
            // Lower & upper track runs + front/rear angled runs
            m.addBox(0f, 0.6f, tz, trackLen - 4.0f, 1.1f, trackWidth, trackCol);
            m.addBox(0f, wheelR * 2f + 0.4f, tz, trackLen - 2.0f, 0.9f, trackWidth, trackCol);
            m.addBoxRotZ(halfLen - 1.5f, wheelR + 0.3f, tz, 5.2f, 1.0f, trackWidth, 0.72f, trackCol);
            m.addBoxRotZ(-halfLen + 1.5f, wheelR + 0.3f, tz, 5.2f, 1.0f, trackWidth, -0.72f, trackCol);

            // Road wheels
            float span = trackLen - 9.0f;
            for (int w = 0; w < numWheels; w++) {
                float wx = -span * 0.5f + span * w / Math.max(1, numWheels - 1);
                m.addCylinderZ(wx, wheelR + 0.5f, tz, wheelR, trackWidth + 0.35f, 10, wheelCol);
                m.addCylinderZ(wx, wheelR + 0.5f, tz + s * 0.3f, wheelR * 0.45f, trackWidth + 0.5f, 8, darkCol);
            }
            // Front idler & rear drive sprocket
            m.addCylinderZ(halfLen - 2.0f, wheelR * 1.45f + 0.5f, tz, wheelR * 0.85f, trackWidth + 0.25f, 8, darkCol);
            m.addCylinderZ(-halfLen + 2.0f, wheelR * 1.45f + 0.5f, tz, wheelR * 0.90f, trackWidth + 0.25f, 8, darkCol);
        }
    }

    private void addWhiteCrossY(GlMesh m, float cx, float y, float cz, float size, float thick, int col) {
        m.addBox(cx, y, cz, size, 0.22f, thick, col);
        m.addBox(cx, y, cz, thick, 0.22f, size, col);
    }
}


