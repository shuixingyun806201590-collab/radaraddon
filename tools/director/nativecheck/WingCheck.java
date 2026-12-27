package com.yourname.radaraddon.ai.tac;

import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.campaign.FilmMode;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovBuildScope;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** Single isolated test. Launch each live TAOV hull once. From launch onward only read the AI and its spawn receipts. */
public final class WingCheck {
    private WingCheck() {}
    private static final String[] NAMES = {"jh17-bomb", "jh17"};
    private static final int TIMEOUT = 1800;
    private static final long[] ships = new long[2];
    private static final Vec3[] starts = new Vec3[2];
    private static final boolean[] added = new boolean[2];
    private static final GaPilot[] pilots = new GaPilot[2];
    private static int start = -1, spawned = -1, launch = -1, formed = -1, shotPass = -1;
    private static long priorGun, priorBomb, rounds, drops;
    private static GaTarget strike;
    private static boolean done;

    public static boolean tick(ServerLevel level, ServerPlayer player, int age, BlockPos ground) {
        if (done) return true;
        try {
            done = advance(level, player, age, ground);
            if (done) release(level);
            return done;
        } catch (RuntimeException ex) {
            release(level);
            throw ex;
        }
    }

    private static boolean advance(ServerLevel l, ServerPlayer player, int age, BlockPos ground) {
        if (start < 0) {
            start = age;
            if (FilmMode.hidden(player) || player instanceof net.minecraftforge.common.util.FakePlayer)
                throw failure("requires a visible client player for ground targeting");
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(ground.getX() + .5, ground.getY(), ground.getZ() + .5);
            Vec3 origin = Vec3.atBottomCenterOf(ground);
            starts[0] = origin.add(0, 220, -1750);
            starts[1] = origin.add(30, 235, -1870);
            for (int i = 0; i < 2; i++) {
                ChunkPos c = new ChunkPos(BlockPos.containing(starts[i]));
                added[i] = l.setChunkForced(c.x, c.z, true);
            }
            RadarAddonMod.LOGGER.info("[WingCheck] target={} at {} start={}", player.getUUID(), origin, start);
            return false;
        }
        if (age - start > TIMEOUT) throw failure("timeout");
        if (spawned < 0) {
            if (age - start < 10 || !l.hasChunkAt(BlockPos.containing(starts[0]))
                    || !l.hasChunkAt(BlockPos.containing(starts[1]))) return false;
            for (int i = 0; i < 2; i++) ships[i] = spawn(l, i);
            spawned = age;
            return false;
        }
        if (launch < 0) {
            if (age - spawned > 120) throw failure("TAOV flight controller unavailable");
            for (int i = 0; i < 2; i++) {
                Object hull = VsPhysics.loadedShipById(l, ships[i]);
                if (hull == null || !NAMES[i].equalsIgnoreCase(AiInfoName.of(hull))
                        || TaovAirFlightBridge.flightFacing(l, hull) == null || GaDriver.refusal(l, hull, ships[i]) != null)
                    return false;
            }
            for (int i = 0; i < 2; i++) launch(l, i);
            launch = age;
            return false;
        }
        GaPilot lead = GaDriver.pilot(ships[0]), wing = GaDriver.pilot(ships[1]);
        if (lead != pilots[0] || wing != pilots[1]) throw failure("pilot identity lost");
        if (lead.last == null || wing.last == null) return false;
        boolean paired = lead.leaderId() == ships[0] && wing.leaderId() == ships[0]
                && lead.flight.mixedStrike && lead.formationSize() == 2 && wing.formationRank() == 1;
        if (paired && formed < 0) {
            formed = age;
            RadarAddonMod.LOGGER.info("[WingCheck] FORM leader={} wing={} age={} spacing={}", ships[0], ships[1],
                    age, lead.last.pos.sub(wing.last.pos).len());
        }
        if (formed >= 0 && !paired) throw failure("flight dissolved");
        if ((age - launch) % 50 == 0) {
            for (GaPilot p : pilots) {
                RadarAddonMod.LOGGER.info("[WingCheck] age={} leader={} ship={} pass={} mode={} agl={} z={} target={} steering={} gun={} bomb={}",
                        age, p.leaderId(), p.shipId, p.leaderPass(), p.mode(), p.last.agl, p.last.pos.z,
                        p.target == null ? "-" : p.target.label(), p.steering, p.gunRounds(), p.bombShots());
            }
        }
        long gun = wing.gunRounds() - priorGun, bomb = lead.bombShots() - priorBomb;
        priorGun = wing.gunRounds();
        priorBomb = lead.bombShots();
        if (gun > 0 || bomb > 0) {
            if (!paired || !lead.steering || !wing.steering) throw failure("unpaired or unpiloted fire");
            if (bomb > 0) receipt(lead, "BOMB", bomb, age);
            if (gun > 0) receipt(wing, "GUN", gun, age);
        }
        if (rounds == 0 || drops == 0 || lead.mode() != GaMode.EGRESS || wing.mode() != GaMode.EGRESS) return false;
        RadarAddonMod.LOGGER.info("[WingCheck] PASS age={} leader={} wing={} pass={} formed={} gunRounds={} bombShots={} egress=2",
                age, ships[0], ships[1], shotPass, formed, rounds, drops);
        return true;
    }

    private static void receipt(GaPilot p, String kind, long count, int age) {
        int pass = p.leaderPass();
        if (pass < 0 || p.target == null || p.target.point) throw failure("no active attack pass or real target");
        if (pass != shotPass) {
            shotPass = pass;
            strike = p.target;
            rounds = drops = 0;
        }
        if (!strike.same(p.target)) throw failure("target changed during pass");
        if (p == pilots[0]) drops += count;
        else rounds += count;
        RadarAddonMod.LOGGER.info("[WingCheck] SPAWN age={} leader={} pass={} ship={} weapon={} count={} target={} agl={}",
                age, p.leaderId(), pass, p.shipId, kind, count, p.target.label(), p.last.agl);
    }

    private static long spawn(ServerLevel level, int i) {
        var template = CampaignBodies.find("default:" + NAMES[i]);
        if (template == null || !TaovAiBridge.isSchematicLoaded(template.namespace + "-" + template.name)
                || !TaovAiBridge.ensurePoolSlot(level)) throw failure("missing template/pool for " + NAMES[i]);
        var board = AIVehicleBlackboard.getDefault();
        board.namespace = template.namespace;
        board.name = template.name;
        board.type = template.vehicleType;
        board.profession = template.profession;
        board.strength = template.strengthReference;
        board.team = "wingcheck";
        board.isFriendly = false;
        board.maxTime = -1;
        board.isInBattle = false;
        board.dropLoots = false;
        board.generateDistance = 4000;
        board.targetingType = AITargetingTypes.NORMAL;
        AISpawnResult result;
        TaovBuildScope.enter(level);
        try { result = TaovAISpawningUtils.spawnVehicleFromUnit(template, starts[i], level, board); }
        finally { TaovBuildScope.exit(level); }
        if (result == null || result.status != AISpawnResult.Status.SUCCESS || result.id <= 0)
            throw failure("failed to spawn " + NAMES[i]);
        RadarAddonMod.LOGGER.info("[WingCheck] hull={} blueprint={} start={}", result.id, NAMES[i], starts[i]);
        return result.id;
    }

    private static void launch(ServerLevel l, int i) {
        long ship = ships[i];
        Object hull = VsPhysics.loadedShipById(l, ship);
        Vec3 nose = TaovAirFlightBridge.flightFacing(l, hull);
        if (nose == null || nose.horizontalDistanceSqr() < .5) throw failure("invalid nose " + ship);
        Quaterniond heading = new Quaterniond().rotationY(-Math.atan2(nose.x, nose.z));
        if (VsPhysics.isStaticNow(hull)) VsPhysics.setStatic(hull, false);
        // Initial airborne conditions only. TAOV's flight controller owns every subsequent physics tick.
        if (!VS2ShipOps.teleportKinematic(l, hull, starts[i], heading, new Vec3(0, 0, 55)))
            throw failure("launch rejected for " + ship);
        String refusal = GaDriver.start(l, ship);
        pilots[i] = GaDriver.pilot(ship);
        if (refusal != null || pilots[i] == null || pilots[i].loadout() != (i == 0 ? GaRoster.BOMB : GaRoster.POD))
            throw failure("pilot/loadout rejected " + ship + " " + refusal);
    }

    private static void release(ServerLevel l) {
        for (int i = 0; i < 2; i++) if (added[i]) {
            ChunkPos c = new ChunkPos(BlockPos.containing(starts[i]));
            l.setChunkForced(c.x, c.z, false);
            added[i] = false;
        }
    }

    private static IllegalStateException failure(String cause) {
        return new IllegalStateException("[WingCheck] " + cause + " leader=" + ships[0] + " wing=" + ships[1]
                + " formed=" + formed + " pass=" + shotPass + " rounds=" + rounds + " drops=" + drops);
    }
}
