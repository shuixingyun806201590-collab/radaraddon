package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.siege.SiegeSightings;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.UUID;

/**
 * SOLDIER-4D1: the campaign town as a soldier group - every call forwards to SiegeInfantry as before; sighted / friendInLine /
 * referenceDistance are SoldierBrainGoal's former blocks, moved verbatim. Stateless singleton. Top-level.
 */
public final class SiegeGroup implements SoldierGroup {
    public static final SiegeGroup INSTANCE = new SiegeGroup();

    private SiegeGroup() {}

    private static SiegeSoldier of(SoldierBody b) {
        return (SiegeSoldier) b;
    }

    @Override
    public SoldierSquad squad(SoldierBody b) {
        return SiegeInfantry.squad(of(b));
    }

    @Override
    public Collection<? extends SoldierBody> mates(SoldierBody b) {
        return SiegeInfantry.of(of(b).town());
    }

    @Override
    public double[] aside(SoldierBody b) {
        return SiegeInfantry.aside(of(b));
    }

    @Override
    public Vec3 searchSpot(SoldierBody b, long now) {
        return SiegeInfantry.searchSpot(of(b), now);
    }

    @Override
    public void visited(SoldierBody b) {
        SiegeInfantry.visited(of(b));
    }

    @Override
    public SoldierSearch searchOf(SoldierBody b) {
        return SiegeInfantry.searchOf(of(b).town());
    }

    @Override
    public boolean relocate(ServerLevel l, SoldierBody b) {
        return SiegeInfantry.relocate(l, of(b));
    }

    /**
     * SOLDIER-2b: what this soldier sees goes into the town's memory (a person: always, found or not); GV-21 shared vision
     * (user 11-12): what a soldier sees cues the town's defender tanks - a person found online, else a hull; town >= 0 only.
     */
    @Override
    public void sighted(SoldierBody b, Vec3 aim, UUID person, long ship, ServerLevel l, long now) {
        SiegeSoldier s = of(b);
        if (aim != null) MotorArtillery.sighted(l, s, aim, now);
        if (person != null && aim != null) SiegeInfantry.sighted(s, aim.x, aim.z, now);
        if (aim != null && s.town() >= 0) {
            ServerPlayer seen = person == null || l.getServer() == null ? null : l.getServer().getPlayerList().getPlayer(person);
            if (seen != null) SiegeSightings.report(s.town(), SiegeSightings.PERSON, seen.getId(), aim.x, aim.y, aim.z, now, SiegeSightings.SOLDIER);
            else if (person == null && ship > 0) SiegeSightings.report(s.town(), SiegeSightings.HULL, ship, aim.x, aim.y, aim.z, now, SiegeSightings.SOLDIER);
        }
    }

    /** Keep the wide clearance for launchers and use actual stances in a city firefight. */
    @Override
    public boolean friendInLine(SoldierBody b, Vec3 eye, Vec3 aim) {
        SiegeSoldier s = of(b);
        if (!SoldierKind.launcher(b.kind()) && SoldierBodies.urban(b)) {
            for (var mate : SiegeInfantry.of(s.town()))
                if (mate!=s && mate.isAlive() && SoldierBodies.blocks(s,eye,aim,mate.getBoundingBox())) return true;
            return false;
        }
        Vec3 d = aim.subtract(eye);
        double len = d.length();
        if (len < 1) return false;
        Vec3 u = d.scale(1 / len);
        for (SiegeSoldier o : SiegeInfantry.of(s.town())) {
            if (o == s || !o.isAlive()) continue;
            Vec3 r = o.position().add(0, 1, 0).subtract(eye);
            double along = r.dot(u);
            if (along < 0.5 || along > len) continue;
            if (r.subtract(u.scale(along)).lengthSqr() < 1.0) return true;
        }
        return false;
    }

    /** Nearest player's horizontal distance - SOLDIER-FIX1: world positions (a seated player counts where the hull is). */
    @Override
    public double referenceDistance(SoldierBody b, ServerLevel l) {
        SiegeSoldier s = of(b);
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (p.isSpectator()) continue;
            Vec3 w = SoldierPlayers.at(l, p);
            if (w != null) best = Math.min(best, Math.hypot(w.x - s.getX(), w.z - s.getZ()));
        }
        return best;
    }
}
