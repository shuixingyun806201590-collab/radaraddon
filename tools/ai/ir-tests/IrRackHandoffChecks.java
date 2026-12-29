import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.aam.IrLaunchCueService;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.List;

/** Production packet -> scene -> capture; retired diagnostics are not on this compilation classpath. */
public final class IrRackHandoffChecks {
    static final ServerLevel world = new ServerLevel();
    static final ServerPlayer pilot = new ServerPlayer(world);
    static int checks, seq;

    static void check(boolean okay, String message) {
        checks++;
        if (!okay) throw new AssertionError(message);
    }

    static HandoffAckPacket request(ServerPlayer player) {
        var ctx = new NetworkEvent.Context(player);
        int before = RadarAddonNetwork.sends;
        int sentSeq = ++seq;
        SetHudCuesPacket.handle(new SetHudCuesPacket(BlockPos.ZERO, List.of(), true,
                BlockPos.ZERO, 0, 0, sentSeq, 81, 2), () -> ctx);
        check(ctx.handled && RadarAddonNetwork.sends == before + 1, "each request gets one handled ack");
        HandoffAckPacket ack = RadarAddonNetwork.last;
        check(ack.seq() == sentSeq && ack.session() == 81, "request sequence and session preserved");
        check(player.chat.isEmpty(), "gameplay sends no temporary probe chat");
        return ack;
    }

    static HandoffAckPacket fresh(long tick) {
        IrRackSeeker.clear();
        IrSceneShips.clear();
        world.tick = tick;
        return request(pilot);
    }

    static HandoffAckPacket capture(long tick) {
        HandoffAckPacket first = fresh(tick);
        check(!first.captured(), "first observation remains warmup");
        world.tick += 2;
        return request(pilot);
    }

    static void gameplayBoundaries(VsPhysics.Hull target, VsPhysics.Hull own) {
        com.yourname.radaraddon.guidance.aam.IrHeatIndex.heat = 0;
        var wing = new VsPhysics.Hull(8, world.dimension());
        var friend = new VsPhysics.Hull(100, world.dimension());
        wing.position = new Vec3(0,250,10);
        friend.position = new Vec3(0,250,60);
        target.position = new Vec3(0,250,1000);
        VsPhysics.members = List.of(own, wing, friend, target);
        var ack = capture(1000);
        check(ack.captured() && ack.ship() == 42, "1000m target wins over own parts and friendly hull");
        var decision = IrLaunchCueService.evaluate(world, pilot, BlockPos.ZERO, BlockPos.ZERO,
                0, 0, true, true, (byte)13);
        check(decision.captured() && decision.targetId == 42 && decision.irCue != null,
                "capture still hands a real heat cue to launch");

        VsPhysics.members = List.of(own, wing, target);
        target.position = new Vec3(0,250,1001);
        check(!capture(1040).captured(), "1001m target is outside rack range");
        double radians = Math.toRadians(23);
        target.position = new Vec3(800*Math.sin(radians),250,800*Math.cos(radians));
        check(capture(1080).captured(), "23 degree target remains inside capture circle");
        radians = Math.toRadians(24.1);
        target.position = new Vec3(800*Math.sin(radians),250,800*Math.cos(radians));
        check(!capture(1120).captured(), "centre outside capture circle remains rejected");

        target.position = new Vec3(0,250,120);
        NetworkGuards.near = false;
        int scans = VsPhysics.loadedReads;
        ack = fresh(1160);
        check(!ack.captured() && ack.detail().contains("seat-far"), "denied request still gets normal HUD reason");
        check(VsPhysics.loadedReads == scans, "denied request does not scan the world");
        NetworkGuards.near = true;
        SensorScanOps.clear = false;
        check(!capture(1200).captured(), "occluded target remains rejected");
        SensorScanOps.clear = true;
        target.loaded = false;
        check(!capture(1240).captured(), "unloaded target is not captured");
        target.loaded = true;
        check(capture(1280).captured(), "loaded target can be captured again");
    }

    static void reportedAircraft(VsPhysics.Hull target, VsPhysics.Hull own) {
        double[][] observations = {
                {186,10.27},{236,7.98},{99,25.93},{821,30.47},{801,8.51},{773,.37},
                {739,1.94},{704,5.61},{666,7.72},{627,7.81},{584,5.82},{540,5.37},{495,5.58}
        };
        VsPhysics.members = List.of(own, target);
        TaovAllyIff.types.put(42L, "taov_core:ship");
        TaovAllyIff.flightControllers.add(42L);
        long tick = 2000;
        for (double[] observation : observations) {
            double radians = Math.toRadians(observation[1]);
            target.position = new Vec3(observation[0]*Math.sin(radians), 250,
                    observation[0]*Math.cos(radians));
            var ack = capture(tick);
            boolean inCone = observation[1] <= 24;
            check(inCone ? ack.captured() && ack.ship() == 42 : !ack.captured(),
                    "aircraft classification respects the first-tier cone at " + observation[1]);
            tick += 40;
        }
        TaovAllyIff.flightControllers.clear();
        target.position = new Vec3(0,250,186);
        check(!capture(tick).captured(), "surface type without flight controller is still rejected");
        TaovAllyIff.types.put(42L,"taov_core:bomber");
        check(capture(tick+40).captured(), "bomber classification retained");
        TaovAllyIff.types.clear();
        target.position = new Vec3(0,65,186);
        check(!capture(tick+80).captured(), "ground hull remains rejected");
    }

    public static void main(String[] args) {
        var own = new VsPhysics.Hull(7, world.dimension());
        var target = new VsPhysics.Hull(42, world.dimension());
        RackVsLaunch.origin = own.position = new Vec3(0,250,0);
        target.position = new Vec3(0,250,120);
        VsPhysics.members = List.of(own,target);
        // Normal pilots do not need the removed administrator-only probe permission.
        pilot.op = false;
        check(capture(100).captured(), "normal pilot captures without a probe command");
        check(ExtNetwork.sends > 0, "seeker circle and growl HUD packets still sent");
        gameplayBoundaries(target,own);
        reportedAircraft(target,own);
        System.out.println("IR cockpit handoff without temporary probes: " + checks + " checks passed");
    }
}
