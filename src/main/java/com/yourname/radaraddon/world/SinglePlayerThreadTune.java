package com.yourname.radaraddon.world;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * Single player: the integrated server's world generation, Java's collector and the render thread share one machine
 * (on a laptop one power budget). The user's 12-02 trace after stopping from 300 m/s: render-thread CPU share 91 %
 * fell to 68 % while new terrain was made. When a world starts this leaves the render thread room by itself:
 * C2ME's fixed worker pool (com.ishland.c2me.base.common.GlobalExecutors.executor, "C2ME worker #n", priority 4)
 * is cut to at most half the logical cores minus one, never above what C2ME chose; the render thread is raised one
 * step above normal. Resizing a ThreadPoolExecutor only changes how many tasks run at once, none is dropped. No other
 * mod's config is written; a dedicated server is untouched. Off with autoTuneSinglePlayerThreads=false.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SinglePlayerThreadTune {
    private static boolean done;
    private static volatile ThreadPoolExecutor generationPool;

    /** Read only, sampled four times a second while a local world is running. */
    public static boolean generationBusy() {
        ThreadPoolExecutor pool = generationPool;
        if (pool == null || pool.isShutdown()) return false;
        int workers = pool.getMaximumPoolSize();
        return workers > 0 && (pool.getQueue().size() >= workers
                || pool.getActiveCount() >= workers - workers / 4);
    }
    private SinglePlayerThreadTune() {}

    /** Workers C2ME may keep: half the logical cores minus one, at least two, never more than it had. */
    static int c2meWorkers(int logicalCores, int current) {
        return Math.max(Math.min(2, current), Math.min(current, logicalCores / 2 - 1));
    }

    @SubscribeEvent
    public static void aboutToStart(ServerAboutToStartEvent e) {
        if (done || !FMLEnvironment.dist.isClient() || !VsAheadConfig.autoTuneSinglePlayerThreads()) return;
        done = true;
        int cores = Runtime.getRuntime().availableProcessors();
        StringBuilder said = new StringBuilder("[radaraddon] single-player thread tune: " + cores + " logical cores");
        try {
            Object pool = Class.forName("com.ishland.c2me.base.common.GlobalExecutors").getField("executor").get(null);
            if (pool instanceof ThreadPoolExecutor tpe) {
                int was = tpe.getMaximumPoolSize(), to = c2meWorkers(cores, was);
                if (to < was) { tpe.setCorePoolSize(to); tpe.setMaximumPoolSize(to); }
                generationPool = tpe;
                said.append("; C2ME workers ").append(was).append(" -> ").append(tpe.getMaximumPoolSize());
            }
        } catch (ClassNotFoundException absent) {
            said.append("; C2ME not installed");
        } catch (ReflectiveOperationException | RuntimeException failed) {
            said.append("; C2ME left as is (").append(failed.getClass().getSimpleName()).append(')');
        }
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if ("Render thread".equals(t.getName()) && t.getPriority() < Thread.NORM_PRIORITY + 2) {
                t.setPriority(Thread.NORM_PRIORITY + 2);
                said.append("; render thread priority ").append(t.getPriority());
            }
        }
        LogUtils.getLogger().info(said.toString());
    }
}
