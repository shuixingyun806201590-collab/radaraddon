package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.List;

/**
 * SOLDIER-4D2a: the player's soldiers' pure rules (FriendGroup's runtime uses them): how many an owner may add (PL-022 #7), which
 * squad slot a soldier takes (the MG gunner at member 0), squad ids, the point behind the owner and a soldier's point (attack,
 * hold, follow - or where it stands when the owner is not in the world). Pure Java, top-level; tested offline.
 */
public final class FriendRules {
    /** PL-022 #7: soldiers an owner / the server may have. */
    public static final int PARA_OWNER = 12, PARA_ALL = 32;
    public static boolean full(boolean para, int own, int all) {
        return own >= (para ? PARA_OWNER : PER_OWNER) || all >= (para ? PARA_ALL : ALL);
    }
    public static final int PER_OWNER = 15, ALL = 32;
    /** Squad size; squad ids start here (the campaign's squad ids are small numbers per town). */
    public static final int SQUAD = 5, SQUAD_BASE = 1_000_000;
    /** Following: this far behind the owner; over CATCH_UP blocks off its path searches go first. */
    public static final double BEHIND = 4, CATCH_UP = 12;
    private static int nextSquad = SQUAD_BASE;

    private FriendRules() {}

    /** Lower wins. A single squad keeps taking sectors. Additional squads can hold ground already gained. */
    public static double objectiveCost(double distance, boolean ours, boolean threatened, boolean reserve,
                                       boolean assigned, boolean current) {
        if (!Double.isFinite(distance) || distance > 256) return Double.POSITIVE_INFINITY;
        int rank = ours && threatened ? 0 : ours == reserve ? 1 : 2;
        return rank * 512 + (assigned ? 1536 : 0) + distance - (current ? 32 : 0);
    }

    /** Next squad id (from SQUAD_BASE, never repeated until the server stops: FriendGroup resets it then). */
    static void reserve(int id){if(id>=nextSquad && id<Integer.MAX_VALUE-1)nextSquad=id+1;}
    public static int nextSquadId() {
        return nextSquad++;
    }

    public static void resetSquadIds() {
        nextSquad = SQUAD_BASE;
    }

    /** How many more soldiers this owner may have: n clamped to 0..15, then the owner's and the server's room. */
    public static int room(int own, int all, int want) {
        int n = Math.max(0, Math.min(PER_OWNER, want));
        return Math.max(0, Math.min(n, Math.min(PER_OWNER - own, ALL - all)));
    }

    /**
     * The slot a soldier of this kind takes in a squad's five slots (taken[i]: slot i used): the MG gunner slot 0 when free;
     * a rifleman the lowest free of 1..4, slot 0 only when nothing else is free; -1 when the squad is full.
     */
    public static int slot(boolean[] taken, boolean mg) {
        if (mg && !taken[0]) return 0;
        for (int i = 1; i < taken.length; i++) if (!taken[i]) return i;
        return !taken[0] ? 0 : -1;
    }

    /** Squads for soldiers joining in this order (kinds): {squad index, member} each - the runtime's slot rule, in sequence. */
    public static int[][] assign(int[] kinds) {
        List<boolean[]> squads = new ArrayList<>();
        int[][] out = new int[kinds.length][];
        for (int i = 0; i < kinds.length; i++) {
            boolean mg = kinds[i] == SoldierKind.LMG;
            int sq = -1, m = -1;
            for (int s = 0; s < squads.size() && m < 0; s++) { m = slot(squads.get(s), mg); if (m >= 0) sq = s; }
            if (m < 0) { squads.add(new boolean[SQUAD]); sq = squads.size() - 1; m = slot(squads.get(sq), mg); }
            squads.get(sq)[m] = true;
            out[i] = new int[]{sq, m};
        }
        return out;
    }

    /** The point BEHIND blocks behind someone at (x, z) facing yaw (Minecraft degrees: 0 = +z). */
    public static double[] behind(double x, double z, float yaw) {
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r), fz = Math.cos(r);
        return new double[]{x - fx * BEHIND, z - fz * BEHIND};
    }

    /**
     * A soldier's point. attack / hold (x, z; null = none) first, else following: behind the owner (ownerOk: the owner stands in
     * this level's world, not seated) or, when not, where the soldier stands. The squad formation offset is added to a point that
     * is not the soldier's own spot.
     */
    public static double[] goal(double[] attack, double[] hold, boolean ownerOk, double ox, double oz, float ownerYaw, double sx, double sz, int member, int n) {
        double[] base = attack != null ? attack : hold != null ? hold : ownerOk ? behind(ox, oz, ownerYaw) : null;
        if (base == null) return new double[]{sx, sz};
        double[] off = SoldierSquads.offset(member, Math.max(n, SoldierSquads.MIN));
        return new double[]{base[0] + off[0], base[1] + off[1]};
    }
}
