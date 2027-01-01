package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignStrikeSites;
import com.yourname.radaraddon.campaign.city.CityPlan;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 侦察照片冲洗：服务端线程每 tick 采 ≤ {@link StrikeConfig#PHOTO_CHUNKS_PER_TICK} 个已加载区块，
 * 然后交给单个守护工作线程等城市重规划、栅格化、渲染、编码；完成后由服务端线程取回。
 * 静态状态在停服时 {@link #clear()}（代数加一，在途任务结果作废）。
 */
public final class StrikePhotoService {

    private static final List<StrikePhotoJob> JOBS = new ArrayList<>();
    private static final ConcurrentLinkedQueue<StrikePhotoJob> DONE = new ConcurrentLinkedQueue<>();
    private static volatile int generation;
    private static ExecutorService exec;

    private StrikePhotoService() {}

    private static synchronized ExecutorService exec() {
        if (exec == null) {
            exec = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "radaraddon-strike-photo");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
        }
        return exec;
    }

    public static boolean busy(UUID contractId) {
        for (StrikePhotoJob j : JOBS) if (j.contractId.equals(contractId)) return true;
        return false;
    }

    public static boolean idle() {
        return JOBS.isEmpty() && DONE.isEmpty();
    }

    /** 服务端线程。 */
    public static void request(ServerLevel overworld, UUID companyId, UUID contractId, StrikeTarget t, long startTick) {
        if (overworld == null || t == null || busy(contractId)) return;
        StrikePhotoInput in = new StrikePhotoInput(t.frameSize, t.frameX0, t.frameZ0);
        in.target = t;
        in.seed = t.seed;
        in.filmCode = t.filmCode();
        in.dateText = "DAY " + (startTick / 24000L + 1);
        if (t.slot < 0) {
            JOBS.add(new StrikePhotoJob(generation, companyId, contractId, t, in, null, null, overworld.getSeaLevel()+2));
            return;
        }
        var heights = CampaignStrikeSites.heights(overworld, t.slot);
        java.util.concurrent.CompletableFuture<CityPlan> plan = null;
        try {
            plan = CampaignStrikeSites.replan(overworld, t.slot);
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[Strike] replan of town slot {} for a recon photo failed: {}", t.slot, e.toString());
        }
        try {
            int[] top = CampaignStrikeSites.journalTops(overworld, t.slot, t.frameX0, t.frameZ0, t.frameSize);
            System.arraycopy(top, 0, in.townTop, 0, Math.min(top.length, in.townTop.length));
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[Strike] town slot {} build journal not read for a recon photo: {}", t.slot, e.toString());
        }
        int ground = overworld.getSeaLevel() + 2;
        StrikePhotoJob job = new StrikePhotoJob(generation, companyId, contractId, t, in, heights, plan, ground);
        job.planNote = plan == null ? "no plan (" + CampaignStrikeSites.planStatus(overworld, t.slot) + ")" : "plan requested";
        JOBS.add(job);
    }

    /** 服务端线程，每 tick。 */
    public static void tick(MinecraftServer server) {
        if (JOBS.isEmpty() && DONE.isEmpty()) return;
        ServerLevel ow = server.overworld();
        for (StrikePhotoJob j : JOBS) {
            if (j.stage != 0) continue;
            // 一 tick 只推进一个任务，最多 PHOTO_CHUNKS_PER_TICK 个区块格
            if (j.collector.step(ow, StrikeConfig.PHOTO_CHUNKS_PER_TICK)) {
                j.stage = 1;
                exec().execute(() -> compose(j));
            }
            break;
        }
        StrikePhotoJob d;
        while ((d = DONE.poll()) != null) {
            JOBS.remove(d);
            if (d.generation != generation) continue;
            if (!com.yourname.radaraddon.company.DailyOrders.photo(server, d)) StrikeOps.photoReady(server, d);
        }
    }

    /** 工作线程。 */
    static void compose(StrikePhotoJob j) {
        try {
            StrikePhotoInput in = j.input;
            if (j.heights != null) {
                StrikePhotoRaster.terrain(in, j.heights::ground, j.heights::water);
            } else {
                java.util.Arrays.fill(in.ground, j.fallbackGround);
            }
            if (j.plan != null) {
                try {
                    CityPlan plan = j.plan.get(StrikeConfig.PHOTO_PLAN_WAIT_MS, TimeUnit.MILLISECONDS);
                    if (plan != null) {
                        com.yourname.radaraddon.campaign.CampaignStrikeRaster.rasterizePlan(plan, in);
                        j.housesDrawn = true;
                        j.planNote = "plan " + plan.houses.size() + " houses, centre " + plan.cx + "," + plan.cz + " r " + plan.radius;
                    } else {
                        j.planNote = "replan gave no plan";
                    }
                } catch (TimeoutException e) {
                    j.planNote = "replan timed out";
                    RadarAddonMod.LOGGER.warn("[Strike] town slot {} replan took over {} ms; recon photo without houses", j.target.slot,
                            StrikeConfig.PHOTO_PLAN_WAIT_MS);
                } catch (Exception e) {
                    j.planNote = "replan failed: " + e;
                    RadarAddonMod.LOGGER.warn("[Strike] town slot {} replan failed; recon photo without houses", j.target.slot, e);
                }
            }
            StrikePhotoRaster.journal(in);   // what the town really wrote (any planner version) over the plan
            j.stats = in.stats();
            byte[] idx = StrikePhotoRenderer.render(in);
            byte[] packed = StrikePhotoCodec.encode(idx, in.size);
            if (packed.length > StrikeConfig.PHOTO_MAX_BYTES) {
                j.error = "photo " + packed.length + " bytes over " + StrikeConfig.PHOTO_MAX_BYTES;
            } else {
                j.packed = packed;
            }
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.error("[Strike] recon photo for contract {} failed", j.contractId, t);
            j.error = t.toString();
        } finally {
            j.stage = 2;
            DONE.add(j);
        }
    }

    /** 停服：丢弃全部任务（下次开服 PENDING 的合同会重拍）。 */
    public static void clear() {
        generation++;
        JOBS.clear();
        DONE.clear();
    }
}
