import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.campaign.CampaignGuardAps;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Full production campaign helper and unit; native server thread guard, declared ship/core observations. */
public final class CampaignReconcileChecks {
    private static int checks;
    private static void check(boolean yes, String text) { checks++; if (!yes) throw new AssertionError(text); }
    private static CampaignUnit unit(String model) {
        CampaignUnit u = new CampaignUnit(UUID.randomUUID(), 1, 0, 0, CampaignKind.T72, Vec3.ZERO);
        u.shipId = 7; u.representation = "LIVE"; u.blueprint = "radaraddon:" + model;
        CampaignSavedData.INSTANCE.unit = u; CampaignSavedData.INSTANCE.dirty = 0;
        GroundGuardCombat.observed = 4; GroundGuardCombat.caps = 0; return u;
    }
    private static void call(ServerLevel level, BreadApsBlockEntity launcher) { CampaignGuardAps.reconcile(level, 7, launcher); }
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); uf.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) uf.get(null);
        DedicatedServer server = (DedicatedServer) unsafe.allocateInstance(DedicatedServer.class);
        Field thread = MinecraftServer.class.getDeclaredField("serverThread"); thread.setAccessible(true); thread.set(server, Thread.currentThread());
        ServerLevel level = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        Field owner = ServerLevel.class.getDeclaredField("server"); owner.setAccessible(true); owner.set(level, server);
        BreadApsBlockEntity launcher = new BreadApsBlockEntity(); launcher.sealed = true;
        for (String model : new String[] {"n90m", "z90m"}) {
            CampaignUnit u = unit(model); GroundGuardCombat.observed = 3; call(level, launcher);
            check(u.guardApsRemaining == 3 && GroundGuardCombat.lastCap == 3, "first observation records actual remaining for " + model);
            check(CampaignSavedData.INSTANCE.dirty == 1, "initial persistence is dirtied once");
            call(level, launcher); check(CampaignSavedData.INSTANCE.dirty == 1, "same budget does not dirty per tick");
            GroundGuardCombat.observed = 4; call(level, launcher);
            check(u.guardApsRemaining == 3 && GroundGuardCombat.observed == 3, "fresh core cannot replenish saved vehicle");
            GroundGuardCombat.observed = 0; call(level, launcher);
            check(u.guardApsRemaining == 0 && GroundGuardCombat.lastCap == 0, "last round becomes persistent zero");
            u = CampaignUnit.load(u.save()); CampaignSavedData.INSTANCE.unit = u; GroundGuardCombat.observed = 4; call(level, launcher);
            check(u.guardApsRemaining == 0 && GroundGuardCombat.observed == 0, "same campaign identity remains spent after native NBT reload");
        }
        CampaignUnit u = unit("n90m"); GroundGuardCombat.observed = -1; call(level, launcher);
        check(u.guardApsRemaining == -1 && GroundGuardCombat.caps == 0, "uninitialized physical core is not an empty magazine");
        check(CampaignSavedData.INSTANCE.dirty == 0, "uninitialized read makes no persistent change");
        for (String reason : new String[] {"ordinary", "dead", "retired", "virtual", "missing", "unsealed", "fake", "offthread", "null", "badship"}) {
            u = unit("n90m"); launcher.sealed = true; VsPhysics.live = true; thread.set(server, Thread.currentThread());
            switch (reason) {
                case "ordinary" -> u.blueprint = "radaraddon:t72";
                case "dead" -> u.destroyed = true;
                case "retired" -> u.retired = true;
                case "virtual" -> u.representation = "VIRTUAL";
                case "missing" -> CampaignSavedData.INSTANCE.unit = null;
                case "unsealed" -> launcher.sealed = false;
                case "fake" -> VsPhysics.live = false;
                case "offthread" -> thread.set(server, new Thread());
                default -> { }
            }
            CampaignGuardAps.reconcile(reason.equals("null") ? null : level, reason.equals("badship") ? 0 : 7, launcher);
            check(u.guardApsRemaining == -1 && GroundGuardCombat.caps == 0, "rejected context cannot change budget: " + reason);
            check(CampaignSavedData.INSTANCE.dirty == 0, "rejected context remains clean: " + reason);
        }
        thread.set(server, Thread.currentThread()); VsPhysics.live = true; launcher.sealed = true;
        u = unit("n90m"); u.guardApsRemaining = 2; GroundGuardCombat.observed = 1; call(level, launcher);
        check(u.guardApsRemaining == 1 && GroundGuardCombat.lastCap == 1, "helper consumes aggregate core count, without per-launcher inventory assumptions");
        int reads = CampaignSavedData.reads; CampaignGuardAps.reconcile(level, 7, null);
        check(CampaignSavedData.reads == reads, "null launcher exits before consulting saved data");
        u = unit("n90m"); call(level, launcher); check(u.guardApsRemaining == 4, "first default core budget can be observed");
        GroundGuardCombat.observed = 2; CampaignGuardAps.reconcile(level, 7);
        check(u.guardApsRemaining == 2, "end-of-device-scan aggregate checkpoint closes the same-tick partial-magazine window");
        var capture = CampaignGuardAps.class.getDeclaredMethod("capture", ServerLevel.class, CampaignSavedData.class, CampaignUnit.class, long.class);
        capture.setAccessible(true); GroundGuardCombat.observed = 1;
        capture.invoke(null, level, CampaignSavedData.INSTANCE, u, 7L);
        check(u.guardApsRemaining == 1, "pre-virtualization checkpoint preserves the latest core budget");
        int dirty = CampaignSavedData.INSTANCE.dirty; GroundGuardCombat.observed = 4;
        capture.invoke(null, level, CampaignSavedData.INSTANCE, u, 7L);
        check(u.guardApsRemaining == 1 && CampaignSavedData.INSTANCE.dirty == dirty, "capture cannot refill or dirty an unchanged budget");
        GroundGuardCombat.observed = -1; capture.invoke(null, level, CampaignSavedData.INSTANCE, u, 7L);
        check(u.guardApsRemaining == 1, "missing controller at lost-hull checkpoint preserves last known count");
        u = unit("t72"); GroundGuardCombat.observed = 0; capture.invoke(null, level, CampaignSavedData.INSTANCE, u, 7L);
        check(u.guardApsRemaining == -1 && CampaignSavedData.INSTANCE.dirty == 0, "ordinary campaign tanks are unaffected by checkpoints");
        System.out.println("CampaignReconcileChecks: " + checks + " assertions PASS (native thread guard and NBT, explicit ship/core boundaries)");
    }
}
