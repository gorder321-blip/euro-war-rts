package com.eurowar.rts;

/**
 * Vehicle classes available to each faction in v1: Tank and BMP.
 * Real-life vehicles:
 *  - Ukraine: T-64BM "Bulat" & BMP-2
 *  - Russia:  T-72B3M & BMP-3
 * All vehicles are destroyed in 1 direct hit as requested.
 */
public enum UnitType {
    TANK(
        "Танк",
        200,    // cost
        82f,    // move speed (units/s)
        480f,   // firing range (units)
        2.35f,  // reload time (s)
        2.4f,   // turret rotation speed (rad/s)
        2.3f,   // hull rotation speed (rad/s)
        690f,   // projectile speed (units/s)
        22f,    // collision radius (units)
        34f,    // barrel length (units)
        650f    // vision range (units)
    ),
    BMP(
        "БМП",
        100,    // cost
        132f,   // move speed (units/s)
        355f,   // firing range (units)
        1.25f,  // reload time (s)
        3.8f,   // turret rotation speed (rad/s)
        3.4f,   // hull rotation speed (rad/s)
        780f,   // projectile speed (units/s)
        18f,    // collision radius (units)
        25f,    // barrel length (units)
        720f    // vision range (units)
    );

    public final String baseName;
    public final int cost;
    public final float speed;
    public final float range;
    public final float reloadTime;
    public final float turretTurnSpeed;
    public final float bodyTurnSpeed;
    public final float projectileSpeed;
    public final float radius;
    public final float barrelLength;
    public final float visionRange;

    UnitType(String baseName, int cost, float speed, float range, float reloadTime,
             float turretTurnSpeed, float bodyTurnSpeed, float projectileSpeed,
             float radius, float barrelLength, float visionRange) {
        this.baseName = baseName;
        this.cost = cost;
        this.speed = speed;
        this.range = range;
        this.reloadTime = reloadTime;
        this.turretTurnSpeed = turretTurnSpeed;
        this.bodyTurnSpeed = bodyTurnSpeed;
        this.projectileSpeed = projectileSpeed;
        this.radius = radius;
        this.barrelLength = barrelLength;
        this.visionRange = visionRange;
    }

    public String getLocalizedName(Faction faction) {
        if (faction == Faction.UKRAINE) {
            return this == TANK ? "Украинский танк (Т-64БМ)" : "Украинский БМП-2";
        } else {
            return this == TANK ? "Танк РФ (Т-72Б3М)" : "БМП РФ (БМП-3)";
        }
    }

    public String getShortModel(Faction faction) {
        if (faction == Faction.UKRAINE) {
            return this == TANK ? "Т-64БМ" : "БМП-2";
        } else {
            return this == TANK ? "Т-72Б3М" : "БМП-3";
        }
    }
}


