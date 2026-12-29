package com.yourname.radaraddon.client.embeddium;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.client.vsr.ShipRenderHealConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * SHIPFPS-1 (user 11-23: 20+ large VS ships in one place, about 30 fps). With Embeddium, VS 2.3 makes every shipyard
 * section draw all six face directions, because Embeddium's back-face test compares the section with the world camera
 * while the section lies in shipyard coordinates. That doubles the ship geometry drawn (container: 20 ships, render-thread
 * terrain draw 37.6 -> 28.4 ms/frame with the right test). Here the camera is taken into the ship's coordinates (its
 * render transform, once per chunk column per frame) and Embeddium's own test is applied there; a rigid transform keeps
 * which side of an axis plane the camera is on, so the same faces are dropped as for a world section. Not a ship section,
 * ship not loaded on this client, or any failure: no answer, VS's draw-everything stays.
 * Outside mixin.* so it loads as a normal class; the mixin only calls {@link #cameraInShip}.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ShipFaceCull {
    private static final Long2ObjectOpenHashMap<int[]> COLUMNS = new Long2ObjectOpenHashMap<>();
    /** Sentinel: the column was looked at this frame and has no usable ship. */
    public static final int[] PROXY = new int[0];
    private static final int[] NONE = new int[0];
    private static boolean warned;

    private ShipFaceCull() {}

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.START) {
            if (!COLUMNS.isEmpty()) COLUMNS.clear();
        }
    }

    /**
     * The camera's block position in the coordinates of the ship that owns this shipyard chunk column, or null (draw all
     * faces). Render thread only (Embeddium's chunk renderer).
     */
    public static int[] cameraInShip(int chunkX, int chunkZ) {
        boolean cull=ShipRenderHealConfig.shipFaceCullingEnabled();
        if (!cull && !com.yourname.radaraddon.dhground.client.VesselRenderer.replacing()) return null;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !VsPhysics.isLiveLevel(level) || !ShipChunkProbe.isShipRelatedChunk(level, chunkX, chunkZ)) return null;
        long key = ChunkPos.asLong(chunkX, chunkZ);
        int[] cached = COLUMNS.get(key);
        if (cached != null) return cached == NONE ? null : cached;
        int[] cam = NONE;
        try {
            Object ship = VsPhysics.shipAt(level, new BlockPos((chunkX << 4) + 8, 0, (chunkZ << 4) + 8));
            if (ship != null && com.yourname.radaraddon.dhground.client.VesselRenderer.replaces(VsPhysics.shipId(ship))) {
                cam=PROXY;
            } else if (ship != null && cull) {
                Vec3 local = VsPhysics.pointToLocal(ship, mc.gameRenderer.getMainCamera().getPosition(), true);
                if (local != null && Double.isFinite(local.x) && Double.isFinite(local.y) && Double.isFinite(local.z)) {
                    cam = new int[]{(int) Math.floor(local.x), (int) Math.floor(local.y), (int) Math.floor(local.z)};
                }
            }
        } catch (RuntimeException | LinkageError t) {
            if (!warned) {
                warned = true;
                RadarAddonLog.warn("[SHIPFPS] ship face culling failed (logged once); ship sections draw every face", t);
            }
        }
        COLUMNS.put(key, cam);
        return cam == NONE ? null : cam;
    }

    /** Embeddium's {@code DefaultChunkRenderer.getVisibleFaces} test with the camera in ship coordinates; bits by facing ordinal. */
    public static int visibleFaces(int[] cam, int chunkX, int chunkY, int chunkZ, int unassigned, int posX, int posY, int posZ,
                                   int negX, int negY, int negZ) {
        int minX = chunkX << 4, minY = chunkY << 4, minZ = chunkZ << 4;
        int m = 1 << unassigned;
        if (cam[0] > minX - 3) m |= 1 << posX;
        if (cam[1] > minY - 3) m |= 1 << posY;
        if (cam[2] > minZ - 3) m |= 1 << posZ;
        if (cam[0] < minX + 16 + 3) m |= 1 << negX;
        if (cam[1] < minY + 16 + 3) m |= 1 << negY;
        if (cam[2] < minZ + 16 + 3) m |= 1 << negZ;
        return m;
    }
}
