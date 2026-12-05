package com.eurowar.rts;

import android.graphics.RectF;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Core RTS simulation engine: units, 1-shot projectiles, particles, camera, orders, and economy.
 */
public class GameEngine {
    public enum GameState {
        MENU,
        PLAYING,
        PAUSED,
        VICTORY,
        DEFEAT
    }

    public final VillageMap map = new VillageMap();
    public final FogOfWar fog;
    public final BotAI botAI = new BotAI();
    public final SoundEngine sound;
    private final Random rng = new Random();

    public GameState state = GameState.MENU;
    public Faction playerFaction = Faction.UKRAINE;
    public Faction botFaction = Faction.RUSSIA;
    public boolean sandboxMode = false;

    public final List<Unit> units = new ArrayList<>();
    public final List<Projectile> projectiles = new ArrayList<>();
    public final List<Particle> particles = new ArrayList<>();

    // Economy & stats
    public static final int STARTING_POINTS = 1400;
    public static final int MAX_KILL_BONUS = 600;
    public int playerPoints = STARTING_POINTS;
    public int botPoints = STARTING_POINTS;
    public int playerBonusEarned = 0;
    public int botBonusEarned = 0;

    public int playerKills = 0;
    public int botKills = 0;
    public int playerLosses = 0;
    public float matchTime = 0f;

    // Player UI & command modes
    public UnitType placementType = UnitType.TANK;
    public boolean fireOrderMode = false;
    public boolean autoFire = true;

    // 3D Camera (ground look-at target in VillageMap coords, plus orbit distance/pitch/yaw)
    public float camX = VillageMap.WIDTH * 0.5f;
    public float camY = VillageMap.HEIGHT * 0.5f;
    public float camDist = 660f;
    public float camPitchDeg = 48f;
    public float camYawDeg = 0f;
    public float screenW = 1280f;
    public float screenH = 720f;

    // Selection box in screen coordinates
    public boolean boxSelecting = false;
    public float boxStartX, boxStartY, boxEndX, boxEndY;

    // Toast feedback
    public String toastMessage = "";
    public float toastTimer = 0f;

    // Reusable vector
    private final float[] avoidVec = new float[2];

    public GameEngine(SoundEngine sound) {
        this.sound = sound;
        this.fog = new FogOfWar(map);
    }

    public void setScreenSize(float w, float h) {
        this.screenW = Math.max(1f, w);
        this.screenH = Math.max(1f, h);
        clampCamera();
    }

    public void startBattle(Faction chosenFaction, boolean sandbox) {
        this.playerFaction = chosenFaction;
        this.botFaction = chosenFaction.opposite();
        this.sandboxMode = sandbox;

        units.clear();
        projectiles.clear();
        particles.clear();
        botAI.reset();
        fog.reset();
        visionAccum = 0f;

        playerPoints = STARTING_POINTS;
        botPoints = STARTING_POINTS;
        playerBonusEarned = 0;
        botBonusEarned = 0;
        playerKills = 0;
        botKills = 0;
        playerLosses = 0;
        matchTime = 0f;

        placementType = UnitType.TANK;
        fireOrderMode = false;
        autoFire = true;
        boxSelecting = false;

        // Position 3D camera cleanly over player's deployment zone + village approach
        camDist = 650f;
        camPitchDeg = 48f;
        camYawDeg = 0f;
        camX = (playerFaction == Faction.UKRAINE) ? 760f : (VillageMap.WIDTH - 760f);
        camY = VillageMap.HEIGHT * 0.5f;
        clampCamera();

        state = GameState.PLAYING;
        showToast("Выбрана сторона: " + playerFaction.displayName + "! Разместите технику.");
    }

    public void showToast(String msg) {
        this.toastMessage = msg;
        this.toastTimer = 2.6f;
    }

    public boolean canAfford(Faction f, UnitType type) {
        if (sandboxMode) return true;
        int pts = (f == playerFaction) ? playerPoints : botPoints;
        return pts >= type.cost;
    }

    public boolean spawnUnit(Faction faction, UnitType type, float wx, float wy, boolean silent) {
        if (!map.isInDeploymentZone(faction, wx, wy)) {
            if (!silent) showToast("Ставьте технику только в своей зоне!");
            return false;
        }
        if (!canAfford(faction, type)) {
            if (!silent) showToast("Недостаточно очков (" + type.cost + ")!");
            return false;
        }

        // Nudge slightly if overlapping another unit or house
        float spawnX = wx;
        float spawnY = wy;
        if (!map.isSpawnClear(spawnX, spawnY, type.radius)) {
            boolean found = false;
            for (int r = 1; r <= 4 && !found; r++) {
                for (int a = 0; a < 8; a++) {
                    double ang = a * Math.PI / 4.0;
                    float cx = wx + (float) Math.cos(ang) * r * 28f;
                    float cy = wy + (float) Math.sin(ang) * r * 28f;
                    if (map.isInDeploymentZone(faction, cx, cy) && map.isSpawnClear(cx, cy, type.radius)) {
                        spawnX = cx;
                        spawnY = cy;
                        found = true;
                        break;
                    }
                }
            }
            if (!found) {
                if (!silent) showToast("Здесь преграда, выберите другое место");
                return false;
            }
        }

        if (!sandboxMode) {
            if (faction == playerFaction) playerPoints -= type.cost;
            else botPoints -= type.cost;
        }

        float angle = (faction == Faction.UKRAINE) ? 0f : (float) Math.PI;
        Unit u = new Unit(faction, type, spawnX, spawnY, angle);
        units.add(u);

        if (!silent) {
            sound.playClick();
        }
        return true;
    }

    public void update(float dt) {
        if (toastTimer > 0f) {
            toastTimer -= dt;
        }
        if (state != GameState.PLAYING) {
            return;
        }

        matchTime += dt;
        updateVision(dt);
        fog.update(dt, this);
        botAI.update(dt, this);

        updateUnits(dt);
        updateProjectiles(dt);
        updateParticles(dt);
        checkMatchEnd();
    }

    // -------------------------------------------------------------------------
    // Fog of war
    // -------------------------------------------------------------------------

    private float visionAccum = 0f;

    /**
     * Each vehicle sees enemy vehicles within its vision range, but only if no building blocks the
     * line between them. A spotted enemy stays revealed for a short moment so it does not flicker.
     * Spotting is shared between all vehicles of a side. Used for both the player and the bot.
     */
    private void updateVision(float dt) {
        int n = units.size();
        for (int i = 0; i < n; i++) {
            Unit u = units.get(i);
            if (u.seenTimer[0] > 0f) u.seenTimer[0] -= dt;
            if (u.seenTimer[1] > 0f) u.seenTimer[1] -= dt;
        }

        visionAccum += dt;
        if (visionAccum < 0.12f) return;
        visionAccum = 0f;

        for (int i = 0; i < n; i++) {
            Unit viewer = units.get(i);
            if (!viewer.alive) continue;
            float vr = viewer.type.visionRange;
            float vrSq = vr * vr;
            int fi = viewer.faction.ordinal();
            for (int j = 0; j < n; j++) {
                Unit t = units.get(j);
                if (!t.alive || t.faction == viewer.faction) continue;
                float dx = t.x - viewer.x;
                float dy = t.y - viewer.y;
                if (dx * dx + dy * dy > vrSq) continue;
                if (map.hasLineOfSight(viewer.x, viewer.y, t.x, t.y)) {
                    t.seenTimer[fi] = 0.7f;
                    t.lastKnownX[fi] = t.x;
                    t.lastKnownY[fi] = t.y;
                }
            }
        }
    }

    /** Can the human player currently see this vehicle? */
    public boolean isVisibleToPlayer(Unit u) {
        return u.isVisibleTo(playerFaction);
    }

    public int countVisibleEnemies() {
        int c = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.faction != playerFaction && isVisibleToPlayer(u)) c++;
        }
        return c;
    }

    /** Is this spot on the map currently lit up by the player's fog of war? */
    public boolean isPointVisibleToPlayer(float x, float y) {
        return fog.isVisible(x, y);
    }

    private void updateUnits(float dt) {
        int n = units.size();
        for (int i = 0; i < n; i++) {
            Unit u = units.get(i);
            if (!u.alive) {
                // Wreck smoldering smoke rising in 3D
                u.wreckSmokeTimer -= dt;
                if (u.wreckSmokeTimer <= 0f) {
                    u.wreckSmokeTimer = 0.20f + rng.nextFloat() * 0.16f;
                    Particle smoke = new Particle(
                            Particle.Kind.SMOKE,
                            u.x + (rng.nextFloat() - 0.5f) * 14f,
                            u.y + (rng.nextFloat() - 0.5f) * 14f,
                            8f,
                            (rng.nextFloat() - 0.5f) * 12f,
                            (rng.nextFloat() - 0.5f) * 12f,
                            22f + rng.nextFloat() * 14f,
                            0f,
                            7f, 22f, 1.55f, 0xAA262626
                    );
                    particles.add(smoke);
                }
                continue;
            }

            if (u.spawnPulse > 0f) {
                u.spawnPulse = Math.max(0f, u.spawnPulse - dt * 2.2f);
            }
            if (u.reloadTimer > 0f) {
                u.reloadTimer = Math.max(0f, u.reloadTimer - dt);
            }
            if (u.recoil > 0f) {
                u.recoil = Math.max(0f, u.recoil - dt * 18f);
            }
            if (u.flashTimer > 0f) {
                u.flashTimer = Math.max(0f, u.flashTimer - dt);
            }

            // Validate target
            if (u.attackTarget != null && !u.attackTarget.alive) {
                u.attackTarget = null;
                u.explicitOrder = false;
            }

            // Auto-acquire enemy if idle/auto-fire
            if (u.attackTarget == null && !u.hasGroundFireOrder && autoFire) {
                Unit best = null;
                float bestDist = u.type.range;
                for (int j = 0; j < n; j++) {
                    Unit other = units.get(j);
                    if (!other.alive || other.faction == u.faction) continue;
                    if (!other.isVisibleTo(u.faction)) continue;
                    float d = u.distTo(other);
                    if (d <= bestDist && map.hasLineOfSight(u.x, u.y, other.x, other.y)) {
                        bestDist = d;
                        best = other;
                    }
                }
                if (best != null) {
                    u.attackTarget = best;
                    u.explicitOrder = false;
                }
            }

            // Determine desired movement
            boolean wantMove = false;
            float destX = u.x;
            float destY = u.y;

            if (u.hasMoveOrder) {
                if (u.distTo(u.moveTargetX, u.moveTargetY) < 12f) {
                    u.hasMoveOrder = false;
                } else {
                    wantMove = true;
                    destX = u.moveTargetX;
                    destY = u.moveTargetY;
                }
            } else if (u.attackTarget != null && u.explicitOrder) {
                int fi = u.faction.ordinal();
                if (u.attackTarget.isVisibleTo(u.faction)) {
                    float d = u.distTo(u.attackTarget);
                    boolean los = map.hasLineOfSight(u.x, u.y, u.attackTarget.x, u.attackTarget.y);
                    if (d > u.type.range * 0.92f || !los) {
                        wantMove = true;
                        destX = u.attackTarget.x;
                        destY = u.attackTarget.y;
                    }
                } else {
                    // Target vanished into the fog: head to where it was last seen, then give up
                    float lx = u.attackTarget.lastKnownX[fi];
                    float ly = u.attackTarget.lastKnownY[fi];
                    if (u.distTo(lx, ly) < 40f) {
                        u.attackTarget = null;
                        u.explicitOrder = false;
                    } else {
                        wantMove = true;
                        destX = lx;
                        destY = ly;
                    }
                }
            } else if (u.hasGroundFireOrder) {
                float d = u.distTo(u.fireTargetX, u.fireTargetY);
                if (d > u.type.range * 0.95f) {
                    wantMove = true;
                    destX = u.fireTargetX;
                    destY = u.fireTargetY;
                }
            }

            if (wantMove) {
                float dx = destX - u.x;
                float dy = destY - u.y;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist > 1f) {
                    float dirX = dx / dist;
                    float dirY = dy / dist;

                    map.computeObstacleAvoidance(u.x, u.y, dirX, dirY, u.type.radius, avoidVec);
                    float steerX = dirX + avoidVec[0];
                    float steerY = dirY + avoidVec[1];
                    float slen = (float) Math.sqrt(steerX * steerX + steerY * steerY);
                    if (slen > 0.01f) {
                        steerX /= slen;
                        steerY /= slen;
                    }

                    float desiredAngle = (float) Math.atan2(steerY, steerX);
                    u.bodyAngle = rotateToward(u.bodyAngle, desiredAngle, u.type.bodyTurnSpeed * dt);

                    float roadMult = map.isOnRoad(u.x, u.y) ? 1.22f : 1.0f;
                    float align = Math.max(0.25f, (float) Math.cos(angleDiff(u.bodyAngle, desiredAngle)));
                    float spd = u.type.speed * roadMult * align;

                    u.vx = (float) Math.cos(u.bodyAngle) * spd;
                    u.vy = (float) Math.sin(u.bodyAngle) * spd;
                    u.x += u.vx * dt;
                    u.y += u.vy * dt;

                    u.trackPhase += spd * dt;
                    u.treadSpawnAccum += spd * dt;
                    if (u.treadSpawnAccum >= 18f) {
                        u.treadSpawnAccum = 0f;
                        spawnTreadPair(u);
                    }
                }
            } else {
                u.vx = 0f;
                u.vy = 0f;
            }

            // Aim turret and fire
            if (u.attackTarget != null && u.attackTarget.isVisibleTo(u.faction)) {
                float d = u.distTo(u.attackTarget);
                boolean los = map.hasLineOfSight(u.x, u.y, u.attackTarget.x, u.attackTarget.y);
                float aimAngle = (float) Math.atan2(u.attackTarget.y - u.y, u.attackTarget.x - u.x);
                u.turretAngle = rotateToward(u.turretAngle, aimAngle, u.type.turretTurnSpeed * dt);

                if (d <= u.type.range && los && Math.abs(angleDiff(u.turretAngle, aimAngle)) < 0.11f && u.reloadTimer <= 0f) {
                    fireProjectile(u, u.turretAngle);
                }
            } else if (u.hasGroundFireOrder) {
                float d = u.distTo(u.fireTargetX, u.fireTargetY);
                float aimAngle = (float) Math.atan2(u.fireTargetY - u.y, u.fireTargetX - u.x);
                u.turretAngle = rotateToward(u.turretAngle, aimAngle, u.type.turretTurnSpeed * dt);

                if (d <= u.type.range && Math.abs(angleDiff(u.turretAngle, aimAngle)) < 0.10f && u.reloadTimer <= 0f) {
                    fireProjectile(u, aimAngle);
                    u.hasGroundFireOrder = false;
                }
            } else if (wantMove) {
                // Smoothly align turret forward when cruising without a target
                u.turretAngle = rotateToward(u.turretAngle, u.bodyAngle, u.type.turretTurnSpeed * 0.65f * dt);
            }

            map.resolveObstacles(u);
        }

        // Soft separation between alive vehicles
        for (int i = 0; i < n; i++) {
            Unit a = units.get(i);
            if (!a.alive) continue;
            for (int j = i + 1; j < n; j++) {
                Unit b = units.get(j);
                if (!b.alive) continue;
                float minDist = a.type.radius + b.type.radius + 4f;
                float dx = b.x - a.x;
                float dy = b.y - a.y;
                float dSq = dx * dx + dy * dy;
                if (dSq < minDist * minDist) {
                    float d = (float) Math.sqrt(Math.max(0.01f, dSq));
                    float push = (minDist - d) * 0.5f;
                    float nx = dx / d;
                    float ny = dy / d;
                    a.x -= nx * push;
                    a.y -= ny * push;
                    b.x += nx * push;
                    b.y += ny * push;
                }
            }
            map.resolveObstacles(a);
        }
    }

    private void fireProjectile(Unit shooter, float angle) {
        float muzzleDist = shooter.type.barrelLength + 4f;
        float mx = shooter.x + (float) Math.cos(angle) * muzzleDist;
        float my = shooter.y + (float) Math.sin(angle) * muzzleDist;

        Projectile p = new Projectile(
                shooter.faction,
                shooter.type,
                mx, my,
                angle,
                shooter.type.projectileSpeed,
                shooter.type.range * 1.35f
        );
        projectiles.add(p);

        shooter.reloadTimer = shooter.type.reloadTime;
        shooter.recoil = shooter.type == UnitType.TANK ? 5.5f : 3.2f;
        shooter.flashTimer = 0.11f;

        // 3D Muzzle smoke puff at barrel height
        float barrelH = (shooter.type == UnitType.TANK) ? 13.5f : 11.0f;
        Particle puff = new Particle(
                Particle.Kind.SMOKE,
                mx, my, barrelH,
                (float) Math.cos(angle) * 52f,
                (float) Math.sin(angle) * 52f,
                6f, 0f,
                shooter.type == UnitType.TANK ? 7f : 4f,
                shooter.type == UnitType.TANK ? 22f : 12f,
                0.45f,
                0xBBDDDDDD
        );
        particles.add(puff);

        if (shooter.type == UnitType.TANK) sound.playTankShot();
        else sound.playBmpShot();
    }

    private void updateProjectiles(float dt) {
        Iterator<Projectile> it = projectiles.iterator();
        while (it.hasNext()) {
            Projectile p = it.next();
            p.update(dt);

            if (p.x < 0 || p.x > VillageMap.WIDTH || p.y < 0 || p.y > VillageMap.HEIGHT) {
                p.active = false;
            }

            if (p.active && map.hitsBuilding(p.prevX, p.prevY, p.x, p.y)) {
                p.active = false;
                spawnImpactSparks(p.x, p.y, 0xFFD9B382);
            }

            if (p.active) {
                for (int i = 0; i < units.size(); i++) {
                    Unit target = units.get(i);
                    if (!target.alive || target.faction == p.ownerFaction) continue;
                    float hitR = target.type.radius + 4f;
                    if (distPointToSegmentSq(target.x, target.y, p.prevX, p.prevY, p.x, p.y) <= hitR * hitR) {
                        // 1-SHOT KILL!
                        p.active = false;
                        destroyUnit(target, p.ownerFaction);
                        break;
                    }
                }
            }

            if (!p.active) {
                it.remove();
            }
        }
    }

    private void destroyUnit(Unit victim, Faction killerFaction) {
        victim.alive = false;
        victim.selected = false;
        victim.stopAllOrders();
        victim.wreckSmokeTimer = 0.05f;

        // Clear any targeting references to this unit
        for (int i = 0; i < units.size(); i++) {
            Unit other = units.get(i);
            if (other.attackTarget == victim) {
                other.attackTarget = null;
                other.explicitOrder = false;
            }
        }

        // Update kills & economy bonus
        if (killerFaction == playerFaction) {
            playerKills++;
            if (!sandboxMode && playerBonusEarned < MAX_KILL_BONUS) {
                int bonus = (victim.type == UnitType.TANK) ? 60 : 30;
                int actual = Math.min(bonus, MAX_KILL_BONUS - playerBonusEarned);
                playerPoints += actual;
                playerBonusEarned += actual;
            }
        } else {
            botKills++;
            if (!sandboxMode && botBonusEarned < MAX_KILL_BONUS) {
                int bonus = (victim.type == UnitType.TANK) ? 60 : 30;
                int actual = Math.min(bonus, MAX_KILL_BONUS - botBonusEarned);
                botPoints += actual;
                botBonusEarned += actual;
            }
        }
        if (victim.faction == playerFaction) {
            playerLosses++;
        }

        spawnExplosion(victim.x, victim.y, victim.type == UnitType.TANK ? 1.25f : 1.0f);
        sound.playExplosion();
    }

    private void spawnExplosion(float x, float y, float scale) {
        // Scorch crater on ground
        Particle crater = new Particle(Particle.Kind.CRATER, x, y, 0.2f, 0f, 0f, 0f, 0f,
                26f * scale, 26f * scale, 20f, 0xAA1B1815);
        particles.add(crater);

        // Shockwave ring on ground
        Particle ring = new Particle(Particle.Kind.SHOCKWAVE, x, y, 1.0f, 0f, 0f, 0f, 0f,
                10f, 72f * scale, 0.45f, 0xEEFFCC66);
        particles.add(ring);

        // 3D Fireballs bursting upward
        for (int i = 0; i < 12; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float spd = 18f + rng.nextFloat() * 75f * scale;
            float vz = 35f + rng.nextFloat() * 70f * scale;
            int col = (i % 2 == 0) ? 0xFFFF6A1A : 0xFFFFCC33;
            particles.add(new Particle(
                    Particle.Kind.FIRE,
                    x + (rng.nextFloat() - 0.5f) * 12f,
                    y + (rng.nextFloat() - 0.5f) * 12f,
                    6f + rng.nextFloat() * 8f,
                    (float) Math.cos(ang) * spd,
                    (float) Math.sin(ang) * spd,
                    vz,
                    45f,
                    12f * scale, 4f,
                    0.42f + rng.nextFloat() * 0.28f,
                    col
            ));
        }

        // 3D Debris sparks with gravity
        for (int i = 0; i < 16; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float spd = 70f + rng.nextFloat() * 170f * scale;
            float vz = 65f + rng.nextFloat() * 125f * scale;
            particles.add(new Particle(
                    Particle.Kind.SPARK,
                    x, y, 8f,
                    (float) Math.cos(ang) * spd,
                    (float) Math.sin(ang) * spd,
                    vz,
                    220f,
                    3.5f, 1.5f,
                    0.45f + rng.nextFloat() * 0.4f,
                    0xFFFFE066
            ));
        }

        // Floating combat text above vehicle
        Particle txt = new Particle(Particle.Kind.TEXT, x, y, 28f,
                0f, 0f, 24f, 0f,
                16f, 16f, 1.2f, 0xFFFF5544);
        txt.text = "УНИЧТОЖЕН!";
        particles.add(txt);
    }

    private void spawnImpactSparks(float x, float y, int color) {
        for (int i = 0; i < 8; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float spd = 35f + rng.nextFloat() * 90f;
            float vz = 30f + rng.nextFloat() * 75f;
            particles.add(new Particle(Particle.Kind.SPARK, x, y, 10f,
                    (float) Math.cos(ang) * spd, (float) Math.sin(ang) * spd, vz, 200f,
                    3f, 1f, 0.35f, color));
        }
        particles.add(new Particle(Particle.Kind.SMOKE, x, y, 10f, 0f, 0f, 22f, 0f,
                6f, 18f, 0.55f, 0xAA888888));
    }

    private void spawnTreadPair(Unit u) {
        float perpX = -(float) Math.sin(u.bodyAngle);
        float perpY = (float) Math.cos(u.bodyAngle);
        float offset = u.type == UnitType.TANK ? 13f : 10f;
        for (int s = -1; s <= 1; s += 2) {
            Particle tr = new Particle(
                    Particle.Kind.TREAD,
                    u.x + perpX * offset * s,
                    u.y + perpY * offset * s,
                    0f, 0f, 5f, 5f, 6.5f, 0x553B3328
            );
            tr.angle = u.bodyAngle;
            particles.add(tr);
        }
    }

    private void updateParticles(float dt) {
        Iterator<Particle> it = particles.iterator();
        while (it.hasNext()) {
            Particle p = it.next();
            p.update(dt);
            if (p.isDead()) {
                it.remove();
            }
        }
    }

    private void checkMatchEnd() {
        if (sandboxMode || matchTime < 3.0f) return;

        int playerAlive = countAlive(playerFaction);
        int botAlive = countAlive(botFaction);

        if (botAlive == 0 && botPoints < UnitType.BMP.cost) {
            state = GameState.VICTORY;
        } else if (playerAlive == 0 && playerPoints < UnitType.BMP.cost) {
            state = GameState.DEFEAT;
        }
    }

    public int countAlive(Faction f) {
        int c = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.faction == f) c++;
        }
        return c;
    }

    public int countSelected() {
        int c = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.selected && u.faction == playerFaction) c++;
        }
        return c;
    }

    public void selectAllPlayerUnits() {
        int count = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.faction == playerFaction) {
                u.selected = true;
                count++;
            } else {
                u.selected = false;
            }
        }
        placementType = null;
        fireOrderMode = false;
        if (count > 0) {
            sound.playClick();
            showToast("Выбрано техники: " + count);
        } else {
            showToast("Сначала разместите технику!");
        }
    }

    public void stopSelectedUnits() {
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.selected && u.faction == playerFaction) {
                u.stopAllOrders();
            }
        }
        fireOrderMode = false;
        sound.playClick();
    }

    public Unit findUnitAt(float wx, float wy, Faction filterFaction, float extraRadius) {
        Unit best = null;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.alive) continue;
            if (filterFaction != null && u.faction != filterFaction) continue;
            if (!isVisibleToPlayer(u)) continue;
            float r = u.type.radius + extraRadius;
            float d = u.distTo(wx, wy);
            if (d <= r && d < bestDist) {
                bestDist = d;
                best = u;
            }
        }
        return best;
    }

    public void selectInWorldRect(float x1, float y1, float x2, float y2) {
        float left = Math.min(x1, x2);
        float right = Math.max(x1, x2);
        float top = Math.min(y1, y2);
        float bottom = Math.max(y1, y2);
        int count = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.faction == playerFaction &&
                u.x >= left && u.x <= right && u.y >= top && u.y <= bottom) {
                u.selected = true;
                count++;
            } else {
                u.selected = false;
            }
        }
        if (count > 0) {
            placementType = null;
            sound.playClick();
        }
    }

    public void issueFormationMove(float wx, float wy) {
        List<Unit> sel = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.selected && u.faction == playerFaction) {
                sel.add(u);
            }
        }
        if (sel.isEmpty()) return;

        int cols = (int) Math.ceil(Math.sqrt(sel.size()));
        float spacing = 58f;
        for (int i = 0; i < sel.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            float ox = (col - (cols - 1) * 0.5f) * spacing;
            float oy = (row - ((sel.size() - 1) / cols) * 0.5f) * spacing;
            float tx = Math.max(45f, Math.min(VillageMap.WIDTH - 45f, wx + ox));
            float ty = Math.max(55f, Math.min(VillageMap.HEIGHT - 55f, wy + oy));
            sel.get(i).issueMoveOrder(tx, ty);
        }
        sound.playClick();
    }

    public void issueAttackOrderOn(Unit enemy) {
        int count = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.selected && u.faction == playerFaction) {
                u.issueAttackOrder(enemy);
                count++;
            }
        }
        if (count > 0) {
            sound.playClick();
            showToast("Огонь по цели: " + enemy.type.getLocalizedName(enemy.faction));
        }
    }

    public void issueGroundFire(float wx, float wy) {
        int count = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive && u.selected && u.faction == playerFaction) {
                u.issueGroundFireOrder(wx, wy);
                count++;
            }
        }
        if (count > 0) {
            sound.playClick();
            showToast("Приказ: Огонь по координатам!");
        }
    }

    public void clampCamera() {
        camDist = Math.max(210f, Math.min(1900f, camDist));
        camPitchDeg = Math.max(26f, Math.min(78f, camPitchDeg));
        camX = Math.max(40f, Math.min(VillageMap.WIDTH - 40f, camX));
        camY = Math.max(40f, Math.min(VillageMap.HEIGHT - 40f, camY));
    }

    public float getApproxViewHalfWidth() {
        float aspect = screenW / Math.max(1f, screenH);
        return camDist * 0.56f * aspect;
    }

    public float getApproxViewHalfHeight() {
        return camDist * 0.56f;
    }

    private static float angleDiff(float from, float to) {
        float d = to - from;
        while (d > Math.PI) d -= (float) (Math.PI * 2.0);
        while (d < -Math.PI) d += (float) (Math.PI * 2.0);
        return d;
    }

    private static float rotateToward(float current, float target, float maxStep) {
        float diff = angleDiff(current, target);
        if (Math.abs(diff) <= maxStep) return target;
        return current + Math.signum(diff) * maxStep;
    }

    private static float distPointToSegmentSq(float px, float py, float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float lenSq = dx * dx + dy * dy;
        if (lenSq < 1e-5f) {
            float ex = px - x1;
            float ey = py - y1;
            return ex * ex + ey * ey;
        }
        float t = Math.max(0f, Math.min(1f, ((px - x1) * dx + (py - y1) * dy) / lenSq));
        float projX = x1 + t * dx;
        float projY = y1 + t * dy;
        float ex = px - projX;
        float ey = py - projY;
        return ex * ex + ey * ey;
    }
}


