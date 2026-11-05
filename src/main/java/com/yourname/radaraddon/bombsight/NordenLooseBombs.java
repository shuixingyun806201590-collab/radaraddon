package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.bread.block.LittilebombblockBlock;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * NB-1: loose little bombs ({@code radaraddon:littilebombblock}) the sight drops (user 11-02: "littilebombblock 好像没有适配").
 * LaserPodRackScan (shared, not changed) does not list them: the block is the bomb itself, with no rack and no block entity.
 * <ul>
 * <li>Scan: loaded chunks only ({@code getChunkNow}, never loads), sections prefiltered by their palette. On a ship: the
 * chunks of the sight's ship yard (clamped to MAX_CHUNK_RADIUS around the sight), blocks of that same ship. Off a ship:
 * world blocks within LOOSE_RADIUS of the sight. Nearest first.</li>
 * <li>Drop: the little bomb rack's own release ({@code LittleBombRackBlock.drop}: RackVsLaunch.resolveBombDrop world spawn,
 * tagBombDrop to finishDrop, LittlebombEntity, NORMAL drag), so NordenBallistics' schedule and NordenRackGeometry.spawn hold;
 * then the block becomes air. The block's own redstone drop is not used: it spawns at shipyard coordinates two blocks down,
 * which the solver does not model.</li>
 * </ul>
 * No state of its own (the caller caches the list). Top-level class.
 */
public final class NordenLooseBombs {
    /** Kind used for the HUD name and the drag class (the little bomb rack's, same entity). */
    public static final byte KIND = 44;
    static final int MAX_CHUNK_RADIUS = 12, LOOSE_RADIUS = 16, MAX = 256;

    private NordenLooseBombs() {}

    public static boolean is(BlockState st) { return st.getBlock() instanceof LittilebombblockBlock; }

    /** Loose little bombs the sight at {@code sight} takes, nearest first (at most MAX). */
    public static List<BlockPos> scan(ServerLevel sl, BlockPos sight) {
        List<BlockPos> out = new ArrayList<>();
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, sight);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
        if (yard != null && !(Double.isFinite(yard.minX) && Double.isFinite(yard.maxX) && Double.isFinite(yard.minZ) && Double.isFinite(yard.maxZ))) yard = null;
        if (ship != null && yard == null) return out; // a ship we cannot bound: take nothing rather than guess
        AABB box = yard != null ? yard.inflate(1) : new AABB(sight).inflate(LOOSE_RADIUS);
        int pcx = sight.getX() >> 4, pcz = sight.getZ() >> 4;
        int cx0 = Math.max((int) Math.floor(box.minX) >> 4, pcx - MAX_CHUNK_RADIUS);
        int cz0 = Math.max((int) Math.floor(box.minZ) >> 4, pcz - MAX_CHUNK_RADIUS);
        int cx1 = Math.min((int) Math.floor(box.maxX) >> 4, pcx + MAX_CHUNK_RADIUS);
        int cz1 = Math.min((int) Math.floor(box.maxZ) >> 4, pcz + MAX_CHUNK_RADIUS);
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                ChunkAccess now = sl.getChunkSource().getChunkNow(cx, cz);
                if (now instanceof LevelChunk chunk) collect(sl, chunk, box, shipId, out);
            }
        }
        out.sort(Comparator.comparingDouble(p -> p.distSqr(sight)));
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }

    private static void collect(ServerLevel sl, LevelChunk chunk, AABB box, long shipId, List<BlockPos> out) {
        ChunkPos cp = chunk.getPos();
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
        for (int sy = chunk.getMinSection(); sy < chunk.getMaxSection(); sy++) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
            if (section == null || section.hasOnlyAir() || !section.maybeHas(NordenLooseBombs::is)) continue;
            int y0 = sy << 4;
            if (y0 + 16 < box.minY || y0 > box.maxY) continue;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        if (!is(section.getBlockState(lx, ly, lz))) continue;
                        BlockPos pos = new BlockPos(x0 + lx, y0 + ly, z0 + lz);
                        if (!box.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) continue;
                        Object at = VS2ReflectionHelper.getShipManagingPos(sl, pos);
                        if (shipId != 0L ? at == null || VS2ReflectionHelper.getShipId(at) != shipId : at != null) continue;
                        out.add(pos);
                    }
                }
            }
        }
    }

    /** Drop the loose bomb at pos the way the little bomb rack drops its bomb, then clear the block. False if nothing left. */
    public static boolean drop(ServerLevel sl, BlockPos pos) {
        BlockState st = sl.getBlockState(pos);
        if (!is(st)) return false;
        RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(sl, pos.getX(), pos.getY(), pos.getZ());
        var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off"));
        if (sound != null) sl.playSound(null, pos, sound, SoundSource.BLOCKS, 5, 0.6f);
        Projectile spawned = McreatorArrow.of(new LittlebombEntity(MianbaosModernwarfareModEntities.LITTLEBOMB.get(), sl), 20, 5);
        spawned.setPos(launch.x(), launch.y(), launch.z());
        RackVsLaunch.tagBombDrop(spawned, sl, pos, launch);
        if (!sl.addFreshEntity(spawned)) return false;
        sl.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        return true;
    }
}
