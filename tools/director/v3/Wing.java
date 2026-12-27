package field92probe;

import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaPilot;
import com.yourname.radaraddon.ai.tac.GaRoster;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovBuildScope;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import org.joml.Quaterniond;

/** Disposable stage controller. The only flight controls here are the initial airborne conditions. */
final class Wing {
    private static final String[] BLUEPRINT = {"jh17-bomb", "jh17"};
    private static final TicketType<ChunkPos> START = TicketType.create("field92probe_wing",
            Comparator.comparingLong(ChunkPos::toLong), 100);
    private static Wing active;
    private final ServerLevel level;
    private final long[] ids = new long[2];
    private final GaPilot[] pilots = new GaPilot[2];
    private final Vec3[] starts;
    private final ChunkPos[] tickets = new ChunkPos[2];
    private final WingAmmo ammo;
    private final WingPass pass = new WingPass();
    private int spawned = -1, launched = -1;
    // Native render dependencies only. The aircraft transform and weapons come from the approved flight.
    static void rebuild(ServerLevel l,BlockPos center) {
        Wing w=new Wing(l,center);
        for(int i=0;i<2;i++){
            var at=Vec3.atCenterOf(center).add(-26+52*i,96,0);
            long id=w.spawn(BLUEPRINT[i],at);
            var body=com.verr1.taov.unstable.AIServer.MANAGER.getShipOf(id).orElse(null);
            if(id!=10+i||body==null||!VsPhysics.setStatic(body,true))throw new IllegalStateException("wrong VS mount platform "+id);
        }
    }

    private Wing(ServerLevel level, BlockPos center) {
        this.level = level;
        Vec3 origin = Vec3.atBottomCenterOf(center);
        // Rotate the paired approach through 180 degrees, including the wingman's lateral offset.
        starts = new Vec3[]{origin.add(0, 220, 1750), origin.add(-30, 235, 1870)};
        ammo = new WingAmmo(level, ids);
    }

    static boolean tick(ServerLevel l, ServerPlayer p, int age, BlockPos center, int rec) {
        if (!l.getServer().isSameThread() || p.serverLevel() != l)
            throw new IllegalStateException("wing requires the recording server and dimension");
        if (active == null) {
            if (age != 0) throw new IllegalStateException("missing wing start");
            active = new Wing(l, center);
        }
        try {
            if (l != active.level) throw new IllegalStateException("wing level changed");
            return active.advance(age, rec);
        } catch (RuntimeException | Error failure) {
            close(l);
            throw failure;
        }
    }

    private boolean advance(int age, int rec) {
        if (age == 0) {
            MinecraftForge.EVENT_BUS.register(ammo);
            V3.note("WING_START age=0 rec=" + rec + " lead=" + starts[0] + " wing=" + starts[1] + " team=gv_ground");
            for (int i = 0; i < 2; i++) tickets[i] = new ChunkPos(BlockPos.containing(starts[i]));
        }
        if (age % 40 == 0) for (ChunkPos c : tickets) if (c != null)
            level.getChunkSource().addRegionTicket(START, c, 2, c, true);
        if (spawned < 0) {
            if (age > 180) throw new IllegalStateException("air start chunks unavailable");
            if (age < 10) return false;
            for (Vec3 at : starts) if (!level.isPositionEntityTicking(BlockPos.containing(at))) return false;
            for (int i = 0; i < 2; i++) ids[i] = spawn(BLUEPRINT[i], starts[i]);
            spawned = age;
            return false;
        }
        if (launched < 0) {
            if (age - spawned > 120) throw new IllegalStateException("TAOV aircraft not ready");
            for (int i = 0; i < 2; i++) {
                Object hull = VsPhysics.loadedShipById(level, ids[i]);
                if (hull == null || !BLUEPRINT[i].equalsIgnoreCase(AiInfoName.of(hull))
                        || TaovAirFlightBridge.flightFacing(level, hull) == null
                        || GaDriver.refusal(level, hull, ids[i]) != null) return false;
            }
            for (int i = 0; i < 2; i++) launch(i);
            launched = age;
            V3.note("WING_LAUNCH age=" + age + " rec=" + rec + " leader=" + ids[0] + " wing=" + ids[1]);
            return false;
        }
        // AiFarKeep handles the moving aircraft. Release both temporary launch sites.
        if (age - launched == 20) releaseSites();
        return pass.observe(level, ids, pilots, ammo, rec);
    }

    private long spawn(String name, Vec3 at) {
        var template = CampaignBodies.find("default:" + name);
        if (template == null || !TaovAiBridge.isSchematicLoaded(template.namespace + "-" + template.name)
                || !TaovAiBridge.ensurePoolSlot(level)) throw new IllegalStateException("missing TAOV unit/pool " + name);
        var board = AIVehicleBlackboard.getDefault();
        board.namespace = template.namespace;
        board.name = template.name;
        board.type = template.vehicleType;
        board.profession = template.profession;
        board.strength = template.strengthReference;
        board.team = "gv_ground"; // GroundTaovSpawn's opposing armor.
        board.isFriendly = false;
        board.isInBattle = false;
        board.maxTime = -1;
        board.dropLoots = false;
        board.generateDistance = 4000;
        board.targetingType = AITargetingTypes.NORMAL;
        AISpawnResult result;
        TaovBuildScope.enter(level);
        try { result = TaovAISpawningUtils.spawnVehicleFromUnit(template, at, level, board); }
        finally { TaovBuildScope.exit(level); }
        if (result == null || result.status != AISpawnResult.Status.SUCCESS || result.id <= 0)
            throw new IllegalStateException("cannot spawn TAOV aircraft " + name);
        V3.note("WING_HULL ship=" + result.id + " blueprint=default:" + name + " start=" + at);
        return result.id;
    }

    private void launch(int i) {
        long id = ids[i];
        Object ship = VsPhysics.loadedShipById(level, id);
        Vec3 nose = TaovAirFlightBridge.flightFacing(level, ship);
        if (nose == null || nose.horizontalDistanceSqr() < .5) throw new IllegalStateException("invalid aircraft nose " + id);
        Quaterniond heading = new Quaterniond().rotationY(Math.PI - Math.atan2(nose.x, nose.z));
        if (VsPhysics.isStaticNow(ship)) VsPhysics.setStatic(ship, false);
        if (!VS2ShipOps.teleportKinematic(level, ship, starts[i], heading, new Vec3(0, 0, -55)))
            throw new IllegalStateException("initial aircraft placement failed " + id);
        String refusal = GaDriver.start(level, id);
        pilots[i] = GaDriver.pilot(id);
        if (refusal != null || pilots[i] == null || pilots[i].loadout() != (i == 0 ? GaRoster.BOMB : GaRoster.POD))
            throw new IllegalStateException("strike pilot unavailable " + id + " " + refusal);
    }

    private void releaseSites() {
        for (int i = 0; i < tickets.length; i++) {
            ChunkPos c = tickets[i];
            if (c == null) continue;
            level.getChunkSource().removeRegionTicket(START, c, 2, c, true);
            tickets[i] = null;
        }
    }

    static void close(ServerLevel l) {
        Wing w = active;
        if (w == null) return;
        active = null;
        try { w.releaseSites(); }
        finally { MinecraftForge.EVENT_BUS.unregister(w.ammo); }
    }
}
