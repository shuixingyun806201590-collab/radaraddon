package com.yourname.radaraddon.campaign;

import java.io.IOException;
import java.io.Reader;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** One fixed resource reader and one queued request. Cancellation never starts a replacement for a stuck reader. */
final class CampaignVillageTemplateIo {
    private static final ThreadPoolExecutor READER = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), task -> { Thread thread = new Thread(task, "radaraddon-poi-template"); thread.setDaemon(true); return thread; },
            new ThreadPoolExecutor.AbortPolicy());
    private CampaignVillageTemplateIo() {}

    static CampaignVillageTemplateRead open(ResourceManager resources, ResourceLocation location) throws IOException {
        AtomicBoolean cancelled = new AtomicBoolean();
        // No ServerLevel, registry lookup, palette parsing or world access is captured by this task.
        return submit(() -> {
            try (Reader reader = resources.openAsReader(location)) {
                StringBuilder text = new StringBuilder(); char[] chars = new char[4096]; int n;
                while (!cancelled.get() && (n = reader.read(chars)) >= 0) {
                    if (text.length() + n > CampaignVillageTemplateLoad.MAX_CHARS) throw new IOException("template input bound");
                    text.append(chars, 0, n);
                }
                if (cancelled.get()) throw new IOException("template read cancelled");
                return text.toString();
            }
        }, cancelled);
    }

    static CampaignVillageTemplateRead submit(Callable<String> reader, AtomicBoolean cancelled) throws IOException {
        FutureTask<String> future = new FutureTask<>(reader);
        try { READER.execute(future); }
        catch (java.util.concurrent.RejectedExecutionException full) { throw new IOException("template reader still busy", full); }
        return new CampaignVillageTemplateRead(future, cancelled);
    }
    static void remove(FutureTask<String> future) { READER.remove(future); }
}
