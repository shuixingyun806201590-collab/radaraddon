package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.io.IOException;
import java.nio.file.Path;

/** Lava safety at actual city landscape writes, and one explicitly selected old pond. Server thread only. */
final class CampaignCityPonds {
    private final Set<Long> ready = new HashSet<>(), unsafe = new HashSet<>();
    private final Map<Long, Long> retryAt = new HashMap<>();
    private CampaignCityPondFill filling;
    private CityPondIntentState intent;
    private Path intentFile;
    private boolean intentLoaded, intentFailed;
    private Set<Long> fillingChunks = Set.of();
    private Set<CityPondPos> fillingCells = Set.of();
    private final CampaignCityPondAccess dependencyAccess = new CampaignCityPondAccess();
    private final CityPondDependencies<ServerLevel> dependencies = new CityPondDependencies<>(dependencyAccess);
    static final int MAX_AUTOMATIC_BLOCKS = 64;

    /** Accepted snapshot fluids: lava is a convertible pond, other mod fluids are not water scenery. */
    static boolean landscapeFluid(FluidState fluid) { return fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA); }

    static int kind(FluidState fluid) {
        if (fluid.isEmpty()) return CityPondSafety.NONE;
        if (fluid.is(FluidTags.WATER)) return CityPondSafety.WATER;
        if (fluid.is(FluidTags.LAVA)) return CityPondSafety.LAVA;
        return CityPondSafety.OTHER;
    }

    /**
     * Resume a durable component before the caller claims any construction chunk. Returns null when none is pending.
     * Every invocation is an entire builder turn, including the final one: normal construction must re-claim its chunk later.
     */
    CampaignCityPondStep resumePending(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground,
                                      CampaignCityWork work, int budget) {
        if (!loadIntent(level, journal) || filling == null) return null;
        if (work.far != null) work.far.release(level);
        if (work.remoteWriting) {
            dependencyAccess.family(work.far == null ? null : work.far.owner);
            if (dependencyAccess.route(work.far != null && work.far.nativeDh())) dependencies.release();
            dependencies.begin(level, filling.chunk, level.getGameTime(), true);
        } else dependencies.release();
        // A terminal fill retries a failed intent save, never a chunk read. Keep its I/O backoff.
        if (postponed(filling.chunk, level.getGameTime(), filling.terminal != null)) return new CampaignCityPondStep(false, 0);
        CityPlan plan = work.plan;
        CampaignCityPondLevel world = new CampaignCityPondLevel(level, journal, ground, plan.cx, plan.cz,
                plan.radius + CityFarms.OUT, null, work.remoteWriting ? dependencies::holdFill : null);
        return advanceFill(level, world, budget);
    }

    /**
     * Before any block in this chunk, including a tree's trunk/leaves: check the real ponds beside the planned landscape.
     * Nearby work remains loaded-only. The remote builder may prepare only a bounded set of actually missing dependencies.
     * No alteration to the saved city plan/version is needed.
     */
    CampaignCityPondStep beforeChunk(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground, CampaignCityWork work,
                     long chunk, int budget, IntFunction<BlockState> stateOf) {
        CityPlan plan = work.plan;
        if (!loadIntent(level, journal)) return omitScenery(chunk, "pond intent unavailable; no automatic fluid edits", 0);
        if (filling != null) return resumePending(level, journal, ground, work, budget);
        if (work.remoteWriting) {
            dependencyAccess.family(work.far == null ? null : work.far.owner);
            if (dependencyAccess.route(work.far != null && work.far.nativeDh())) dependencies.release();
            dependencies.begin(level, chunk, level.getGameTime(), false);
        }
        else dependencies.release();
        if (ready.contains(chunk)) { dependencies.release(); return new CampaignCityPondStep(true, 0); }
        String refused = dependencies.refusal();
        if (refused != null) return omitScenery(chunk, refused, 0);
        if (postponed(chunk, level.getGameTime(), false)) return new CampaignCityPondStep(false, 0);
        int[] list = work.byChunk.get(chunk);
        if (list == null) return new CampaignCityPondStep(true, 0);
        CityHeights heights = work.heights;
        if (heights == null) return new CampaignCityPondStep(false, 0);
        // These entries all belong to one chunk. Its expanded rectangle includes every
        // possible three-block margin below. Dry terrain needs no palette or live fluid pass.
        if (list.length > 64 && dry(heights, ChunkPos.getX(chunk) << 4, ChunkPos.getZ(chunk) << 4)) {
            ready.add(chunk);
            dependencies.release();
            return new CampaignCityPondStep(true, 0);
        }
        CampaignCityPondLevel world = new CampaignCityPondLevel(level, journal, ground, plan.cx, plan.cz, plan.radius + CityFarms.OUT,
                work.remoteWriting ? dependencies::missing : null);
        Set<Long> landscapeColumns = new HashSet<>(), columns = new HashSet<>();
        for (int k = 1; k < list.length; k++) {
            int i = list[k], x = work.ox[i], z = work.oz[i];
            BlockState want = stateOf.apply(work.oid[i]);
            if (want == null) continue;
            if (scenery(work.soft[i], plan.embankment.contains(CityPlan.cell(x, z)), want)) landscapeColumns.add(CityPlan.cell(x, z));
        }
        for (long cell : landscapeColumns) {
            int x = CityPlan.cellX(cell), z = CityPlan.cellZ(cell);
            // Lava can ignite the canopy before a later lily-pad operation. Include every planned tree column and its margin.
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int px = x + dx, pz = z + dz;
                if (px >= heights.x0 && px < heights.x0 + heights.size && pz >= heights.z0 && pz < heights.z0 + heights.size
                        && heights.wet(px, pz)) columns.add(CityPlan.cell(px, pz));
            }
        }
        int configuredBudget = (int) Math.max(1, CampaignSavedData.get(level).config.get("city_blocks_tick"));
        int writes = 0;
        for (long cell : columns) {
            if (writes >= budget) return new CampaignCityPondStep(false, writes);
            int x = CityPlan.cellX(cell), z = CityPlan.cellZ(cell), top = heights.water(x, z);
            for (int y = top; y > heights.ground(x, z) && y >= top - CityPondSafety.MAX_DEPTH; y--) {
                CityPondPos seed = new CityPondPos(x, y, z);
                if (!world.loaded(seed)) return awaitDependency(level, chunk, writes);
                int fluid = world.fluid(seed);
                if (fluid == CityPondSafety.OTHER) return omitScenery(chunk, "unknown fluid", writes);
                if (fluid == CityPondSafety.NONE) break;
                if (fluid != CityPondSafety.LAVA) continue;
                CityPond pond = CityPondSafety.inspect(world, seed);
                if (pond.status() == CityPondStatus.READY) {
                    if (filling != null && pond.blocks().stream().anyMatch(fillingCells::contains))
                        return new CampaignCityPondStep(false, writes); // never turn a pending fill's now-smaller remainder into water
                    int decision = automaticDecision(pond.blocks().size(), budget - writes, configuredBudget);
                    if (decision < 0) {
                        if (filling != null) return new CampaignCityPondStep(false, writes); // another chunk owns the pending larger pond
                        try {
                            CityPondIntentState selected = intent.begin(chunk, pond);
                            CityPondIntentStore.save(intentFile, selected); // complete intent is durable before the first seal
                            intent = selected;
                            restoreFill(selected.pending());
                            unsafe.addAll(selected.omittedChunks());
                        } catch (IOException | IllegalArgumentException failure) {
                            RadarAddonMod.LOGGER.error("City pond intent could not be saved; terrain untouched: {}", failure.toString());
                            return omitScenery(chunk, "could not persist complete pond fill", writes);
                        }
                        CampaignCityPondStep filled = resumePending(level, journal, ground, work, budget - writes);
                        return new CampaignCityPondStep(false, writes + filled.writes());
                    }
                    if (decision == 0) return new CampaignCityPondStep(false, writes);
                }
                CityPondApplied result = CityPondSafety.apply(world, pond);
                writes += result.writes();
                if (result.status() != CityPondStatus.READY) {
                    if (result.status() == CityPondStatus.UNLOADED) return awaitDependency(level, chunk, writes);
                    return omitScenery(chunk, result.status().name(), writes);
                }
                // A later independent pond in the same construction chunk may have different neighbours. Do not retain
                // already-completed components and accidentally count their old holds against the next pond's bound.
                dependencies.release();
                if (work.remoteWriting) dependencies.begin(level, chunk, level.getGameTime(), false);
            }
        }
        ready.add(chunk);
        dependencies.release();
        return new CampaignCityPondStep(true, writes);
    }

    static boolean dry(CityHeights heights, int x0, int z0) {
        int maxX = Math.min(heights.x0 + heights.size, x0 + 19);
        int maxZ = Math.min(heights.z0 + heights.size, z0 + 19);
        int minZ = Math.max(heights.z0, z0 - 3);
        for (int x = Math.max(heights.x0, x0 - 3); x < maxX; x++)
            for (int z = minZ; z < maxZ; z++)
                if (heights.wet(x, z)) return false;
        return true;
    }

    private boolean postponed(long chunk, long now, boolean saving) {
        Long until = retryAt.get(chunk);
        if (until == null) return false;
        if (now < until && (saving || !dependencies.ready())) return true;
        retryAt.remove(chunk);
        return false;
    }

    private CampaignCityPondStep awaitDependency(ServerLevel level, long chunk, int writes) {
        String refused = dependencies.refusal();
        if (refused != null) return omitScenery(chunk, refused, writes);
        retryAt.put(chunk, level.getGameTime() + 20);
        return new CampaignCityPondStep(false, writes);
    }

    void releaseDependencies() { dependencies.release(); }

    private boolean loadIntent(ServerLevel level, CampaignRoadJournal journal) {
        if (intentLoaded) return !intentFailed;
        intentLoaded = true;
        int city = journal.zone - 100;
        try {
            intentFile = CampaignCityPondIntents.file(level, city);
            intent = CityPondIntentStore.load(intentFile, CampaignCityPondIntents.identity(level, city));
            if (intent.cancelled()) {
                intentFailed = true; // partial city undo may outlive its in-memory UNDO flag; do not select a fresh pond on restart
                RadarAddonMod.LOGGER.info("City {} automatic pond work remains cancelled for this saved city identity", city);
                return false;
            }
            unsafe.addAll(intent.omittedChunks());
            ready.addAll(intent.omittedChunks());
            if (intent.pending() != null) {
                restoreFill(intent.pending());
                ready.removeAll(fillingChunks);
                RadarAddonMod.LOGGER.info("City {} restored complete pond fill intent ({} positions)", city, filling.pond.blocks().size());
            }
            return true;
        } catch (IOException | IllegalArgumentException failure) {
            intentFailed = true;
            RadarAddonMod.LOGGER.error("City {} pond intent unavailable; retaining file and omitting scenery: {}", city, failure.toString());
            return false;
        }
    }

    private void restoreFill(CityPondPending pending) {
        filling = new CampaignCityPondFill(pending.ownerChunk(), new CityPond(CityPondStatus.READY, pending.blocks()));
        fillingChunks = Set.copyOf(pending.chunks());
        fillingCells = Set.copyOf(pending.blocks());
    }

    private CampaignCityPondStep advanceFill(ServerLevel level, CampaignCityPondLevel world, int budget) {
        CityPondFillResult result = filling.terminal == null
                ? CityPondSafety.fill(world, filling.pond, filling.next, budget)
                : new CityPondFillResult(filling.terminal, 0, filling.next, true);
        filling.next = result.next();
        if (result.status() == CityPondStatus.UNLOADED) retryAt.put(filling.chunk, level.getGameTime() + 20);
        if (result.done()) {
            filling.terminal = result.status();
            long chunk = filling.chunk;
            int blocks = filling.pond.blocks().size();
            try {
                CityPondIntentState finished = intent.finish();
                CityPondIntentStore.save(intentFile, finished);
                intent = finished;
            } catch (IOException failure) {
                retryAt.put(chunk, level.getGameTime() + 20);
                RadarAddonMod.LOGGER.error("City pond fill outcome could not be saved; keeping complete intent for safe retry: {}", failure.toString());
                return new CampaignCityPondStep(false, result.writes());
            }
            filling = null;
            fillingChunks = Set.of(); fillingCells = Set.of();
            dependencies.release();
            ready.addAll(intent.omittedChunks());
            unsafe.addAll(intent.omittedChunks());
            if (result.status() != CityPondStatus.READY) omitScenery(chunk, "pond fill " + result.status(), result.writes());
            else {
                ready.add(chunk); unsafe.add(chunk);
                RadarAddonMod.LOGGER.info("City chunk {}: larger lava pond filled as land ({} blocks); water scenery omitted, construction continues", chunk, blocks);
            }
        }
        return new CampaignCityPondStep(false, result.writes());
    }

    /** Permanent refusal omits the affected chunk's scenery while ordinary city construction continues. */
    CampaignCityPondStep omitScenery(long chunk, String why, int writes) {
        dependencies.release();
        if (unsafe.add(chunk)) RadarAddonMod.LOGGER.warn("City landscape chunk {} omitted unsafe scenery: {}. Roads/buildings continue; /campaign cities pond <city> can repair a selected eligible pond.", chunk, why);
        ready.add(chunk);
        return new CampaignCityPondStep(true, writes);
    }

    /** -1 fill as land within the tick budget, 0 wait for enough remaining budget, 1 convert the complete small pond this tick. */
    static int automaticDecision(int blocks, int remaining, int configured) {
        if (blocks > MAX_AUTOMATIC_BLOCKS || blocks < 1 || 2 * blocks > configured) return -1;
        return 2 * blocks <= remaining ? 1 : 0;
    }

    private static boolean scenery(boolean nature, boolean embankment, BlockState want) {
        return nature || embankment || want.is(BlockTags.LOGS) || want.is(BlockTags.LEAVES) || waterPlant(want) || want.is(Blocks.WATER);
    }

    boolean unsafe(long chunk) { return unsafe.contains(chunk); }

    boolean skipScenery(long chunk, boolean nature, boolean embankment, BlockState want) {
        return unsafe.contains(chunk) && scenery(nature, embankment, want);
    }

    static boolean waterPlant(BlockState state) {
        return state.is(Blocks.LILY_PAD) || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS)
                || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT);
    }

    /** The snapshot may be old: water plants need real water and their vanilla support check at the actual write. */
    static boolean waterSupport(ServerLevel level, BlockPos pos, BlockState want, BlockState current) {
        if (!waterPlant(want)) return true;
        // Sugar cane's native support test reads its four horizontal neighbours. Never let that test request a chunk.
        if (want.is(Blocks.SUGAR_CANE) && !loadedArea(level, pos.getX() - 1, pos.getZ() - 1, pos.getX() + 1, pos.getZ() + 1)) return false;
        if (want.is(Blocks.LILY_PAD) && !level.getFluidState(pos.below()).is(FluidTags.WATER)) return false;
        if (!want.is(Blocks.LILY_PAD) && !want.is(Blocks.SUGAR_CANE) && !current.getFluidState().is(FluidTags.WATER)) return false;
        return want.canSurvive(level, pos);
    }

    private static boolean loadedArea(ServerLevel level, int minX, int minZ, int maxX, int maxZ) {
        for (int x = minX >> 4; x <= maxX >> 4; x++) for (int z = minZ >> 4; z <= maxZ >> 4; z++)
            if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    /** A planned block may follow pond preparation, without reviving a previously mined finished decoration. */
    static boolean preparedPondBlock(CampaignRoadJournal journal, long key, BlockState current) {
        if ((!current.is(Blocks.WATER) && !current.is(Blocks.DIRT)) || !journal.placed.containsKey(key) || !journal.prior.containsKey(key)) return false;
        return Block.stateById(journal.placed.get(key)).getBlock() == current.getBlock()
                && Block.stateById(journal.prior.get(key)).getFluidState().is(FluidTags.LAVA);
    }

    /** OP command: one aimed pond in a specified already sited city, never a world-wide/automatic old-save sweep. */
    static int repair(CommandSourceStack source, int city) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        if (!source.hasPermission(2) || level.dimension() != Level.OVERWORLD) return fail(source, "请在主世界由 OP 执行");
        CampaignCityData data = CampaignCityData.get(level);
        if (city < 0 || city >= CampaignCityData.SLOTS || (data.state[city] != CampaignCityData.BUILDING && data.state[city] != CampaignCityData.BUILT)
                || CampaignCityBuild.undoing(city)) return fail(source, "该城市尚未开建、不存在或正在撤销，请先 /campaign cities status 查看编号");
        try {
            if (CityPondIntentStore.load(CampaignCityPondIntents.file(level, city), CampaignCityPondIntents.identity(level, city)).pending() != null)
                return fail(source, "该城还有已记录的整池填土任务；请先让其续建完成，或执行该城 undo");
        } catch (IOException failure) { return fail(source, "该城填土记录无法读取，已保留原文件：" + failure.getMessage()); }
        var eye = player.getEyePosition(0);
        var end = eye.add(player.getViewVector(0).scale(12));
        if (!loadedArea(level, (int) Math.floor(Math.min(eye.x, end.x)), (int) Math.floor(Math.min(eye.z, end.z)),
                (int) Math.floor(Math.max(eye.x, end.x)), (int) Math.floor(Math.max(eye.z, end.z))))
            return fail(source, "瞄准路径经过未加载区块，请靠近后重试");
        HitResult hit = player.pick(12, 0, true);
        if (hit.getType() != HitResult.Type.BLOCK || !(hit instanceof BlockHitResult block)) return fail(source, "请在 12 格内瞄准要修复的岩浆池或其荷叶");
        BlockPos pos = block.getBlockPos();
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return fail(source, "目标区块尚未加载");
        if (waterPlant(level.getBlockState(pos)) && !level.getFluidState(pos).is(FluidTags.LAVA)) pos = pos.below();
        CampaignRoadJournal journal = CampaignCityBuild.journal(level, city);
        CampaignCityPondLevel world = new CampaignCityPondLevel(level, journal, new CampaignRoadGround(level), data.x[city], data.z[city], data.radius[city] + CityFarms.OUT);
        CityPond pond = CityPondSafety.inspect(world, new CityPondPos(pos.getX(), pos.getY(), pos.getZ()));
        CityPondApplied result = CityPondSafety.apply(world, pond);
        if (result.writes() > 0) journal.save(level.getServer());
        if (result.status() != CityPondStatus.READY) return fail(source, "池塘未转水：" + reason(result.status()) + "（不强载区块；不扩大到城外）");
        int count = result.watered();
        source.sendSuccess(() -> Component.literal("城 " + city + " 的选定池塘已把 " + count + " 格连通岩浆转为水，包含池底及流动岩浆；已加入该城 undo 记录"), true);
        return count;
    }

    private static int fail(CommandSourceStack source, String text) { source.sendFailure(Component.literal(text)); return 0; }

    private static String reason(CityPondStatus status) {
        return switch (status) {
            case NO_LAVA -> "瞄准处不是岩浆";
            case UNLOADED -> "相连池塘或边缘区块尚未加载，请靠近后重试";
            case OUTSIDE -> "相连岩浆超出城市景观范围或单池 32 格/深 16 格范围";
            case PROTECTED -> "相连岩浆包含受保护位置";
            case TOO_LARGE -> "连通岩浆超过 1024 格上限";
            case OTHER_FLUID -> "接触未知第三方液体，未将其当作水";
            case CHANGED -> "预检后地形发生变化";
            case WRITE_FAILED -> "写入失败；已处理部分保留为安全填土/水并记入 undo";
            default -> status.name();
        };
    }

}
