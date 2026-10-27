package com.yourname.radaraddon.client.observer.replay;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.observer.ObserverTarget;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Local visual recorder. All world reads stay on the client thread; only immutable data reaches disk IO. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ReplayRecorder {
    private static final Map<Long, ReplayBodyCapture> BODIES = new LinkedHashMap<>();
    private static final List<ReplayFrame> FRAMES = new ArrayList<>();
    private static final Map<BlockState, String> STATES = new HashMap<>();
    /** Kind palette: one String per entity type (not a new String per shot per frame). */
    private static final Map<Object, String> KINDS = new HashMap<>();
    /** Projectiles of the previous sample (for disappearance events) and every UUID recorded so far (v3 table). */
    private static final Map<UUID, ReplayProjectile> LAST_SHOTS = new HashMap<>();
    private static final Set<UUID> MUNITIONS = new HashSet<>();
    private static ClientLevel level;
    private static long recordingTick, lastTick, lastModelTick, startedAt, estimatedBytes;
    private static int capturedBlocks, modelCursor, materialCursor;
    private static Path gameDir;
    private static String dimension, mapKey;
    private static volatile String message = "未录制";
    private static volatile CompletableFuture<Path> save = CompletableFuture.completedFuture(null);
    private static volatile boolean savePending;
    private static ReplayClip failedClip;

    private ReplayRecorder() {}

    public static boolean start(ClientLevel world) {
        if (level != null || savePending || !save.isDone() || world == null || !VsPhysics.isLiveLevel(world)) return false;
        if (failedClip != null) {
            message = "上次保存失败，先重试保存或明确丢弃后再录制";
            return false;
        }
        clearData();
        level = world; recordingTick = -1; lastTick = -2; lastModelTick = Long.MIN_VALUE;
        startedAt = System.currentTimeMillis(); gameDir = Minecraft.getInstance().gameDirectory.toPath();
        dimension = world.dimension().location().toString(); message = "录制中：仅客户端可见载具/弹药，最长 10 分钟";
        mapKey = com.yourname.radaraddon.client.worldmap.WorldMapEngine.replayMapKey(Minecraft.getInstance());
        return true;
    }

    public static boolean isRecording() { return level != null; }
    public static String status() { return message; }
    public static CompletableFuture<Path> lastSave() { return save; }
    public static long durationMillis() { return FRAMES.isEmpty() ? 0 : FRAMES.get(FRAMES.size() - 1).timeMillis(); }

    /** Server time packets may move ClientLevel.gameTime backwards, even during normal play.
     * Count simulation callbacks instead: START advances once, the controller captures at END.
     * Paused single-player time and duplicate capture calls cannot advance the recording. */
    @SubscribeEvent public static void recordingClock(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START && level != null && !Minecraft.getInstance().isPaused()) recordingTick++;
    }

    /** Caller may invoke every client tick. Sampling is capped at 10 Hz and never changes simulation state. */
    public static void captureTick(ClientLevel world, List<ObserverTarget> visible) {
        if (level == null) return;
        if (world != level || !VsPhysics.isLiveLevel(world)) { finish("世界已切换/离开，自动保存"); return; }
        if (Minecraft.getInstance().isPaused() || recordingTick < 0) return;
        long tick = recordingTick;
        if (tick == lastTick) return;
        // Geometry is incrementally sampled at most once per tick, even if two callers share this API.
        try {
            if (tick != lastModelTick) { lastModelTick = tick; captureModels(world); }
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[ObserverReplay] appearance capture stopped", e);
            finish("外观采样异常，已保存此前数据：" + e.getClass().getSimpleName()); return;
        }
        if (tick - lastTick < 2) return;
        long millis = tick * 50L;
        if (millis > ReplayLimits.MAX_DURATION_MS || FRAMES.size() >= ReplayLimits.MAX_FRAMES) { finish("达到 10 分钟录制上限，自动保存"); return; }
        lastTick = tick;
        try {
            Map<Long, ObserverTarget> wanted = new LinkedHashMap<>();
            if (visible != null) for (ObserverTarget target : visible) {
                if (target != null && target.valid()) wanted.putIfAbsent(target.shipId(), target);
                if (wanted.size() > ReplayLimits.MAX_BODIES) { finish("同屏载具超过 128，已保存此前录像"); return; }
            }
            List<ReplayPose> poses = new ArrayList<>();
            for (ObserverTarget target : wanted.values()) {
                long id = target.shipId();
                Object ship = VsPhysics.loadedShipById(world, id);
                if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, world)) continue;
                ReplayBodyCapture body = BODIES.get(id);
                if (body == null) {
                    if (BODIES.size() == ReplayLimits.MAX_BODIES) { finish("累计载具达到 128，自动保存"); return; }
                    AABB bounds = VsPhysics.localBounds(ship);
                    if (!validBounds(bounds)) continue;
                    body = new ReplayBodyCapture(target, bounds);
                    BODIES.put(id, body); estimatedBytes += 2048;
                }
                Vec3 p = VsPhysics.pointToWorld(ship, body.anchor, true);
                Vec3 x = VsPhysics.pointToWorld(ship, body.anchor.add(1, 0, 0), true);
                Vec3 y = VsPhysics.pointToWorld(ship, body.anchor.add(0, 1, 0), true);
                Vec3 z = VsPhysics.pointToWorld(ship, body.anchor.add(0, 0, 1), true);
                if (!worldPosition(p) || !finite(x) || !finite(y) || !finite(z)) continue;
                Vec3 ax = x.subtract(p), ay = y.subtract(p), az = z.subtract(p);
                double det = ax.dot(ay.cross(az));
                if (!Double.isFinite(det) || det < 1e-9 || ax.lengthSqr() > 10000 || ay.lengthSqr() > 10000 || az.lengthSqr() > 10000) continue;
                poses.add(new ReplayPose(id, vec(p), vec(ax), vec(ay), vec(az)));
            }
            List<ReplayProjectile> shots = new ArrayList<>();
            Map<UUID, ReplayProjectile> present = new HashMap<>();
            int inspected = 0, newMunitions = 0;
            for (Entity e : world.entitiesForRendering()) {
                if (++inspected > 16_384) { finish("可见实体扫描达到预算，已保存此前录像"); return; }
                if (!e.isAlive() || e.isRemoved() || !(e instanceof Projectile)) continue;
                Vec3 p = e.position(); if (!worldPosition(p)) continue;
                if (shots.size() == ReplayLimits.MAX_PROJECTILES) { finish("同屏弹药超过 256，已保存此前录像"); return; }
                String kind = KINDS.get(e.getType());
                if (kind == null) {
                    if (KINDS.size() >= ReplayLimits.MAX_KINDS) { finish("弹药种类达到 256，已保存此前录像"); return; }
                    kind = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
                    KINDS.put(e.getType(), kind);
                }
                UUID id = e.getUUID();
                if (!MUNITIONS.contains(id)) {
                    if (MUNITIONS.size() + newMunitions >= ReplayLimits.MAX_MUNITIONS) { finish("累计弹药达到上限，已保存此前录像"); return; }
                    newMunitions++;
                }
                ReplayProjectile shot = new ReplayProjectile(id, kind, vec(p), velocity(e));
                if (present.putIfAbsent(id, shot) == null) shots.add(shot);
            }
            List<ReplayVanish> vanished = new ArrayList<>();
            for (ReplayProjectile last : LAST_SHOTS.values())   // only "no longer seen"; never a claimed hit
                if (!present.containsKey(last.id()) && vanished.size() < ReplayLimits.MAX_PROJECTILES)
                    vanished.add(new ReplayVanish(last.id(), last.kind(), last.position()));
            long bytes = ReplayLimits.FRAME_BYTES + poses.size() * ReplayLimits.POSE_BYTES + shots.size() * ReplayLimits.SHOT_BYTES
                    + vanished.size() * ReplayLimits.VANISH_BYTES + newMunitions * ReplayLimits.MUNITION_BYTES;
            if (estimatedBytes + bytes > ReplayLimits.MAX_MEMORY_BYTES) { finish("达到 96 MiB 录像内存预算，自动保存"); return; }
            estimatedBytes += bytes;
            for (ReplayProjectile shot : shots) MUNITIONS.add(shot.id());
            LAST_SHOTS.clear(); LAST_SHOTS.putAll(present);
            FRAMES.add(new ReplayFrame(millis, poses, shots, vanished));
            message = String.format(Locale.ROOT, "录制 %d:%02d · 载具 %d · 可见弹药 %d · 初始外观块 %d", millis / 60000, millis / 1000 % 60, poses.size(), shots.size(), capturedBlocks);
            if (millis == ReplayLimits.MAX_DURATION_MS) finish("达到 10 分钟录制上限，自动保存");
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[ObserverReplay] capture stopped", e);
            finish("采样异常，已保存此前数据：" + e.getClass().getSimpleName());
        }
    }

    public static CompletableFuture<Path> stop() { return finish("用户停止录制"); }
    public static CompletableFuture<Path> stop(String reason) { return finish(reason); }

    /** Failed clips are retained instead of silently discarded. UI may expose retry and explicit discard. */
    public static CompletableFuture<Path> retrySave() {
        if (failedClip == null || savePending || !save.isDone()) return save;
        ReplayClip clip = failedClip; failedClip = null;
        return submit(clip);
    }
    public static boolean hasFailedSave() { return failedClip != null; }
    public static void discardFailedSave() { if (!savePending && save.isDone()) { failedClip = null; message = "已丢弃未保存录像"; } }

    private static CompletableFuture<Path> finish(String reason) {
        if (level == null) return save;
        List<ReplayBody> bodies = new ArrayList<>();
        for (ReplayBodyCapture body : BODIES.values()) bodies.add(body.snapshot());
        ReplayClip clip = new ReplayClip(ReplayLimits.VERSION, dimension, startedAt, reason, bodies, FRAMES, mapKey);
        level = null; clearData();
        return submit(clip);
    }

    private static CompletableFuture<Path> submit(ReplayClip clip) {
        message = "正在后台保存录像…";
        savePending = true;
        save = ReplayIO.saveAsync(gameDir, clip);
        save.whenComplete((path, error) -> Minecraft.getInstance().execute(() -> {
            if (error == null) message = "录像已保存：" + path.getFileName() + "（" + clip.stopReason() + "）";
            else {
                failedClip = clip;
                Throwable cause = error.getCause() != null ? error.getCause() : error;
                message = "录像保存失败，数据仍保留可重试：" + cause.getMessage();
                RadarAddonMod.LOGGER.warn("[ObserverReplay] save failed", error);
            }
            savePending = false;
            if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.displayClientMessage(Component.literal(message), false);
        }));
        return save;
    }

    private static void clearData() {
        BODIES.clear(); FRAMES.clear(); STATES.clear(); KINDS.clear(); LAST_SHOTS.clear(); MUNITIONS.clear();
        capturedBlocks = 0; modelCursor = materialCursor = 0; estimatedBytes = 0;
    }

    /** Estimated retained heap of the recording so far (bytes), against MAX_MEMORY_BYTES. */
    public static long estimatedBytes() { return estimatedBytes; }

    /** Client tick-to-tick motion in blocks per second; a teleport-sized jump is stored as 0 (unknown), not guessed. */
    private static ReplayVec3 velocity(Entity e) {
        double x = (e.getX() - e.xo) * 20, y = (e.getY() - e.yo) * 20, z = (e.getZ() - e.zo) * 20;
        boolean plausible = Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Math.abs(x) <= ReplayLimits.MAX_SPEED && Math.abs(y) <= ReplayLimits.MAX_SPEED && Math.abs(z) <= ReplayLimits.MAX_SPEED;
        return plausible ? new ReplayVec3(x, y, z) : new ReplayVec3(0, 0, 0);
    }

    private static void captureModels(ClientLevel world) {
        if (BODIES.isEmpty()) return;
        capturePendingMaterials(world);
        List<ReplayBodyCapture> pending = new ArrayList<>();
        for (ReplayBodyCapture b : BODIES.values()) if (!b.done()) pending.add(b);
        if (pending.isEmpty()) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int spent = 0, index = Math.floorMod(modelCursor++, pending.size());
        while (spent < ReplayLimits.SCAN_CELLS_PER_TICK && !pending.isEmpty()) {
            ReplayBodyCapture body = pending.get(index % pending.size());
            int allotment = Math.min(128, ReplayLimits.SCAN_CELLS_PER_TICK - spent);
            boolean waiting = false;
            for (int n = 0; n < allotment && !body.done(); n++) {
                spent++;
                if (capturedBlocks >= ReplayLimits.MAX_BLOCKS || estimatedBytes > ReplayLimits.MAX_MEMORY_BYTES - 4096) {
                    body.capped = true; body.error = "全局外观/内存预算已满"; break;
                }
                long cell = body.cursor;
                int y = (int) (cell % body.ny);
                int x = (int) (cell / body.ny % body.nx);
                int z = (int) (cell / body.ny / body.nx);
                pos.set(body.minX + x, body.minY + y, body.minZ + z);
                LevelChunk chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null) {
                    if (body.missingSinceTick == Long.MIN_VALUE) body.missingSinceTick = recordingTick;
                    if (recordingTick - body.missingSinceTick < ReplayLimits.GEOMETRY_SYNC_GRACE_TICKS) {
                        // Streaming the remote ship often trails its pose. Do not permanently skip that hull yet.
                        body.waitingForChunks = true; waiting = true; break;
                    }
                    body.waitingForChunks = false; body.missingCells++; body.cursor++; continue;
                }
                body.waitingForChunks = false;
                body.cursor++;
                if (world.isOutsideBuildHeight(pos)) { body.missingCells++; continue; }
                BlockState state = chunk.getBlockState(pos);
                if (state.isAir()) continue;
                String encoded = STATES.get(state);
                if (encoded == null) {
                    encoded = NbtUtils.writeBlockState(state).toString();
                    if (encoded.getBytes(StandardCharsets.UTF_8).length > 1024) { body.error = "方块状态超过编码上限"; break; }
                    if (STATES.size() < 4096) STATES.put(state, encoded);
                }
                Map<String, String> materials = ReplayAppearanceCapture.isCopycat(state)
                        ? ReplayAppearanceCapture.capture(state, chunk.getBlockEntities().get(pos)) : Map.of();
                long materialBytes = ReplayAppearanceCapture.retainedBytes(materials);
                if (estimatedBytes + materialBytes + 160L + encoded.length() * 4L > ReplayLimits.MAX_MEMORY_BYTES) {
                    body.capped = true; body.error = "外观材质内存预算已满"; break;
                }
                if (materials.isEmpty() && ReplayAppearanceCapture.isCopycat(state)) {
                    body.materialRetries.add(body.blocks.size()); body.missingMaterials++;
                    body.materialRetryUntil = recordingTick + ReplayLimits.GEOMETRY_SYNC_GRACE_TICKS;
                }
                body.blocks.add(new ReplayBlock(x, y, z, encoded, materials)); capturedBlocks++;
                estimatedBytes += 160L + encoded.length() * 4L + materialBytes;
                if (body.blocks.size() >= ReplayLimits.MAX_BLOCKS_PER_BODY) body.capped = true;
            }
            if (body.done() || waiting) { pending.remove(index % pending.size()); if (pending.isEmpty()) break; }
            else index++;
        }
    }

    /** Block states can arrive before their BE material update. Retry only already captured shells, with a fixed budget. */
    private static void capturePendingMaterials(ClientLevel world) {
        int budget = 64;
        long deadline = System.nanoTime() + 1_000_000;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<ReplayBodyCapture> bodies = new ArrayList<>(BODIES.values());
        int start = Math.floorMod(materialCursor++, bodies.size());
        for (int offset = 0; offset < bodies.size(); offset++) {
            ReplayBodyCapture body = bodies.get((start + offset) % bodies.size());
            if (recordingTick > body.materialRetryUntil) { body.materialRetries.clear(); continue; }
            int pending = Math.min(16, body.materialRetries.size());
            while (pending-- > 0 && budget-- > 0) {
                int index = body.materialRetries.removeFirst();
                ReplayBlock cell = body.blocks.get(index);
                pos.set(body.minX + cell.x(), body.minY + cell.y(), body.minZ + cell.z());
                LevelChunk chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                BlockState current = chunk == null ? null : chunk.getBlockState(pos);
                // Do not apply paint from a later replacement block to the recorded shell.
                if (current != null && !cell.state().equals(NbtUtils.writeBlockState(current).toString())) continue;
                Map<String, String> materials = current == null ? Map.of()
                        : ReplayAppearanceCapture.capture(current, chunk.getBlockEntities().get(pos));
                long bytes = ReplayAppearanceCapture.retainedBytes(materials);
                if (materials.isEmpty() || estimatedBytes + bytes > ReplayLimits.MAX_MEMORY_BYTES) body.materialRetries.addLast(index);
                else {
                    body.blocks.set(index, new ReplayBlock(cell.x(), cell.y(), cell.z(), cell.state(), materials));
                    estimatedBytes += bytes; body.missingMaterials--;
                }
                if (System.nanoTime() >= deadline) return;
            }
            if (budget <= 0) return;
        }
    }

    private static boolean validBounds(AABB b) {
        return b != null && finite(b.getCenter()) && b.getXsize() > 0 && b.getYsize() > 0 && b.getZsize() > 0
                && b.getXsize() <= 4096 && b.getYsize() <= 4096 && b.getZsize() <= 4096
                && Math.abs(b.minX) < 2_000_000_000 && Math.abs(b.maxX) < 2_000_000_000
                && Math.abs(b.minY) < 2_000_000_000 && Math.abs(b.maxY) < 2_000_000_000
                && Math.abs(b.minZ) < 2_000_000_000 && Math.abs(b.maxZ) < 2_000_000_000;
    }
    private static boolean finite(Vec3 p) { return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z); }
    private static boolean worldPosition(Vec3 p) { return finite(p) && Math.abs(p.x) <= ReplayLimits.MAX_WORLD_COORD && Math.abs(p.y) <= ReplayLimits.MAX_WORLD_COORD && Math.abs(p.z) <= ReplayLimits.MAX_WORLD_COORD; }
    private static ReplayVec3 vec(Vec3 p) { return new ReplayVec3(p.x, p.y, p.z); }
}
