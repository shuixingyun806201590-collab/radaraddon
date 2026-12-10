package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

/** R2: the actual builder must retry skipped near-city connections before marking the city built.
 * The Level/player/pond-ready boundary is explicit; the builder, write/reshape and MC shape algorithm are real.
 * Contains no references to the new completion cursor, so the same assertions also run against candidate B.
 */
public final class NearShapeCompletionChecks {
    private static int checks;
    private static Unsafe unsafe;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    @SuppressWarnings("unchecked")
    private static void completion(int absentTicks, int loadedTicks) throws Exception {
        CampaignCityBuild.clear();
        CityFarChecks.ProbeLevel level = CityFarChecks.ProbeLevel.create();
        level.autoReady = false;
        ServerPlayer player = (ServerPlayer) unsafe.allocateInstance(ServerPlayer.class);
        Field position = Entity.class.getDeclaredField("position");
        position.setAccessible(true); position.set(player, new Vec3(8, 64, 8));
        level.nearbyPlayers = List.of(player);
        long chunk = ChunkPos.asLong(0, 0);
        level.available.add(chunk);
        BlockPos pane = new BlockPos(15, 64, 8);
        level.blocks.put(pane.asLong(), Blocks.GLASS_PANE.defaultBlockState());
        level.blocks.put(BlockPos.asLong(14, 64, 8), Blocks.GLASS.defaultBlockState());

        CampaignCityWork work = new CampaignCityWork();
        work.phase = 5; work.plan = new CityPlan(); work.plan.palette.add("minecraft:glass_pane");
        work.ox = new int[]{15}; work.oy = new int[]{64}; work.oz = new int[]{8};
        work.oid = new int[]{0}; work.soft = new boolean[]{false};
        work.byChunk.put(chunk, new int[]{0, 0}); work.order = new ArrayList<>(List.of(chunk));
        // No pond is involved: mark that independent boundary ready, leaving the real write/finish path intact.
        Field ponds = CampaignCityWork.class.getDeclaredField("ponds"); ponds.setAccessible(true);
        Object pond = ponds.get(work);
        Field loaded = CampaignCityPonds.class.getDeclaredField("intentLoaded");
        loaded.setAccessible(true); loaded.setBoolean(pond, true);
        Field ready = CampaignCityPonds.class.getDeclaredField("ready"); ready.setAccessible(true);
        ((Set<Long>) ready.get(pond)).add(chunk);
        Field works = CampaignCityBuild.class.getDeclaredField("WORK"); works.setAccessible(true);
        ((CampaignCityWork[]) works.get(null))[0] = work;
        CampaignCityData cities = new CampaignCityData();
        cities.state[0] = CampaignCityData.BUILDING; cities.radius[0] = 1;
        CampaignSavedData data = new CampaignSavedData();

        for (int tick = 0; tick < absentTicks; tick++) {
            level.time++;
            CampaignCityBuild.tick(level, data, cities, 0, 128);
        }
        check(work.byChunk.get(chunk)[0] == 1 && cities.doneChunks[0].contains(chunk),
                "actual BUILDING write must consume the original plan before testing deferred completion");
        check(cities.state[0] == CampaignCityData.BUILDING,
                "near-city completion must remain pending while a shape neighbour is missing");
        check(!level.getBlockState(pane).getValue(IronBarsBlock.WEST), "missing-neighbour shape stays deferred");
        check(level.claims == 0 && level.available.size() == 1,
                "near completion must neither prepare nor synchronously read an absent chunk");

        level.available.add(ChunkPos.asLong(1, 0));
        for (int tick = 0; tick < loadedTicks; tick++) {
            level.time++;
            CampaignCityBuild.tick(level, data, cities, 0, 128);
        }
        boolean actual = level.getBlockState(pane).getValue(IronBarsBlock.WEST);
        boolean expected = Block.updateFromNeighbourShapes(level.getBlockState(pane), level, pane)
                .getValue(IronBarsBlock.WEST);
        check(actual && actual == expected, "loaded neighbour resumes real vanilla pane connection without a new plan");
        check(cities.state[0] == CampaignCityData.BUILT, "city becomes BUILT only after final connections complete");
        check(level.claims == 0 && level.held.isEmpty(), "near-only path never acquires a preparation ticket");
        check(level.changes.contains(chunk), "finished shape invalidates its old FarMesh capture");
        check((level.lastFlags & Block.UPDATE_NEIGHBORS) == 0, "final connections do not force neighbouring updates");
        System.out.println("NEAR_SHAPE_COMPLETION absentTicks=" + absentTicks + " loadedTicks=" + loadedTicks
                + " state=BUILDING->BUILT actualWest=" + actual + " expectedWest=" + expected
                + " chunkPreparationCalls=" + level.claims + " liveServer=false");
        CampaignCityBuild.clear();
    }

    public static void main(String[] args) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        unsafe = (Unsafe) field.get(null);
        Field fixtureUnsafe = CityFarChecks.class.getDeclaredField("unsafe");
        fixtureUnsafe.setAccessible(true); fixtureUnsafe.set(null, unsafe);
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        DhGroundConfig.cities = false;
        try { completion(8, 20); completion(240, 120); }
        finally { CampaignCityBuild.clear(); DhGroundConfig.cities = true; }
        System.out.println("PASS near_city_completion_checks=" + checks
                + " actualMC=BlockState,ShapeUpdate actualBuilder=true explicitBoundary=level,player,pondReady");
    }
}
