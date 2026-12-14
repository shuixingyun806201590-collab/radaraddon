package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** ClientLevel.unload stops entity ticks too. Preserve already tracked entities without creating terrain or server tickets. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DhGroundFlightEntities {
    private static final LongOpenHashSet kept = new LongOpenHashSet(), seen = new LongOpenHashSet();
    private static final LongOpenHashSet visited = new LongOpenHashSet();
    private static ClientLevel world;
    private static TransientEntitySectionManager<Entity> entities;
    private static Field field;
    private static boolean failed;
    private DhGroundFlightEntities() {}

    public static int keptChunks() { return kept.size(); }
    static boolean healthy() { return !failed; }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload e) {
        if (e.getLevel() == world) kept.remove(e.getChunk().getPos().toLong());
    }

    @SuppressWarnings("unchecked")
    private static boolean bind(ClientLevel level) {
        if (world != level) { kept.clear(); seen.clear(); entities = null; world = level; failed = false; }
        if (level == null || failed) return false;
        if (entities != null) return true;
        try {
            if (field == null) {
                for (String name : new String[]{"entityStorage", "f_171631_"}) {
                    try { field = ClientLevel.class.getDeclaredField(name); field.setAccessible(true); break; }
                    catch (NoSuchFieldException tryNext) { }
                }
            }
            if (field == null) throw new NoSuchFieldException("ClientLevel.entityStorage");
            entities = (TransientEntitySectionManager<Entity>) field.get(level);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            failed = true;
            RadarAddonMod.LOGGER.error("[CHUNK-R1] cannot preserve client entity ticking without terrain; flight radius requires repair", ex);
            return false;
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) { kept.clear(); seen.clear(); entities = null; world = mc.level; failed = false; }
        boolean active = DhGroundFlightRadius.active();
        if ((!active && kept.isEmpty()) || !bind(mc.level)) return;
        seen.clear();
        visited.clear();
        if (active && mc.player != null) {
            var at = VsPhysics.viewerPosition(mc.player);
            int cx = (int) Math.floor(at.x / 16), cz = (int) Math.floor(at.z / 16), view = DhGroundFlightRadius.original();
            for (Entity entity : world.entitiesForRendering()) {
                if (entity.isRemoved()) continue;
                ChunkPos pos = entity.chunkPosition();
                long key = pos.toLong();
                if (!visited.add(key) || !ChunkMap.isChunkInRange(pos.x, pos.z, cx, cz, view)) continue;
                if (world.getChunkSource().getChunkNow(pos.x, pos.z) != null) continue;
                seen.add(key);
                if (kept.add(key)) entities.startTicking(pos);
            }
        }
        var it = kept.iterator();
        while (it.hasNext()) {
            long key = it.nextLong();
            if (seen.contains(key)) continue;
            it.remove();
            ChunkPos pos = new ChunkPos(key);
            if (world.getChunkSource().getChunkNow(pos.x, pos.z) == null) entities.stopTicking(pos);
            // A real chunk arrived: it owns ticking now. Never stop it during handover or opt-off.
        }
    }
}
