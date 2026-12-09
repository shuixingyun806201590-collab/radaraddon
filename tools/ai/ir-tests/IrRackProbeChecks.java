import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.radar.IrRackProbe;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.List;

public final class IrRackProbeChecks {
    static final ServerLevel world = new ServerLevel();
    static final ServerPlayer pilot = new ServerPlayer(world);
    static final CommandSourceStack command = new CommandSourceStack(pilot);
    static int checks, seq;

    static void check(boolean okay, String message) {
        checks++;
        if (!okay) throw new AssertionError(message);
    }
    static void start(long target) throws Exception {
        pilot.chat.clear();
        IrRackProbe.start(command, target);
    }
    static void request(ServerPlayer player) {
        var ctx = new NetworkEvent.Context(player);
        SetHudCuesPacket.handle(new SetHudCuesPacket(BlockPos.ZERO, List.of(), true, BlockPos.ZERO, 0, 0, ++seq, 81, 2), () -> ctx);
        check(IrProbeSample.current() == null, "sample leaked from packet");
    }
    static String report(long tick) {
        world.tick = tick;
        IrRackProbe.tick();
        return RadarAddonMod.LOGGER.line;
    }
    static String sampleAt(long tick, long wanted) throws Exception {
        IrRackSeeker.clear();
        IrSceneShips.clear();
        world.tick = tick;
        start(wanted);
        request(pilot);
        return report(tick+20);
    }
    static void gameplayBoundaries(VsPhysics.Hull target, VsPhysics.Hull own) throws Exception {
        com.yourname.radaraddon.guidance.aam.IrHeatIndex.heat = 0;
        var wing = new VsPhysics.Hull(8, world.dimension());
        var friend = new VsPhysics.Hull(100, world.dimension());
        wing.position = new Vec3(0,250,10);
        friend.position = new Vec3(0,250,60);
        target.position = new Vec3(0,250,1200);
        VsPhysics.members = List.of(own, wing, friend, target);
        String far = sampleAt(1000,42);
        check(far.contains("#42 已进入捕获判定 1200m") && far.contains("回执=WARM")
                && far.contains("射程=1200.00") && far.contains("视在热/初捕阈值=0.21/0.10"), far);
        check(sampleAt(1040,8).contains("#8 本机附属结构"), "own substructure");
        check(sampleAt(1080,100).contains("#100 友方后备"), "friendly loses priority to eligible aircraft");
        VsPhysics.members = List.of(own, wing, target);
        target.position = new Vec3(0,250,1201);
        far = sampleAt(1120,42);
        check(far.contains("#42 超出射程 1201m") && far.contains("回执=NONE S0"), far);
        double radians = Math.toRadians(35);
        target.position = new Vec3(800*Math.sin(radians),250,800*Math.cos(radians));
        far = sampleAt(1160,42);
        check(far.contains("架轴目标角=35.00") && far.contains("扫描角=35.00/45.00") && far.contains("回执=WARM"), far);
        // The hull extent touches the search volume but the centre is past the capture circle.
        radians = Math.toRadians(45.1);
        target.position = new Vec3(800*Math.sin(radians),250,800*Math.cos(radians));
        far = sampleAt(1200,42);
        check(far.contains("#42 超出挂架捕获圈") && far.contains("架轴目标角=45.10"), far);
        // On the client only the compact report is shown; the server log retains both angles and thresholds.
        check(pilot.chat.get(pilot.chat.size()-1).contains("超出挂架捕获圈") && !pilot.chat.get(pilot.chat.size()-1).contains("视在热"), far);
        start(0);
        pilot.world = new ServerLevel();
        IrRackProbe.tick();
        pilot.world = world;
        world.tick += 21; IrRackProbe.tick();
        check(pilot.chat.size() == 1, "changing dimension clears the probe");
    }

    static void reportedAircraft(VsPhysics.Hull target, VsPhysics.Hull own) throws Exception {
        // These distance/angle pairs came from the pilot's 2026-12-09 server trace.
        // TAOV 0.7.21 /cai spawn defaults even an ai_flight aircraft's blackboard to "ship".
        double[][] observations = {
                {186,10.27},{236,7.98},{99,25.93},{821,30.47},{801,8.51},{773,.37},
                {739,1.94},{704,5.61},{666,7.72},{627,7.81},{584,5.82},{540,5.37},{495,5.58}
        };
        VsPhysics.members = List.of(own, target);
        TaovAllyIff.types.put(42L, "taov_core:ship");
        TaovAllyIff.flightControllers.add(42L);
        long tick = 2000;
        for (double[] observation : observations) {
            IrRackSeeker.clear();
            IrSceneShips.clear();
            world.tick = tick;
            double radians = Math.toRadians(observation[1]);
            target.position = new Vec3(observation[0]*Math.sin(radians), 250,
                    observation[0]*Math.cos(radians));
            start(42);
            request(pilot);
            world.tick += 2;
            request(pilot);
            check(RadarAddonNetwork.last.captured(), "default-ship aircraft captures at " + observation[0]);
            String line = report(tick+20);
            check(line.contains("回执=WARM") && line.contains("分类来源=TAOV飞行控制器")
                    && line.contains("TAOV类型=taov_core:ship"), line);
            tick += 40;
        }
        TaovAllyIff.flightControllers.clear();
        target.position = new Vec3(0,250,186);
        String line = sampleAt(tick,42);
        check(line.contains("空中分类未通过") && line.contains("分类来源=TAOV类型")
                && line.contains("回执=NONE S0"), "surface type without flight controller: " + line);
        check(pilot.chat.get(pilot.chat.size()-1).contains("（TAOV类型）"), "reason reaches cockpit");
        TaovAllyIff.types.put(42L,"taov_core:bomber");
        line = sampleAt(tick+40,42);
        check(line.contains("回执=WARM") && line.contains("TAOV类型=taov_core:bomber"), line);
        TaovAllyIff.types.clear();
        target.position = new Vec3(0,65,186);
        line = sampleAt(tick+80,42);
        check(line.contains("空中分类未通过") && line.contains("船底/地表=61.00/63.00")
                && line.contains("净空=-2.00") && line.contains("地形已加载=true"), line);
    }

    public static void main(String[] args) throws Exception {
        var own = new VsPhysics.Hull(7, world.dimension());
        var target = new VsPhysics.Hull(42, world.dimension());
        var other = new VsPhysics.Hull(20, world.dimension());
        RackVsLaunch.origin = own.position = new Vec3(0, 250, 0);
        target.position = new Vec3(0, 250, 120);
        other.position = new Vec3(80, 250, 110);
        VsPhysics.members = List.of(own, other, target);
        world.tick = 100;
        pilot.op = false;
        check(IrRackProbe.start(command, 0) == 0, "operator permission");
        pilot.op = true;
        start(0);
        request(new ServerPlayer(world));
        check(report(120).contains("没有收到"), "only operator's own rack requests count");
        world.tick = 121;
        request(pilot);
        String reply = RadarAddonNetwork.last.detail();
        world.tick = 123;
        request(pilot);
        check(pilot.chat.size() == 2, "no per-request messages");
        String first = report(140);
        check(first.contains("请求=2") && first.contains("型=13") && first.contains("会话/序=81/2"), first);
        check(first.contains("#42 已进入捕获判定") && first.contains("回执="+reply), first);
        check(pilot.chat.get(pilot.chat.size()-1).contains("#42 120m") && !pilot.chat.get(pilot.chat.size()-1).contains("会话"), "compact pilot report");
        check(first.contains("架/机夹角=0.00") && first.contains("架轴目标角=0.00"), first);

        start(42);
        NetworkGuards.near = false;
        request(pilot);
        check(report(160).contains("回执=DENY seat-far"), "denial before scene scan");
        NetworkGuards.near = true;
        target.position = new Vec3(0, 250, 20000);
        request(pilot);
        String far = report(180);
        check(far.contains("#42 超出射程") && far.contains("20000m"), far);
        target.position = new Vec3(0, 250, -120);
        request(pilot);
        check(report(200).contains("#42 扫描圈外"), "outside actual acquisition axis");
        target.position = new Vec3(0, 250, 120);
        SensorScanOps.clear = false;
        request(pilot);
        check(report(220).contains("#42 视线被遮挡"), "blocked by real visibility result");
        SensorScanOps.clear = true;
        target.loaded = false;
        request(pilot);
        check(report(240).contains("#42 未在本次已加载船表"), "missing VS identity");
        target.loaded = true;
        world.tick = 259;
        request(pilot);
        report(260);
        // Outside TRACE's report callback, warm up the real rack on this tick, then start
        // TRACE with a cached first packet. The next real sample must still get recorded.
        request(pilot);
        start(42);
        request(pilot);
        world.tick = 262;
        request(pilot);
        String fresh = report(280);
        check(fresh.contains("#42 已进入捕获判定") && !fresh.contains("复用="), fresh);
        check(IrRackProbe.stop(command) == 1, "manual stop");
        int count = pilot.chat.size();
        request(pilot);
        world.tick = 301; IrRackProbe.tick();
        check(pilot.chat.size() == count, "stopped probe is silent");
        start(0);
        for (int i = 0; i < 400; i++) { world.tick++; IrRackProbe.tick(); }
        check(pilot.chat.size() == 22 && pilot.chat.get(21).contains("已结束"), "automatic expiry and 20 reports");
        start(0);
        IrRackProbe.logout(pilot.getUUID());
        world.tick += 21; IrRackProbe.tick();
        check(pilot.chat.size() == 1, "logout clears probe");
        gameplayBoundaries(target, own);
        reportedAircraft(target, own);
        System.out.println("IR cockpit probe: " + checks + " checks passed");
    }
}
