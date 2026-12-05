package com.eurowar.rts;

import android.graphics.RectF;
import java.util.List;
import java.util.Random;

/**
 * AI commander controlling the opposing faction (Russia when player picks Ukraine, and vice versa).
 * Deploys Tanks and BMPs in its own deployment zone, advances through the village lanes, and engages targets.
 */
public class BotAI {
    private final Random rng = new Random();
    private float spawnCooldown = 0.6f;
    private float thinkTimer = 0.25f;
    private int laneCursor = 0;

    // Road lanes on the large village map (north dirt road, main asphalt road, south dirt road)
    private static final float LANE_NORTH = 470f;
    private static final float LANE_CENTER = VillageMap.HEIGHT * 0.5f;
    private static final float LANE_SOUTH = VillageMap.HEIGHT - 470f;

    public void reset() {
        spawnCooldown = 0.5f;
        thinkTimer = 0.2f;
        laneCursor = 0;
    }

    public void update(float dt, GameEngine engine) {
        Faction botFaction = engine.botFaction;
        Faction playerFaction = engine.playerFaction;

        // 1. Deploy reinforcements in bot's deployment zone
        spawnCooldown -= dt;
        int botAlive = engine.countAlive(botFaction);
        int maxActive = engine.sandboxMode ? 8 : 10;

        if (spawnCooldown <= 0f && botAlive < maxActive) {
            boolean wantTank = (botAlive % 2 == 0) ? rng.nextFloat() < 0.55f : rng.nextFloat() < 0.45f;
            UnitType chosen = wantTank ? UnitType.TANK : UnitType.BMP;
            if (!engine.canAfford(botFaction, chosen)) {
                if (engine.canAfford(botFaction, UnitType.BMP)) {
                    chosen = UnitType.BMP;
                } else {
                    chosen = null;
                }
            }

            if (chosen != null) {
                RectF zone = engine.map.getDeploymentZone(botFaction);
                float[] lanesY = {LANE_NORTH, LANE_CENTER, LANE_SOUTH};
                float baseY = lanesY[laneCursor % lanesY.length];
                laneCursor++;

                float sx = (botFaction == Faction.RUSSIA)
                        ? zone.left + 80f + rng.nextFloat() * 240f
                        : zone.right - 80f - rng.nextFloat() * 240f;
                float sy = Math.max(zone.top + 45f, Math.min(zone.bottom - 45f,
                        baseY + (rng.nextFloat() - 0.5f) * 220f));

                if (engine.spawnUnit(botFaction, chosen, sx, sy, true)) {
                    spawnCooldown = botAlive < 3 ? 1.3f : (engine.sandboxMode ? 3.2f : 2.8f);
                } else {
                    spawnCooldown = 0.4f;
                }
            } else {
                spawnCooldown = 1.5f;
            }
        }

        // 2. Tactical movement & firing decisions
        thinkTimer -= dt;
        if (thinkTimer > 0f) return;
        thinkTimer = 0.45f;

        List<Unit> units = engine.units;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.alive || u.faction != botFaction) continue;

            // Find closest enemy and closest enemy with clear Line of Sight
            Unit closestLos = null;
            float closestLosDist = Float.MAX_VALUE;
            Unit closestAny = null;
            float closestAnyDist = Float.MAX_VALUE;

            for (int j = 0; j < units.size(); j++) {
                Unit enemy = units.get(j);
                if (!enemy.alive || enemy.faction != playerFaction) continue;
                if (!enemy.isVisibleTo(botFaction)) continue; // fog of war: bot only reacts to spotted enemies
                float d = u.distTo(enemy);
                if (d < closestAnyDist) {
                    closestAnyDist = d;
                    closestAny = enemy;
                }
                if (d <= u.type.range * 1.15f && engine.map.hasLineOfSight(u.x, u.y, enemy.x, enemy.y)) {
                    if (d < closestLosDist) {
                        closestLosDist = d;
                        closestLos = enemy;
                    }
                }
            }

            if (closestLos != null) {
                u.issueAttackOrder(closestLos);
                // Hold ground if well within range so bot fires accurately
                if (closestLosDist <= u.type.range * 0.88f) {
                    u.hasMoveOrder = false;
                }
            } else if (closestAny != null) {
                u.issueAttackOrder(closestAny);
                // Advance toward enemy along village streets if far
                if (!u.hasMoveOrder || u.distTo(u.moveTargetX, u.moveTargetY) < 40f) {
                    float dirX = closestAny.x - u.x;
                    float dirY = closestAny.y - u.y;
                    float len = (float) Math.sqrt(dirX * dirX + dirY * dirY);
                    if (len > 1f) {
                        float step = Math.min(len * 0.6f, 240f);
                        float tx = u.x + (dirX / len) * step;
                        float ty = u.y + (dirY / len) * step + (u.id % 3 - 1) * 45f;
                        tx = Math.max(80f, Math.min(VillageMap.WIDTH - 80f, tx));
                        ty = Math.max(80f, Math.min(VillageMap.HEIGHT - 80f, ty));
                        u.issueMoveOrder(tx, ty);
                        // Keep attackTarget active while maneuvering
                        u.attackTarget = closestAny;
                        u.explicitOrder = true;
                    }
                }
            } else {
                // Nothing spotted: advance along a lane, pushing further toward the enemy as time passes
                if (!u.hasMoveOrder) {
                    float aggression = Math.min(1f, engine.matchTime / 100f);
                    float mid = VillageMap.WIDTH * 0.5f;
                    float startX = (botFaction == Faction.RUSSIA) ? mid + 260f : mid - 260f;
                    float endX = (botFaction == Faction.RUSSIA)
                            ? VillageMap.UKRAINE_ZONE.right + 380f
                            : VillageMap.RUSSIA_ZONE.left - 380f;
                    float wx = startX + (endX - startX) * aggression + (u.id % 3) * ((botFaction == Faction.RUSSIA) ? 70f : -70f);
                    float[] patrolY = {LANE_NORTH, LANE_CENTER, LANE_SOUTH};
                    float wy = patrolY[u.id % patrolY.length] + ((u.id % 2 == 0) ? -30f : 30f);
                    u.issueMoveOrder(wx, wy);
                }
            }
        }
    }
}


