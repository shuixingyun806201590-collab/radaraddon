package com.yourname.radaraddon.client;

import com.yourname.radaraddon.campaign.FalloutZone;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;

/** Re-bake only visible, loaded terrain columns touched by changed discs. Centre first.
 * Budget the invalidations, never request chunks or call allChanged. Old discs matter on expiry. */
final class FalloutRefresh {
    private static final LongLinkedOpenHashSet dirty = new LongLinkedOpenHashSet();
    private static int section;
    private FalloutRefresh() {}

    static void clear() { dirty.clear(); section=0; }

    static void changed(FalloutZone[] before, FalloutZone[] after) {
        if (FalloutTint.sameMesh(before,after)) return;
        // A newer strike or the last fade step may arrive part way through the first column.
        section=0;
        var mc = Minecraft.getInstance();
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        int cx=SectionPos.blockToSectionCoord(eye.x), cz=SectionPos.blockToSectionCoord(eye.z);
        int range=mc.options.getEffectiveRenderDistance()+2;
        for (int n=0; n<=range; n++) {
            for (int i=-n; i<=n; i++) {
                mark(cx+i,cz+n,before,after);
                if (n>0) mark(cx+i,cz-n,before,after);
                if (Math.abs(i)<n) {
                    mark(cx+n,cz+i,before,after);
                    mark(cx-n,cz+i,before,after);
                }
            }
        }
    }

    private static void mark(int x,int z,FalloutZone[] a,FalloutZone[] b) {
        if (touches(a,x,z) || touches(b,x,z)) dirty.add(ChunkPos.asLong(x,z));
    }

    private static boolean touches(FalloutZone[] zones, int x, int z) {
        for (var zone : zones) {
            double dx=x*16+8-zone.x(), dz=z*16+8-zone.z(), radius=zone.radius()+14;
            if (dx*dx+dz*dz<radius*radius) return true;
        }
        return false;
    }

    static void tick(ClientLevel level) {
        if (dirty.isEmpty()) return;
        long stop=System.nanoTime()+450_000;
        int budget=8;
        while (!dirty.isEmpty()) {
            long key=dirty.firstLong();
            int x=ChunkPos.getX(key), z=ChunkPos.getZ(key);
            var chunk=level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if (chunk!=null && chunk.getPos().toLong()==key) {
                var parts=chunk.getSections();
                while (section<parts.length) {
                    int index=section++;
                    var part=parts[index];
                    if (part.hasOnlyAir() || !part.maybeHas(state -> state.is(BlockTags.LEAVES)
                            || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.GRASS) || state.is(Blocks.TALL_GRASS)
                            || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN) || state.is(Blocks.SUGAR_CANE)
                            || state.is(Blocks.PINK_PETALS) || state.is(Blocks.VINE) || state.getFluidState().is(FluidTags.WATER)
                            || state.getBlock() instanceof com.yourname.radaraddon.worldgen.continent.TerraceBlock)) continue;
                    Minecraft.getInstance().levelRenderer.setSectionDirty(x,level.getSectionYFromSectionIndex(index),z);
                    if (--budget==0 || System.nanoTime()>=stop) return;
                }
            }
            section=0;
            dirty.removeFirstLong();
            if (System.nanoTime()>=stop) return;
        }
    }
}
