package com.yourname.radaraddon.client.director;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DirectorRecorder {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmssSSS");
    private static final int MAX_TICKS = 6000;
    private static DirectorScene active;
    private static CaptureWriter draining;
    private static String lastResult = "当前没有录制";
    private static long gameTime;
    private static boolean notify;

    private DirectorRecorder() {}

    static boolean busy() { return active != null || draining != null; }
    static boolean recording() { return active != null; }

    static String start(String name) {
        if (busy()) return status();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !VsPhysics.isLiveLevel(mc.level)) return "进入游戏世界后再录制";
        if (!name.matches("[\\p{L}\\p{N}_-]{0,32}")) return "名称限 32 个汉字、字母、数字、下划线或短横线";
        String id = "take_" + STAMP.format(LocalDateTime.now()) + "_" + UUID.randomUUID().toString().substring(0, 6)
                + (name.isEmpty() ? "" : "_" + name);
        CaptureWriter writer = new CaptureWriter(DirectorFiles.root().resolve("takes"), id,
                mc.level.dimension().location().toString());
        DirectorScene scene = new DirectorScene(mc.level, mc.player, writer);
        DirectorHulls.start(id);
        try {
            DirectorAnchorClient.begin();
            scene.bodies.start(scene);
            gameTime = mc.level.getGameTime();
            scene.sample(mc.player);
            DirectorAnchorClient.record(scene.center);
            writer.start();
        } catch (RuntimeException failure) {
            DirectorAnchorClient.release();
            scene.bodies.stop(scene);
            DirectorHulls.finish();
            throw failure;
        }
        active = scene;
        notify = true;
        return "录制开始 " + id + "，最长 5 分钟，/director mark 可加书签";
    }

    static String stop() {
        if (active == null) {
            if(!DirectorClient.ownsCamera()) DirectorAnchorClient.release();
            return status();
        }
        finish();
        return "录制停止，正在保存 " + draining.summary();
    }

    private static void finish() {
        DirectorAnchorClient.release("record-stop");
        var bodies = active.bodies;
        bodies.stop(active);
        draining = active.writer;
        active = null;
        DirectorHulls hulls = DirectorHulls.finish();
        draining.finish(out -> {
            if (hulls != null) hulls.write(out);
            bodies.write(out);
        });
    }

    static String status() {
        if (active != null) return "录制中 " + active.writer.summary();
        if (draining != null) return "保存中 " + draining.summary();
        return lastResult;
    }

    static String mark(String tag) {
        var scene = active;
        var mc = Minecraft.getInstance();
        if (scene == null || !scene.valid(mc.level, mc.player)) return "请先开始录制";
        if (tag.length() > 128) return "书签限 128 字";
        var p = scene.worldPosition(mc.player, VsPhysics.clientCarrier(mc.player));
        if (!Double.isFinite(p.x + p.y + p.z)) return "当前坐标无效";
        boolean queued = scene.writer.event(new CaptureEvent(scene.tick, "MANUAL_MARK", out -> {
            out.name("tag").value(tag);
            CaptureEvent.vector(out, "pos", p.x, p.y, p.z);
        }));
        return queued ? "已标记 " + scene.tick + " tick " + tag : "事件队列已满，书签未保存";
    }

    static void tick() {
        var scene = active;
        if (scene != null) {
            var mc = Minecraft.getInstance();
            try {
                if (scene.writer.done || !scene.valid(mc.level, mc.player)) {
                    finish();
                } else if (!mc.isPaused() && mc.level.getGameTime() != gameTime) {
                    gameTime = mc.level.getGameTime();
                    scene.sample(mc.player);
                    DirectorAnchorClient.record(scene.center);
                    if (scene.tick + 1 >= MAX_TICKS) finish();
                }
            } catch (RuntimeException failure) {
                RadarAddonMod.LOGGER.error("[Director] stopped sampling {}", scene.writer.id, failure);
                if (active != null) finish();
                DirectorClient.tell("采样中断，正在保留已录内容，" + failure.getMessage());
            }
        }
        if (draining != null && draining.done) {
            var result = draining;
            draining = null;
            if (result.failure == null) {
                lastResult = "已保存到 director/takes/ " + result.summary();
                RadarAddonMod.LOGGER.info("[Director] {}", lastResult);
            } else {
                lastResult = "保存失败 " + result.id + "，" + result.failure.getMessage();
                RadarAddonMod.LOGGER.error("[Director] failed to write {}", result.id, result.failure);
            }
            if (notify) DirectorClient.tell(lastResult);
        }
    }

    static void logout() {
        notify = false;
        if (active != null) finish();
        // Minecraft.destroy can call System.exit after disconnect, even with a non-daemon writer.
        if (draining != null && !draining.awaitLogout())
            RadarAddonMod.LOGGER.warn("[Director] disk writer still draining after logout: {}", draining.id);
    }

    static void sound(String path, float volume, float pitch) {
        var scene = active;
        if (scene == null || path.isBlank() || path.length() > 128 || !Float.isFinite(volume + pitch)) return;
        scene.writer.event(new CaptureEvent(scene.tick, "SOUND", out ->
                out.name("path").value(path).name("volume").value(volume).name("pitch").value(pitch)));
    }

    public static void munition(ClientLevel level, MunitionSnapshot row) {
        var scene = active;
        if (scene != null && level == scene.level && Minecraft.getInstance().isSameThread()) {
            scene.ammo.update(row, scene.center);
        }
    }

    public static void impact(ClientLevel level, UUID id, double x, double y, double z) {
        var scene = active;
        if (scene != null && level == scene.level && Minecraft.getInstance().isSameThread()) {
            scene.ammo.hit(scene.tick, id, x, y, z);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        var scene = active;
        if (scene == null || event.getLevel() != scene.level
                || !Minecraft.getInstance().isSameThread()) return;
        if (event.getEntity() instanceof Projectile projectile) scene.ammo.joined(projectile, scene.center);
        else {
            scene.observeSoldier(event.getEntity());
            scene.bodies.join(event.getEntity());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void contact(ProjectileImpactEvent event) {
        if (!event.getEntity().level().isClientSide()) return;
        var scene = active;
        if (scene == null || event.getEntity().level() != scene.level || !Minecraft.getInstance().isSameThread()
                || event.getRayTraceResult().getType() == HitResult.Type.MISS
                || event.getImpactResult() == ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE
                || event.getImpactResult() == ProjectileImpactEvent.ImpactResult.SKIP_ENTITY) return;
        var p = event.getRayTraceResult().getLocation();
        scene.ammo.hit(scene.tick, event.getEntity().getUUID(), p.x, p.y, p.z);
    }
}
