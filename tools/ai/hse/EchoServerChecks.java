import com.sun.management.ThreadMXBean;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munition.runtime.net.MunitionNetwork;
import com.yourname.radaraddon.weaponecho.WeaponEchoServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import java.lang.management.ManagementFactory;

public class EchoServerChecks {
    static final ServerLevel world = new ServerLevel();
    static final TickEvent.LevelTickEvent event = new TickEvent.LevelTickEvent();
    static final ThreadMXBean alloc = (ThreadMXBean)ManagementFactory.getThreadMXBean();
    static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    static void ticks(int count) {
        for (int i = 0; i < count; i++) {
            world.now++;
            WeaponEchoServer.tick(event);
        }
    }
    static void idle(String name) {
        ticks(12000);
        long thread = Thread.currentThread().getId();
        long start = System.nanoTime();
        long before = alloc.getThreadAllocatedBytes(thread);
        ticks(8000);
        long bytes = alloc.getThreadAllocatedBytes(thread) - before;
        long elapsed = System.nanoTime() - start;
        System.out.printf("%s: %d bytes / 8000 ticks, %.3f us/tick%n",name,bytes,elapsed/8000000.0);
        check(bytes == 0, name + " allocated");
    }
    public static void main(String[] args) {
        event.level = world;
        alloc.setThreadAllocatedMemoryEnabled(true);
        for (int i = 0; i < 4; i++) {
            var p = new ServerPlayer();
            p.world = world;
            world.players.add(p);
        }
        idle("empty");
        Projectile[] missiles = new Projectile[200];
        for (int i = 0; i < missiles.length; i++) {
            var e = missiles[i] = new Projectile();
            e.world = world;
            e.p = new Vec3(100 + i,0,0);
            var join = new EntityJoinLevelEvent();
            join.e = e;
            WeaponEchoServer.join(join);
            for (var p : world.players) {
                var start = new PlayerEvent.StartTracking();
                start.player = p;
                start.target = e;
                WeaponEchoServer.start(start);
            }
        }
        idle("200 native / 4 players");
        check(MunitionNetwork.packets == 0 && MunitionKinematics.samples == 0, "native sampling or packet");
        check(MunitionNetwork.nativePackets == 0, "stationary native entities produced motion traffic");
        for (var e : missiles) e.p = new Vec3(e.p.x+1,e.p.y,e.p.z);
        ticks(2);
        var motion = MunitionNetwork.nativeBatch;
        check(MunitionNetwork.nativePackets == 4 && motion.tick() == world.now && motion.rows().size() == 64,
                "one bounded motion batch per observer at the same server tick");
        for (int i=0;i<64;i++) {
            var row = motion.rows().get(i);
            check(row.uuid().equals(missiles[i].uuid) && row.entityId() == missiles[i].getId()
                    && row.x() == 101+i, "nearest tracked incarnation and its actual position");
        }
        check(MunitionKinematics.samples == 64, "native samples shared across players");
        ticks(2);
        check(MunitionNetwork.nativePackets == 8 && motion.tick() == world.now-2, "last sample on coming to rest");
        ticks(2);
        check(MunitionNetwork.nativePackets == 8 && MunitionNetwork.packets == 0, "no phantom echo or stationary retransmit");
        MunitionKinematics.samples = 0;
        for (var p : world.players) for (var e : missiles) {
            var stop = new PlayerEvent.StopTracking();
            stop.player = p;
            stop.target = e;
            WeaponEchoServer.stop(stop);
        }
        ticks(1);
        var batch = MunitionNetwork.last;
        check(MunitionNetwork.packets == 4 && batch.tick() == world.now && batch.rows().size() == 64, "same-tick bounded handoff");
        check(MunitionKinematics.samples == 64, "duplicate or dropped-entity sampling");
        for (int i=0; i<64; i++) check(batch.rows().get(i).id().equals(missiles[i].getUUID()), "nearest ordering");
        for (var e : missiles) e.p = new Vec3(10000,0,0);
        ticks(1);
        check(MunitionNetwork.last.removed().size()==64 && MunitionNetwork.last.rows().isEmpty(), "stale rows");
        idle("200 outside interest / 4 players");
        check(MunitionKinematics.samples == 64 && MunitionNetwork.packets == 8, "outside interest sampling");
    }
}

