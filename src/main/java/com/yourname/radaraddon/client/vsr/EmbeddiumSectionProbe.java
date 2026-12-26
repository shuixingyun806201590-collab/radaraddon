package com.yourname.radaraddon.client.vsr;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;

/**
 * VSR-1 optional Embeddium (Sodium 0.5 fork) view of a section's render state, by reflection only:
 * no Embeddium class is linked, so without Embeddium every call returns {@link #UNKNOWN} / false and the
 * heal falls back to plain {@code LevelRenderer.setSectionDirty}. Must run on the render (client main) thread.
 *
 * <p>Checked against Embeddium 0.3.31: {@code SodiumWorldRenderer.instanceNullable()}, private field
 * {@code renderSectionManager}, private {@code RenderSectionManager.getRenderSection(int,int,int)},
 * {@code onChunkAdded(int,int)} (per-section idempotent), {@code ChunkTrackerHolder.get(ClientLevel)
 * .getReadyChunks()}, private {@code ChunkTracker.updateMerged(int,int)} (re-evaluates readiness; VS's
 * MixinChunkTracker handles shipyard chunks there), {@code RenderSection.isBuilt/getFlags/getPendingUpdate/
 * getBuildCancellationToken}.
 */
public final class EmbeddiumSectionProbe {
    public static final int UNKNOWN = ShipRenderHealPlan.STATE_UNKNOWN;
    /** Section exists and is built or building: nothing to repair. */
    public static final int OK = ShipRenderHealPlan.STATE_OK;
    /** Chunk is ready in Embeddium's tracker but the render section was never created. */
    public static final int MISSING = ShipRenderHealPlan.STATE_MISSING;
    /** Built with no geometry/BE flags, nothing pending, while the client section has blocks. */
    public static final int EMPTY_MESH = ShipRenderHealPlan.STATE_EMPTY_MESH;
    /**
     * No render section and the chunk is not in the tracker's ready set although the client holds its blocks
     * (e.g. flags merged before the chunk counted as shipyard, so the vanilla 3x3-neighbour rule applied).
     */
    public static final int NOT_READY = ShipRenderHealPlan.STATE_NOT_READY;
    /** Queued (INITIAL_BUILD/REBUILD/...) but no build job yet: waiting for the shared per-frame build budget. */
    public static final int PENDING = ShipRenderHealPlan.STATE_PENDING;

    private static boolean resolved;
    private static boolean available;
    private static Method instanceNullable, getRenderSection, onChunkAdded, trackerGet, readyChunks, updateMerged;
    private static Method isBuilt, getFlags, getPendingUpdate, getBuildToken;
    private static Field managerField;

    private EmbeddiumSectionProbe() {}

    public static boolean available() {
        resolve();
        return available;
    }

    private static void resolve() {
        if (resolved) return;
        resolved = true;
        ClassLoader cl = EmbeddiumSectionProbe.class.getClassLoader();
        Class<?> swr;
        try {
            swr = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer", false, cl);
        } catch (ClassNotFoundException absent) {
            RadarAddonLog.info("[VSR] Embeddium/Sodium not present: heal uses LevelRenderer.setSectionDirty only");
            return;
        }
        try {
            Class<?> rsm = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", false, cl);
            Class<?> rs = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.RenderSection", false, cl);
            Class<?> holder = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.map.ChunkTrackerHolder", false, cl);
            Class<?> tracker = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.map.ChunkTracker", false, cl);
            instanceNullable = swr.getMethod("instanceNullable");
            managerField = swr.getDeclaredField("renderSectionManager");
            managerField.setAccessible(true);
            getRenderSection = rsm.getDeclaredMethod("getRenderSection", int.class, int.class, int.class);
            getRenderSection.setAccessible(true);
            onChunkAdded = rsm.getMethod("onChunkAdded", int.class, int.class);
            Method get = null;
            for (Method m : holder.getMethods()) {
                if (m.getName().equals("get") && m.getParameterCount() == 1) { get = m; break; }
            }
            if (get == null) throw new NoSuchMethodException("ChunkTrackerHolder.get(ClientLevel)");
            trackerGet = get;
            readyChunks = tracker.getMethod("getReadyChunks");
            updateMerged = tracker.getDeclaredMethod("updateMerged", int.class, int.class);
            updateMerged.setAccessible(true);
            isBuilt = rs.getMethod("isBuilt");
            getFlags = rs.getMethod("getFlags");
            getPendingUpdate = rs.getMethod("getPendingUpdate");
            getBuildToken = rs.getMethod("getBuildCancellationToken");
            available = true;
            RadarAddonLog.info("[VSR] Embeddium section probe ready");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            available = false;
            RadarAddonLog.warn("[VSR] Embeddium present but section probe signatures differ; heal uses setSectionDirty only", e);
        }
    }

    private static Object manager() throws ReflectiveOperationException {
        Object swr = instanceNullable.invoke(null);
        return swr == null ? null : managerField.get(swr);
    }

    /** Is the chunk in Embeddium's ready set (block + light data present)? */
    private static boolean chunkReady(Level level, int cx, int cz) throws ReflectiveOperationException {
        Object tracker = trackerGet.invoke(null, level);
        return tracker != null && chunkReady(tracker, cx, cz);
    }

    private static boolean chunkReady(Object tracker, int cx, int cz) throws ReflectiveOperationException {
        Object ready = readyChunks.invoke(tracker);
        return ready instanceof Collection<?> c && c.contains(ChunkPos.asLong(cx, cz));
    }

    // Embeddium 0.3.31 (1.20.1) ChunkRenderList uses bit 0 for terrain geometry.
    // Block entities, sprites and translucent sorting flags alone do not prove a stale mesh.
    static boolean staleGeometry(Level level, int sx, int sy, int sz) {
        if (!available()) return false;
        try {
            Object mgr = manager();
            if (mgr == null) return false;
            Object section = getRenderSection.invoke(mgr, sx, sy, sz);
            return section != null && getFlags.invoke(section) instanceof Integer flags && (flags & 1) != 0
                    && Boolean.TRUE.equals(isBuilt.invoke(section))
                    && getPendingUpdate.invoke(section) == null && getBuildToken.invoke(section) == null
                    && chunkReady(level, sx, sz);
        } catch (ReflectiveOperationException | RuntimeException e) {
            disable(e);
            return false;
        }
    }

    /**
     * Render state of one non-empty section. Reflection failure disables the probe (one warn with stack)
     * and returns {@link #UNKNOWN}.
     */
    public static int state(Level level, int sx, int sy, int sz) {
        if (!available()) return UNKNOWN;
        try {
            Object mgr = manager();
            if (mgr == null) return UNKNOWN;
            Object section = getRenderSection.invoke(mgr, sx, sy, sz);
            if (section == null) return chunkReady(level, sx, sz) ? MISSING : NOT_READY;
            if (getBuildToken.invoke(section) != null) return OK;
            if (getPendingUpdate.invoke(section) != null) return PENDING;
            if (!Boolean.TRUE.equals(isBuilt.invoke(section))) return EMPTY_MESH;
            Object flags = getFlags.invoke(section);
            return flags instanceof Integer f && f == 0 ? EMPTY_MESH : OK;
        } catch (ReflectiveOperationException | RuntimeException e) {
            disable(e);
            return UNKNOWN;
        }
    }

    /**
     * Ready chunk without sections: {@code onChunkAdded} (skips sections that exist). Not-ready chunk: re-run the
     * tracker's readiness merge once, which queues the normal load event when block and light flags are present.
     * Both are idempotent. Returns true when sections were (or will next frame be) created.
     */
    public static boolean ensureChunkSections(Level level, int cx, int cz) {
        if (!available()) return false;
        try {
            Object mgr = manager();
            Object tracker = trackerGet.invoke(null, level);
            if (mgr == null || tracker == null) return false;
            if (chunkReady(tracker, cx, cz)) {
                onChunkAdded.invoke(mgr, cx, cz);
                return true;
            }
            updateMerged.invoke(tracker, cx, cz);
            return chunkReady(tracker, cx, cz);
        } catch (ReflectiveOperationException | RuntimeException e) {
            disable(e);
            return false;
        }
    }

    private static void disable(Throwable e) {
        if (!available) return;
        available = false;
        RadarAddonLog.warn("[VSR] Embeddium section probe failed; disabled, heal continues with setSectionDirty", e);
    }
}
