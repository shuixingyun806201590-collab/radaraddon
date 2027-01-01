package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (user 11-06 in game: town defenders built on roofs / in courtyards wedged between house walls, one standing on its end, some
 * sunk in the ground): where a defending T-72's hull may be built in a town, decided on what the game reads around one candidate cell.
 * The game side ({@code CampaignGroundTanks.siegeSpot}) reads, over the hull's square (its largest half extent, rotation-proof, plus a
 * block of margin), each column's top block and whether the three blocks under it are solid, and whether the hull's box over the floor
 * is clear; this class says yes or why not. Pure Java, top-level.
 * <p>
 * 11-06 (second report, after a world reload: five defenders built in a row on the beach by the player's spawn, one on the water, far
 * from the besieged town): a cell must also lie in one of the town's sectors, away from campaign nodes, the world spawn and players
 * ({@link #place}); a defender standing outside its town is put back on its sector's seed ({@link #inTown}).
 * <p>
 * 11-12 audit: the search starts where the defender stands (its way in, away from the players), then its own sector's seed, then the
 * other seeds, enemy-held first ({@link #seedOrder}) - its own sector is where a counterattack's players are; no hull within
 * {@link #PLAYER_KEEP} of a player or inside a VS vehicle parked in the street ({@link #VEHICLE}); the hull's square is read column by
 * column and given up at the first column that fails ({@link #ground}, {@link #column}).
 */
public final class SiegeSpotCheck {
    public static final int OK = 0, UNLOADED = 1, OFF_LEVEL = 2, ROOF = 3, UNEVEN = 4, BLOCKED = 5, WATER = 6, OUTSIDE = 7, NODE = 8,
            SPAWN = 9, PLAYER = 10, VEHICLE = 11, COVERED = 12, SEEN = 13;
    public static final String[] CODE = {"OK","UNLOADED","OFF_LEVEL","ROOF","UNEVEN","BLOCKED","WATER","OUTSIDE",
            "NODE","SPAWN","PLAYER","VEHICLE","COVERED","SEEN"};
    public static final String[] WHY = {"open street", "chunk not loaded", "not at street level", "roof or floor over a room",
            "uneven ground under the hull", "walls or blocks in the hull's box", "water", "outside the town's sectors",
            "too near a campaign node", "too near the world spawn", "a player too close", "a vehicle in the hull's box", "under a roof",
            "in a player's sight"};
    /** The floor may be this far above / below the sector's street level (a hills town's terraces; a roof stands higher). */
    public static final int LEVEL_SLACK = 4;
    /** Solid blocks needed under each column's top: ground, not a roof over a room. */
    public static final int SOLID_BELOW = 3;
    /**
     * A column under the hull may be this far below its floor - the highest column under it (11-12 audit: one below the centre refused
     * every street of a hills town, graded up to 1:4; a hull spawned over a 2-block drop at one end settles; a column above the floor
     * would stand in the hull, as on 11-06).
     */
    public static final int DROP = 2;
    /** No hull within this of a campaign node's centre, the world spawn, a player (metres). */
    public static final double NODE_KEEP = 48.0, SPAWN_KEEP = 48.0, PLAYER_KEEP = 40.0;
    /** A defender this far past its town's radius (and in no sector) is out of town: virtual, real hull (it may chase a little). */
    public static final double VIRTUAL_SLACK = 16.0, REAL_SLACK = 96.0;

    // Do not place reserves beyond the leash that returns a hull to its sector.
    static final int RING = 38, RING_LIMIT = 72;
    public static boolean rear(SiegeTankTown town,int x,int z) {
        var layout=town.sectors.layout;
        if(layout==null || town.sectors.at(x,z)>=0)return false;
        if(Math.hypot(x-layout.friendly.x,z-layout.friendly.z)<=SiegeLayout.BASE_RADIUS)return false;
        double dx=x+.5-town.cx,dz=z+.5-town.cz;
        double r=Math.hypot(dx,dz);
        if(r>town.radius+RING_LIMIT)return false;
        if(Math.hypot(x-layout.enemy.x,z-layout.enemy.z)<=SiegeLayout.BASE_RADIUS)return true;
        double ax=layout.enemy.x+.5-town.cx,az=layout.enemy.z+.5-town.cz;
        return r>=town.radius && dx*ax+dz*az>0;
    }

    public static double[] deployment(SiegeTankTown town,double[] streets,boolean heavy){
        var layout=town.sectors.layout;
        if(layout==null)return heavy?new double[0]:streets;
        int i=heavy?0:streets.length;
        double[] points=java.util.Arrays.copyOf(streets,i+12);
        points[i++]=layout.enemy.x+.5;points[i++]=layout.enemy.z+.5;
        double facing=Math.atan2(layout.enemy.z+.5-town.cz,layout.enemy.x+.5-town.cx);
        for(int side:new int[]{0,1,-1,2,-2}){
            double a=facing+side*.55;
            points[i++]=town.cx+Math.cos(a)*(town.radius+RING);
            points[i++]=town.cz+Math.sin(a)*(town.radius+RING);
        }
        return points;
    }

    private SiegeSpotCheck() {
    }

    /**
     * floor: the centre column's top block y; street: the sector seed's street level (block y of the pavement); tops / solidBelow: per
     * column of the hull's square; boxClear: nothing but air / plants / old wrecks in the hull's box over the floor; wet: fluid at the floor.
     */
    public static int verdict(boolean loaded, int floor, int street, int[] tops, boolean[] solidBelow, boolean boxClear, boolean wet) {
        int v = ground(loaded, floor, street, wet);
        if (v != OK) return v;
        for (int i = 0; i < tops.length; i++) {
            v = column(tops[i], solidBelow[i], floor);
            if (v != OK) return v;
        }
        return boxClear ? OK : BLOCKED;
    }

    /** The centre cell alone: loaded, dry, at its sector's street level. */
    public static int ground(boolean loaded, int floor, int street, boolean wet) {
        if (!loaded) return UNLOADED;
        if (wet) return WATER;
        if (Math.abs(floor - street) > LEVEL_SLACK) return OFF_LEVEL;
        return OK;
    }

    /** One column of the hull's square: loaded, not above the floor and at most {@link #DROP} under it, solid ground under its top. */
    public static int column(int top, boolean solidBelow, int floor) {
        if (top == Integer.MIN_VALUE) return UNLOADED;
        if (top > floor || top < floor - DROP) return UNEVEN;
        if (!solidBelow) return ROOF;
        return OK;
    }

    /**
     * Where a defender's spot search goes, in order, as {x0, z0, x1, z1, ...}: where it stands (ux, uz) when that is in its town - a
     * new defender stands on its way-in seed, picked away from the players - then the seeds in {@link #seedOrder}.
     */
    public static double[] origins(boolean inTown, double ux, double uz, int own, int[] holder, double[] sx, double[] sz) {
        int[] order = seedOrder(own, holder, sx, sz, ux, uz);
        int k = 0;
        double[] out = new double[2 * (order.length + (inTown ? 1 : 0))];
        if (inTown) {
            out[k++] = ux;
            out[k++] = uz;
        }
        for (int i : order) {
            out[k++] = sx[i];
            out[k++] = sz[i];
        }
        return out;
    }

    /**
     * The seeds to search round after where the defender stands: its own sector's first, then the enemy-held ones ({@code holder} ==
     * {@link SiegeCapture#FOE}) nearest (fromX, fromZ) first, then the rest nearest first. own &lt; 0: none of its own.
     */
    public static int[] seedOrder(int own, int[] holder, double[] sx, double[] sz, double fromX, double fromZ) {
        int n = sx.length;
        int[] out = new int[n];
        double[] key = new double[n];
        for (int i = 0; i < n; i++) {
            int rank = i == own ? 0 : holder != null && i < holder.length && holder[i] == SiegeCapture.FOE ? 1 : 2;
            key[i] = rank * 1.0e9 + Math.hypot(sx[i] - fromX, sz[i] - fromZ);
            int k = i;   // insertion sort (a handful of sectors; no comparator objects on the tick path)
            while (k > 0 && key[out[k - 1]] > key[i]) {
                out[k] = out[k - 1];
                k--;
            }
            out[k] = i;
        }
        return out;
    }

    /**
     * Whether a candidate cell may hold a defender at all, before its ground is read: sector = the town sector of the cell (-1 outside
     * the town); node / spawn / player = distance to the nearest campaign node centre, the world spawn, the nearest player.
     */
    public static int place(int sector, double node, double spawn, double player) {
        return location(sector>=0,node,spawn,player);
    }
    public static int location(boolean allowed,double node,double spawn,double player){
        if (!allowed) return OUTSIDE;
        if (node < NODE_KEEP) return NODE;
        if (spawn < SPAWN_KEEP) return SPAWN;
        if (player < PLAYER_KEEP) return PLAYER;
        return OK;
    }

    /** Whether a defender stands in its town: in one of its sectors, or within the town's radius (+ slack: more for a real hull). */
    public static boolean inTown(int sector, double fromCentre, double radius, boolean real) {
        return sector >= 0 || fromCentre <= radius + (real ? REAL_SLACK : VIRTUAL_SLACK);
    }
}
