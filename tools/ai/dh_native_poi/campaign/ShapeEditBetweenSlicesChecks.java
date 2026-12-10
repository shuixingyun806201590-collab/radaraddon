package com.yourname.radaraddon.campaign;

import java.lang.reflect.Field;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import sun.misc.Unsafe;

/** R2b: live edits between bounded dependency scan and apply must not introduce synchronous chunk reads. */
public final class ShapeEditBetweenSlicesChecks {
    private static int checks;
    private static void check(boolean ok, String why) { checks++; if (!ok) throw new AssertionError(why); }

    private static void edited(boolean remote) throws Exception {
        CityFarChecks.ProbeLevel level = CityFarChecks.ProbeLevel.create(); level.autoReady = false;
        long chunk = ChunkPos.asLong(0, 0); level.available.add(chunk);
        CampaignCityWork work = new CampaignCityWork(); int count = 512;
        work.ox = new int[count]; work.oy = new int[count]; work.oz = new int[count]; int[] indices = new int[count + 1];
        for (int i = 0; i < count; i++) {
            work.ox[i] = i & 15; work.oz[i] = (i >> 4) & 15; work.oy[i] = 64 + (i >> 8); indices[i + 1] = i;
        }
        int border = 8 * 16 + 15;
        for (int[] axis : new int[][]{work.ox, work.oy, work.oz}) {
            int value = axis[0]; axis[0] = axis[border]; axis[border] = value;
        }
        for (int i = 0; i < count; i++)
            level.blocks.put(BlockPos.asLong(work.ox[i], work.oy[i], work.oz[i]), Blocks.STONE.defaultBlockState());
        work.byChunk.put(chunk, indices);
        CampaignCityFarWork cursor = new CampaignCityFarWork(level, 0, 0, 16,
                UUID.fromString("70000000-0000-0000-0000-000000000009"));
        boolean finished = cursor.shapes(level, work, true, remote);
        Field scan = CampaignCityFarWork.class.getDeclaredField("shapeScanAt"); scan.setAccessible(true);
        Field at = CampaignCityFarWork.class.getDeclaredField("shapeAt"); at.setAccessible(true);
        check(!finished && scan.getInt(cursor) > 1 && at.getInt(cursor) == 1,
                "actual bounded scan must have visited the first position before applying any shapes");
        // A command/other server logic changes a previously scanned stone at the chunk border into a pane.
        BlockPos pane = new BlockPos(15, 64, 8);
        level.blocks.put(pane.asLong(), Blocks.GLASS_PANE.defaultBlockState());
        for (int tick = 0; tick < 100; tick++) {
            level.time++;
            check(!cursor.shapes(level, work, true, remote), "new missing dependency cannot be discarded as complete");
        }
        check(at.getInt(cursor) == 1, "the edited shape stays pending rather than advancing past it");
        check(level.available.size() == 1, "neither path synchronously loads a new neighbour");
        check(remote ? level.claims > 0 : level.claims == 0, "only remote work uses the explicit preparation service");
        level.available.add(ChunkPos.asLong(1, 0));
        boolean completed = false;
        for (int tick = 0; tick < 220; tick++) {
            level.time++;
            if (cursor.shapes(level, work, true, remote)) { completed = true; break; }
        }
        check(completed && level.getBlockState(pane).getValue(IronBarsBlock.WEST),
                "the newly discovered dependency resumes the same real vanilla shape after loading");
        check(level.maxHeld <= 5 && level.held.isEmpty(), "completion preserves the bounded dependency set and releases leases");
        check(level.changes.contains(chunk), "post-edit shape invalidates old captured geometry");
        System.out.println("SHAPE_EDIT_SAFE remote=" + remote + " completed=" + completed
                + " west=true claims=" + level.claims + " available=" + level.available.size());
    }

    public static void main(String[] args) throws Exception {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe"); unsafe.setAccessible(true);
        Field fixture = CityFarChecks.class.getDeclaredField("unsafe"); fixture.setAccessible(true); fixture.set(null, unsafe.get(null));
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        edited(false); edited(true);
        System.out.println("PASS shape_edit_between_slices_checks=" + checks
                + " repeatedWaitAssertions=200 actualMC=ShapeUpdate explicitBoundary=level,tickets liveServer=false");
    }
}
