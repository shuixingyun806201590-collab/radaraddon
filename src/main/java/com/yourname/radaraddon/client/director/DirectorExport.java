package com.yourname.radaraddon.client.director;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import java.nio.file.Path;

/** Main client thread. Apply one recorded source instant to the ordinary viewport, then read it exactly once. */
final class DirectorExport {
    private final Minecraft mc;
    private final ClientLevel level;
    private final DirectorOutput output;
    private DirectorPlayback playback;
    private Entity previous;
    private CameraType previousType;
    private boolean previousHud, owns, cancelled, finished;
    private PeriscopeCameraEntity lens;
    private DirectorCamera solver;
    private DirectorPose pose;
    private net.minecraft.world.phys.Vec3 focus;
    private boolean anchorReleased;
    private long lastProgress=System.nanoTime();
    private int segment, frame, warmup, skipped;
    private int tracedSegment = -1, tracedFrame = -1;
    private boolean applied, drawn, eligible;
    private String problem;

    DirectorExport(Path file, Minecraft mc) {
        if (!VsPhysics.isLiveLevel(mc.level) || mc.player == null) throw new IllegalStateException("请先进入录制所在世界");
        this.mc = mc;
        level = mc.level;
        output = new DirectorOutput(file, mc.getResourceManager());
        Thread worker = new Thread(output, "radaraddon-director-export");
        worker.setDaemon(true);
        worker.start();
    }

    boolean ownsCamera() { return owns; }
    DirectorPose pose() { return pose; }
    void cameraApplied() { applied = true; }
    boolean hideLive(net.minecraft.world.entity.Entity e) { return playback != null && playback.hideLive(e); }

    String status() {
        if (cancelled) return "导出收尾中";
        if (!output.ready) return "正在加载轨迹";
        if (finished) return "正在写入原声和清单";
        return "导出第 " + (segment + 1) + "/" + output.plan.shots().size() + " 段，第 " + frame + " 帧";
    }

    boolean poll() {
        if (!cancelled && (mc.level != level || mc.player == null || mc.player.isRemoved() || !mc.player.isAlive())) cancel();
        if (!cancelled && !finished) {
            var failure=DirectorAnchorClient.failure();
            if(failure!=null) failed(new IllegalStateException(failure));
            else if(System.nanoTime()-lastProgress>60_000_000_000L)
                failed(new IllegalStateException("超过 60 秒未写帧，已释放镜头和临时保活"));
        }
        if (!output.done) return false;
        release();
        if (problem != null) DirectorClient.tell("已停止导出，" + problem);
        else if (!cancelled) {
            if (output.failure != null) DirectorClient.tell("导出失败，" + output.failure.getMessage());
            else DirectorClient.tell(output.result());
        }
        return true;
    }

    private void acquire() {
        if (!level.dimension().location().toString().equals(output.take.dimension()))
            throw new IllegalStateException("请回到录制维度 " + output.take.dimension());
        if (CameraOwnership.observerBlocked() || CameraOwnership.detachedWorldCamera()
                || mc.getCameraEntity() != mc.player)
            throw new IllegalStateException("请退出观战、武器或载具独立视角后再导出");
        previous = mc.getCameraEntity();
        previousType = mc.options.getCameraType();
        previousHud = mc.options.hideGui;
        playback = new DirectorPlayback(level, output);
        lens = new PeriscopeCameraEntity(level);
        lens.snapTo(mc.player.getEyePosition(), mc.player.getYRot(), mc.player.getXRot());
        owns = true;
        mc.options.hideGui = true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(lens);
    }

    void startFrame() {
        eligible = applied = drawn = false;
        if (cancelled || finished || !output.ready) return;
        if (output.done) { release(); return; }
        try {
            if (mc.player == null || mc.level != level || !VsPhysics.isLiveLevel(level)) { cancel(); return; }
            // As in ObserverServer.start, detached inspection of live multiplayer terrain needs spectator access.
            if (!mc.hasSingleplayerServer() && !mc.player.isSpectator() && !mc.player.hasPermissions(2))
                throw new IllegalStateException("多人服导出须使用旁观者或管理员身份");
            if (mc.screen != null || mc.getOverlay() != null || mc.noRender) return;
            if (!owns) acquire();
            if (mc.getCameraEntity() != lens) throw new IllegalStateException("机位已由其他视角接管");
            mc.options.hideGui = true;
            if (!mc.options.getCameraType().isFirstPerson()) mc.options.setCameraType(CameraType.FIRST_PERSON);
            DirectorShot shot = output.plan.shots().get(segment);
            double tick = shot.startTick() + frame * 20.0 / output.plan.fps();
            if (focus == null) {
                if (frame == 0) {
                    solver = new DirectorCamera();
                    warmup = 3;
                }
                focus=solver.subject(shot, output.take, tick);
            }
            if(!DirectorAnchorClient.ready(focus)) return;
            if (pose == null) {
                pose = solver.solve(shot, output.take, tick, mc, output.plan.fps());
                lens.snapTo(pose.pos(), pose.yaw(), pose.pitch());
                playback.sample(tick);
            }
            if(!DirectorAnchorClient.terrain(focus,pose.pos())) return;
            eligible = playback.begin();
            if (eligible && warmup == 0 && (segment != tracedSegment || frame != tracedFrame)
                    && (frame == 0 || frame == output.count(output.plan.shots().get(segment)) / 2)) {
                playback.trace(output.plan.shots().get(segment).camId(), frame, pose.pos());
                tracedSegment = segment;
                tracedFrame = frame;
            }
        } catch (RuntimeException ex) { failed(ex); }
    }

    void draw(RenderLevelStageEvent e) {
        if (!eligible || !applied || drawn || e.getCamera() != mc.gameRenderer.getMainCamera()) return;
        try {
            playback.draw(e,warmup==0 && output.capacity());
            drawn = true;
        } catch (RuntimeException ex) { failed(ex); }
    }

    void endFrame() {
        if (!owns) return;
        try {
            DirectorTrace.finish();
            playback.restore();
            if (output.done) { release(); return; }
            if (!eligible || mc.screen != null || mc.getOverlay() != null) return;
            if (!applied || !drawn) {
                if (++skipped > 120) throw new IllegalStateException("没有收到主视口渲染回调");
                return;
            }
            skipped = 0;
            if (warmup > 0) { warmup--; return; }
            if (!output.capacity()) return; // Backpressure freezes source time, never drops a frame.
            var target = mc.getMainRenderTarget();
            if (target.width < 2 || target.height < 2 || (long) target.width * target.height > 16_777_216L)
                throw new IllegalStateException("游戏窗口大小不适合导出");
            if (!output.offer(Screenshot.takeScreenshot(target))) return;
            lastProgress=System.nanoTime();
            focus=null;
            pose = null;
            if (++frame == output.count(output.plan.shots().get(segment))) {
                frame = 0;
                if (++segment == output.plan.shots().size()) { finished = true; release(); }
            }
        } catch (RuntimeException ex) { failed(ex); }
    }

    private void failed(RuntimeException ex) {
        RadarAddonMod.LOGGER.error("[Director] shot {} frame {} failed", segment, frame, ex);
        problem = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        cancel();
    }

    boolean cancel() {
        cancelled = output.cancel();
        release();
        return cancelled;
    }

    private void release() {
        if(!anchorReleased) {
            anchorReleased=true;
            DirectorAnchorClient.release(finished?"complete":cancelled?"abort":"failed");
        }
        DirectorTrace.clear();
        if (!owns) return;
        owns = false;
        pose = null;
        try {
            if (mc.getCameraEntity() == lens) {
                Entity back = previous != null && !previous.isRemoved() && previous.level() == mc.level ? previous : mc.player;
                if (back != null && back.level() == mc.level) mc.setCameraEntity(back);
            }
        } finally {
            mc.options.hideGui = previousHud;
            mc.options.setCameraType(previousType);
            try { playback.close(); }
            catch (RuntimeException ex) {
                RadarAddonMod.LOGGER.error("[Director] failed to release playback state", ex);
                problem = "回放资源清理异常，请查看日志";
            }
            playback = null;
            previous = lens = null;
        }
    }
}
