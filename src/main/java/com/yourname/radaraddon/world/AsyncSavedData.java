package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * PERF-2 (spark kZXl54ZppQ, 10-28): the 5-minute autosave held the server thread 1.0-1.55 s, ~80% of it in
 * SavedData.save(File) compressing and writing NBT. For radaraddon's own SavedData (MixinSavedDataAsync) the tag is still
 * built on the server thread exactly as vanilla does ({"data": save(), DataVersion}) and detached with copy(); gzip and
 * the write go to one background thread, into "name.dat.rtmp" then moved over the file (vanilla writes in place).
 * The bytes on disk are the same. The final save of a stopping server, and any save off the server thread, waits for
 * queued writes and then runs vanilla's synchronous path, so nothing is pending when the server exits.
 * A failed write is logged and marks the data dirty again (vanilla only logs), so the next autosave retries.
 * Off with -Dradaraddon.asyncSavedData=false. Top-level: event subscriber and IO task.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class AsyncSavedData implements Runnable, ThreadFactory {
    private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("radaraddon.asyncSavedData"));
    /** Thread factory, and the barrier task drain() waits on (no data). */
    private static final AsyncSavedData NONE = new AsyncSavedData(null, null, null, null);
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(NONE);

    private final SavedData data;
    private final CompoundTag tag;
    private final File file;
    private final MinecraftServer server;

    private AsyncSavedData(SavedData data, CompoundTag tag, File file, MinecraftServer server) {
        this.data = data;
        this.tag = tag;
        this.file = file;
        this.server = server;
    }

    @Override
    public Thread newThread(Runnable r) {
        Thread t = new Thread(r, "radaraddon-saveddata-io");
        t.setDaemon(true);
        return t;
    }

    /** True when the save was taken over (the caller skips vanilla); false lets vanilla save synchronously. */
    public static boolean save(SavedData data, File file) {
        if (!ENABLED || data == null || file == null || !data.isDirty()) return false;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isRunning() || !server.isSameThread()) {
            drain();
            return false;
        }
        CompoundTag root = new CompoundTag();
        root.put("data", data.save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(root);
        CompoundTag snapshot = root.copy();
        data.setDirty(false);
        try {
            IO.execute(new AsyncSavedData(data, snapshot, file, server));
        } catch (RuntimeException rejected) {
            data.setDirty(true);
            return false;
        }
        return true;
    }

    /** Write task (IO thread); with no tag, the retry mark run back on the server thread; with no data, a barrier. */
    @Override
    public void run() {
        if (data == null) return;
        if (tag == null) {
            data.setDirty();
            return;
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".rtmp");
        try {
            NbtIo.writeCompressed(tag, tmp);
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("Could not save data {} (async); retried at the next save", data, e);
            server.execute(new AsyncSavedData(data, null, null, null));
        }
    }

    /** Waits (up to a minute) until every queued write is on disk. */
    public static void drain() {
        try {
            IO.submit(NONE).get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[AsyncSavedData] waiting for queued writes: {}", e.toString());
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        drain();
    }
}
