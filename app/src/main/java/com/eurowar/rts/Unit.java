package com.eurowar.rts;

/**
 * Represents a single combat vehicle (Tank or BMP) on the battlefield.
 */
public class Unit {
    private static int NEXT_ID = 1;

    public final int id;
    public final Faction faction;
    public final UnitType type;

    public float x;
    public float y;
    public float vx;
    public float vy;
    public float bodyAngle;
    public float turretAngle;

    // Orders
    public boolean hasMoveOrder;
    public float moveTargetX;
    public float moveTargetY;

    public Unit attackTarget;       // Explicit or auto-acquired enemy target
    public boolean explicitOrder;   // True if player/AI explicitly ordered attack on attackTarget

    public boolean hasGroundFireOrder;
    public float fireTargetX;
    public float fireTargetY;

    // Combat & animation timers
    public float reloadTimer;
    public float recoil;
    public float trackPhase;
    public float treadSpawnAccum;
    public float flashTimer;

    public boolean selected;
    public boolean alive = true;
    public float wreckSmokeTimer;
    public float spawnPulse = 1.0f;

    // Fog of war: seconds this unit stays revealed to each faction (index = Faction.ordinal())
    public final float[] seenTimer = new float[2];
    public final float[] lastKnownX = new float[2];
    public final float[] lastKnownY = new float[2];

    public Unit(Faction faction, UnitType type, float x, float y, float initialAngle) {
        this.id = NEXT_ID++;
        this.faction = faction;
        this.type = type;
        this.x = x;
        this.y = y;
        this.bodyAngle = initialAngle;
        this.turretAngle = initialAngle;
        this.reloadTimer = 0.25f;
    }

    public void issueMoveOrder(float tx, float ty) {
        this.hasMoveOrder = true;
        this.moveTargetX = tx;
        this.moveTargetY = ty;
        this.hasGroundFireOrder = false;
        if (this.explicitOrder) {
            this.attackTarget = null;
            this.explicitOrder = false;
        }
    }

    public void issueAttackOrder(Unit enemy) {
        this.attackTarget = enemy;
        this.explicitOrder = true;
        this.hasGroundFireOrder = false;
    }

    public void issueGroundFireOrder(float tx, float ty) {
        this.hasGroundFireOrder = true;
        this.fireTargetX = tx;
        this.fireTargetY = ty;
        this.attackTarget = null;
        this.explicitOrder = false;
    }

    public void stopAllOrders() {
        this.hasMoveOrder = false;
        this.attackTarget = null;
        this.explicitOrder = false;
        this.hasGroundFireOrder = false;
        this.vx = 0f;
        this.vy = 0f;
    }

    /** True if the given faction can currently see this vehicle (own units are always visible). */
    public boolean isVisibleTo(Faction viewer) {
        return faction == viewer || seenTimer[viewer.ordinal()] > 0f;
    }

    public float distTo(float px, float py) {
        float dx = px - x;
        float dy = py - y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    public float distTo(Unit other) {
        return distTo(other.x, other.y);
    }
}


