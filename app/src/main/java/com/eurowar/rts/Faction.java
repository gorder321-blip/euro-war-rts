package com.eurowar.rts;

/**
 * Represents the two playable/AI factions in EuroWar RTS v1.
 */
public enum Faction {
    UKRAINE(
        "Украина",
        "ВСУ",
        0xFF1F78D1, // primary UI blue
        0xFFF4C41A, // accent yellow
        0xFF4F6337, // hull base olive
        0xFF394A26, // hull dark camo
        0xFF6A7D49, // hull light pixel patch
        0xFF5D7242, // turret color
        0xFF1F78D1, // badge stripe 1
        0xFFF4C41A, // badge stripe 2
        0xFF1F78D1  // badge stripe 3 (uses 2-stripe UA flag in renderer)
    ),
    RUSSIA(
        "Россия",
        "ВС РФ",
        0xFFD63B2F, // primary UI red
        0xFFE8ECF2, // accent white
        0xFF3A492E, // hull base dark green
        0xFF283320, // hull dark camo
        0xFF4C5E3C, // hull light camo
        0xFF445537, // turret color
        0xFFFFFFFF, // badge stripe 1 (white)
        0xFF1C5BC4, // badge stripe 2 (blue)
        0xFFD93025  // badge stripe 3 (red)
    );

    public final String displayName;
    public final String shortTag;
    public final int uiColor;
    public final int accentColor;
    public final int hullColor;
    public final int camoDarkColor;
    public final int camoLightColor;
    public final int turretColor;
    public final int flagColor1;
    public final int flagColor2;
    public final int flagColor3;

    Faction(String displayName, String shortTag, int uiColor, int accentColor,
            int hullColor, int camoDarkColor, int camoLightColor, int turretColor,
            int flagColor1, int flagColor2, int flagColor3) {
        this.displayName = displayName;
        this.shortTag = shortTag;
        this.uiColor = uiColor;
        this.accentColor = accentColor;
        this.hullColor = hullColor;
        this.camoDarkColor = camoDarkColor;
        this.camoLightColor = camoLightColor;
        this.turretColor = turretColor;
        this.flagColor1 = flagColor1;
        this.flagColor2 = flagColor2;
        this.flagColor3 = flagColor3;
    }

    public Faction opposite() {
        return this == UKRAINE ? RUSSIA : UKRAINE;
    }
}


