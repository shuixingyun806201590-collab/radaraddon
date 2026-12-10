package com.yourname.radaraddon.dh;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerStoppedEvent;

/** Actual service + optional adapter lifecycle; MC/Forge and DH implementations are fixtures. */
public final class FastServerRestartCheck {
    public static void main(String[] args) throws Exception {
        boolean poison = args.length > 0 && args[0].equals("poison");
        DhPoiServer.onStopped(new ServerStoppedEvent());
        ((ForgeConfigSpec.BooleanValue) field(DhConfig.class, "POI").get(null)).set(true);
        field(DhPoiDhAccess.class, "absent").set(null, false);
        ServerLevel oldLevel = new ServerLevel("old-save");
        ServerLevel newLevel = new ServerLevel("new-save");
        installOfficialApi(newLevel);
        FastServerRestartBridge bridge = new FastServerRestartBridge();
        AtomicLong clock = new AtomicLong();
        DhPoiDhAccess old = new DhPoiDhAccess(bridge, clock::get, 16, 10, 100, 0);
        field(DhPoiDhAccess.class, "instance").set(null, old);
        ThreadPoolExecutor executor = (ThreadPoolExecutor) field(DhPoiDhAccess.class, "executor").get(old);
        try {
            DhPoiServer.demand(new ServerPlayer(oldLevel), true, 8192);
            await(() -> DhPoiServer.available(oldLevel), "old world discovery");
            DhPoiPublishHandle handle = old.publish(oldLevel, new LevelChunk(oldLevel, 0, 0));
            await(() -> bridge.entered.getCount() == 0, "foreign operation starts");
            if (poison) {
                clock.set(11);
                if (old.poll(handle) != DhPoiPublishState.TIMED_OUT)
                    throw new AssertionError("fixture failed to drive actual adapter timeout");
            }
            DhPoiServer.onStopped(new ServerStoppedEvent());
            if (executor.isTerminated()) throw new AssertionError("fixture worker finished too early");
            ServerPlayer newPlayer = new ServerPlayer(newLevel);
            DhPoiServer.demand(newPlayer, true, 8192);
            if (DhPoiServer.available(newLevel)) throw new AssertionError("new save opened before old worker exited");
            if (field(DhPoiServer.class, "access").get(null) != old)
                throw new AssertionError("pending singleton was not actually selected by the service");
            bridge.release.countDown();
            await(executor::isTerminated, "old foreign operation returns normally after cancellation");
            if (poison) {
                if (DhPoiDhAccess.optional().orElseThrow() != old || DhPoiServer.available(newLevel))
                    throw new AssertionError("poisoned worker was replaced after reconnect");
                System.out.println("PASS poisoned=true terminated=true optionalReturnsOld=true newWorldAvailable=false");
                return;
            }
            for (int i = 0; i < 3; i++) DhPoiServer.available(newLevel);
            DhPoiDhAccess replacement = DhPoiDhAccess.optional().orElseThrow();
            if (replacement == old) throw new AssertionError("normal terminated adapter cannot be replaced");
            await(() -> replacement.ready(newLevel), "real reflective bridge discovers new world wrapper");
            DhPoiServer.demand(newPlayer, true, 8192);
            boolean available = DhPoiServer.available(newLevel);
            boolean cachedOld = field(DhPoiServer.class, "access").get(null) == old;
            System.out.println("normalClose=true oldWorkerTerminated=" + executor.isTerminated()
                    + " poisoned=" + field(DhPoiDhAccess.class, "poisoned").get(old)
                    + " factoryReplacementReady=" + replacement.ready(newLevel)
                    + " serviceCachesClosedOld=" + cachedOld + " newWorldAvailable=" + available);
            if (!available) throw new AssertionError("service permanently cached a normally closed adapter across server restart");
            System.out.println("PASS normal server restart resumes only after old worker termination");
        } finally {
            bridge.release.countDown();
            DhPoiServer.onStopped(new ServerStoppedEvent());
            DhPoiDhAccess singleton = (DhPoiDhAccess) field(DhPoiDhAccess.class, "instance").get(null);
            if (singleton != null) singleton.close();
            field(DhPoiDhAccess.class, "instance").set(null, null);
        }
    }

    /** Real official API interfaces/signatures; controlled proxy behavior, no DH storage/rendering. */
    private static void installOfficialApi(ServerLevel newLevel) throws Exception {
        ClassLoader loader = FastServerRestartCheck.class.getClassLoader();
        String api = "com.seibel.distanthorizons.api.";
        Class<?> delayed = Class.forName(api + "DhApi$Delayed", true, loader);
        Class<?> worldType = Class.forName(api + "interfaces.world.IDhApiWorldProxy", true, loader);
        Class<?> levelType = Class.forName(api + "interfaces.world.IDhApiLevelWrapper", true, loader);
        Class<?> repoType = Class.forName(api + "interfaces.data.IDhApiTerrainDataRepo", true, loader);
        Object wrapper = Proxy.newProxyInstance(loader, new Class<?>[] {levelType},
                (proxy, method, values) -> method.getName().equals("getWrappedMcObject") ? newLevel : null);
        Object world = Proxy.newProxyInstance(loader, new Class<?>[] {worldType}, (proxy, method, values) -> switch (method.getName()) {
            case "worldLoaded" -> true;
            case "getReadOnly" -> false;
            case "getAllLoadedLevelWrappers" -> List.of(wrapper);
            default -> null;
        });
        Object repo = Proxy.newProxyInstance(loader, new Class<?>[] {repoType}, (proxy, method, values) -> null);
        delayed.getField("worldProxy").set(null, world);
        delayed.getField("terrainRepo").set(null, repo);
    }
    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static void await(BooleanSupplier condition, String reason) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) throw new AssertionError("Timed out: " + reason);
            Thread.sleep(1);
        }
    }
}

final class FastServerRestartBridge implements DhPoiDhBridge {
    final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    @Override public DhPoiDhContext select(ServerLevel level) { return new DhPoiDhContext(this, this, level); }
    @Override public DhPoiDhReply publish(DhPoiDhContext context, ServerLevel level, LevelChunk chunk) {
        entered.countDown();
        for (;;) {
            try { release.await(); break; } catch (InterruptedException ignored) { /* finite foreign return controlled below */ }
        }
        return new DhPoiDhReply(true, "accepted, visibility unconfirmed");
    }
}
