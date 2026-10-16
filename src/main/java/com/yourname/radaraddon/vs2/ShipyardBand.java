package com.yourname.radaraddon.vs2;

/**
 * Integer-only shipyard-claim band used to skip VS ship lookups on world coordinates.
 * Constants are copied from javap of VS 2.3.0-beta.10
 * {@code org.valkyrienskies.core.impl.game.ChunkAllocator#isChunkInShipyard}
 * and {@code ChunkClaim.Companion#getClaimXIndex} ({@code DIAMETER=256}).
 * Unconfigured or disabled: every query returns true (no skip).
 */
public final class ShipyardBand {
    /** Inclusive min claim X. {@code sipush -7000} then {@code if_icmpgt} in ChunkAllocator.isChunkInShipyard. */
    public static final int VS_MIN_CLAIM_X = -7000;
    /** Exclusive max claim X. {@code sipush 7001} then {@code if_icmpge}. */
    public static final int VS_MAX_CLAIM_X_EXCL = 7001;
    /** Inclusive min claim Z. {@code sipush 3000}. */
    public static final int VS_MIN_CLAIM_Z = 3000;
    /** Exclusive max claim Z. {@code sipush 7001}. */
    public static final int VS_MAX_CLAIM_Z_EXCL = 7001;
    /** {@code Math.floorDiv(chunk, 256)}; Companion.DIAMETER ConstantValue 256 = 1<<8. */
    public static final int VS_CLAIM_SHIFT = 8;

    private static volatile boolean loaded;
    private static volatile boolean on;
    private static volatile String reason = "unconfigured";
    private static int minX;
    private static int maxXExcl;
    private static int minZ;
    private static int maxZExcl;
    private static int shift;

    private ShipyardBand() {}

    public static boolean configure(int minClaimX, int maxClaimXExcl, int minClaimZ, int maxClaimZExcl, int claimShift) {
        if (minClaimX >= maxClaimXExcl || minClaimZ >= maxClaimZExcl) return false;
        if (claimShift < 0 || claimShift > 16) return false;
        minX = minClaimX;
        maxXExcl = maxClaimXExcl;
        minZ = minClaimZ;
        maxZExcl = maxClaimZExcl;
        shift = claimShift;
        loaded = true;
        on = true;
        reason = "ok";
        return true;
    }

    public static void disable(String why) {
        on = false;
        reason = why == null || why.isEmpty() ? "disabled" : why;
    }

    public static boolean enabled() {
        return loaded && on;
    }

    public static String status() {
        if (!loaded) return "band=unconfigured reason=" + reason;
        return "band=" + (on ? "on" : "off")
                + " minX=" + minX + " maxX=" + maxXExcl
                + " minZ=" + minZ + " maxZ=" + maxZExcl
                + " shift=" + shift
                + " reason=" + reason;
    }

    public static boolean maybeShipyardChunk(int chunkX, int chunkZ) {
        if (!loaded || !on) return true;
        int size = 1 << shift;
        int ix = Math.floorDiv(chunkX, size);
        int iz = Math.floorDiv(chunkZ, size);
        return ix >= minX && ix < maxXExcl && iz >= minZ && iz < maxZExcl;
    }

    public static boolean maybeShipyardBlock(int x, int z) {
        return maybeShipyardChunk(x >> 4, z >> 4);
    }
}
