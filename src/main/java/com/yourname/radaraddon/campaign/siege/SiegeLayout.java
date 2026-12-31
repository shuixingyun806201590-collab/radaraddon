package com.yourname.radaraddon.campaign.siege;

import java.util.List;

/** A single selection for capture, reinforcement and map display. No world or plan retained. */
public final class SiegeLayout {
    public static final int BASE_RADIUS=42;
    public final List<SiegeZone> zones;
    public final SiegeZone friendly,enemy;
    public final int cx,cz,radius;
    private final int step,side;
    private final boolean[] mainland;

    SiegeLayout(List<SiegeZone> zones, SiegeZone friendly, SiegeZone enemy, SiegeLand land) {
        this.zones=List.copyOf(zones);
        this.friendly=friendly;
        this.enemy=enemy;
        cx=land.cx; cz=land.cz; radius=land.radius;
        step=land.step; side=land.side; mainland=land.mainland;
    }

    /** Off-grid pads and old save coordinates must also have an unbroken path to the surveyed grid. */
    public boolean connected(SiegeTerrain ground,int x,int z) {
        return SiegeLand.connected(ground,x,z,cx,cz,step,side,mainland);
    }
}
