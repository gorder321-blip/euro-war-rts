package com.eurowar.rts;

/**
 * Shell / cannon projectile fired by a Tank or BMP.
 * Destroys any enemy vehicle in 1 direct hit.
 */
public class Projectile {
    public final Faction ownerFaction;
    public final UnitType sourceType;
    public float x;
    public float y;
    public float prevX;
    public float prevY;
    public final float vx;
    public final float vy;
    public final float angle;
    public float distanceTraveled;
    public final float maxDistance;
    public boolean active = true;

    public Projectile(Faction ownerFaction, UnitType sourceType,
                      float x, float y, float angle, float speed, float maxDistance) {
        this.ownerFaction = ownerFaction;
        this.sourceType = sourceType;
        this.x = x;
        this.y = y;
        this.prevX = x;
        this.prevY = y;
        this.angle = angle;
        this.vx = (float) Math.cos(angle) * speed;
        this.vy = (float) Math.sin(angle) * speed;
        this.maxDistance = maxDistance;
    }

    public void update(float dt) {
        prevX = x;
        prevY = y;
        float stepX = vx * dt;
        float stepY = vy * dt;
        x += stepX;
        y += stepY;
        distanceTraveled += (float) Math.sqrt(stepX * stepX + stepY * stepY);
        if (distanceTraveled >= maxDistance) {
            active = false;
        }
    }
}


