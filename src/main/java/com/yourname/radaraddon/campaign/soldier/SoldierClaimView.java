package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4B3 (B5): the ground as one member's cover search sees it - a cell claimed by a squad mate (SoldierClaims.free) is not
 * standable, so SoldierCover's searches skip it unchanged; everything else as the ground says. Pure Java, top-level.
 */
public final class SoldierClaimView implements SoldierGround {
    private final SoldierGround g;
    private final SoldierClaims claims;
    private final int member;
    private final long now;

    public SoldierClaimView(SoldierGround g, SoldierClaims claims, int member, long now) {
        this.g = g;
        this.claims = claims;
        this.member = member;
        this.now = now;
    }

    @Override
    public boolean solid(int x, int y, int z) {
        return g.solid(x, y, z);
    }

    @Override
    public boolean standable(int x, int y, int z) {
        return g.standable(x, y, z) && claims.free(x + .5, y, z + .5, member, now);
    }

    @Override
    public boolean open(int x, int y, int z) {
        return g.open(x, y, z);
    }

    @Override
    public boolean loaded(int x, int z) {
        return g.loaded(x, z);
    }
}
