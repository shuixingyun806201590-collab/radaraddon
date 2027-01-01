package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.function.IntFunction;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.lwjgl.opengl.GL33C.*;

/** Single client cache. One immutable plan at a time and no GL or chunk access on the worker.
 * Four 128 KiB face pages, a 64 KiB light page and one 128 KiB crown page. Publish a complete set atomically. */
final class DhGroundProxies {
    private static final ExecutorService BUILDER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radaraddon-far-plan");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final Matrix4f VIEW = new Matrix4f();
    private static final int LAMPS = DhGroundProxyGeometry.PAGES, FOREST = LAMPS + 1;
    private static final int BUILDINGS = 1, LIGHTS = 2, POLISH = 4, WOODS = 8, ROADS = 16;
    private static int settings = -1;
    private static CompletableFuture<Batch> work;
    private static Batch staged, live;
    private static long session, nextCheck, lastUpload = -1, nextBuild;
    private static boolean disabled;
    private static float strength;
    private static ShaderInstance program;

    private static final class Batch {
        final DhGroundPlan plan;
        final TrunkBridgeSpan[] spans;
        final long epoch;
        final int x, z, flags;
        final DhGroundObjectQuads.Data[] cpu;
        final DhGroundObjectQuadGpu[] gpu = new DhGroundObjectQuadGpu[FOREST + 1];
        final boolean incomplete;
        int part, bytes;

        Batch(DhGroundPlan plan, TrunkBridgeSpan[] spans, long epoch, int x, int z, int flags, IntFunction<DhGroundLook> looks) {
            this.plan = plan;
            this.spans = spans;
            this.epoch = epoch;
            this.x = x;
            this.z = z;
            this.flags = flags;
            int planned = plan.empty() ? (spans.length == 0 ? 0 : flags & ROADS) : flags;
            var geometry = new DhGroundProxyGeometry(x, z, (planned & BUILDINGS) != 0, (planned & LIGHTS) != 0,
                    DhGroundMesh::had, (flags & POLISH) != 0, (planned & ROADS) != 0, (flags & WOODS) != 0);
            if ((planned & ROADS) != 0 && spans.length != 0) new DhGroundBridgeProxy(geometry).bake(spans);
            if (planned != 0 && !plan.empty()) geometry.build(plan);
            if ((flags & WOODS) != 0) geometry.forest(looks);
            incomplete = geometry.missing;
            cpu = geometry.finish();
        }

        boolean putOne() {
            while (part < cpu.length && cpu[part] == null) part++;
            if (part < cpu.length) {
                gpu[part] = DhGroundObjectQuadGpu.upload(cpu[part]);
                bytes += cpu[part].bytes();
                DhGroundFrameClock.uploaded(cpu[part].bytes());
                cpu[part++] = null;
                while (part < cpu.length && cpu[part] == null) part++;
            }
            return part == cpu.length;
        }

        void close() {
            for (var page : gpu) if (page != null) page.close();
        }
    }

    static void reset() {
        session++;
        settings = -1;
        // Let the only running worker finish. Its epoch will prevent any stale upload.
        if (staged != null) staged.close();
        if (live != null) live.close();
        live = staged = null;
        nextCheck = nextBuild = 0;
        program = null;
        disabled = false;
        strength = 0;
        DhGroundPlan.reset();
    }

    static void tick(ClientLevel level, Vec3 cam, long now, IntFunction<DhGroundLook> looks) {
        if (now < nextCheck) return;
        nextCheck = now + (live == null ? 50_000_000L : 350_000_000L);
        ShaderInstance shader = DhGroundMeshShader.get();
        if (program != shader) {
            reset();
            program = shader;
        }
        if (disabled || shader == null || !DhGroundObjectQuadGpu.available()) return;
        int options = (DhGroundConfig.meshPolish() ? POLISH : 0) | (DhGroundConfig.meshForestBelts() ? WOODS : 0)
                | (DhGroundConfig.meshPlanBuildings() ? BUILDINGS : 0) | (DhGroundConfig.meshPlanRoads() ? ROADS : 0);
        // Drop the entire old option set. Keep the only worker in flight, but invalidate its publication right.
        if (settings != -1 && settings != options) {
            reset();
            program = shader;
        }
        settings = options;
        boolean night = DhGroundConfig.meshPlanBrightness() > 0 && Math.cos(level.getTimeOfDay(0) * Math.PI * 2) < 0.075;
        int flags = options | (night ? LIGHTS : 0);
        if ((flags & ~POLISH) == 0 || DhGroundMemoryGuard.emergency()) {
            if (live != null || staged != null || work != null) reset();
            nextCheck = now + 500_000_000L;
            return;
        }
        if (DhGroundMemoryGuard.critical() || staged != null || work != null) return;
        try {
            DhGroundPlan plan = (flags & (BUILDINGS | ROADS | LIGHTS)) == 0
                    ? DhGroundPlan.EMPTY : DhGroundPlan.capture(level, (flags & POLISH) != 0);
            var spans = DhGroundLandmarks.bridges();
            if (plan.empty() && (flags & WOODS) == 0 && (spans.length == 0 || (flags & ROADS) == 0)) {
                if (live != null) { live.close(); live = null; }
                return;
            }
            if (live != null && live.flags == flags && plan == live.plan && spans == live.spans
                    && Math.abs(cam.x - live.x) < 384 && Math.abs(cam.z - live.z) < 384 && now < nextBuild) return;
            long epoch = session;
            int x = (int)Math.floor(cam.x), z = (int)Math.floor(cam.z);
            work = CompletableFuture.supplyAsync(() -> new Batch(plan, spans, epoch, x, z, flags, looks), BUILDER);
        } catch (RuntimeException ex) {
            fail(ex);
        }
    }

    static void upload(long frame) {
        if (frame == lastUpload || disabled || (staged == null && (work == null || !work.isDone()))) return;
        lastUpload = frame;
        try {
            if (staged == null) {
                var finished = work;
                work = null;
                Batch result = finished.getNow(null);
                if (result == null || result.epoch != session) return;
                staged = result;
            }
            if (!DhGroundObjectQuadGpu.available() || DhGroundMemoryGuard.critical()) return;
            if (staged.putOne()) {
                if (live != null) live.close();
                live = staged;
                staged = null;
                nextBuild = System.nanoTime() + (live.incomplete ? 3_500_000_000L : 18_000_000_000L);
            }
        } catch (RuntimeException ex) {
            fail(ex);
        }
    }

    private static void fail(RuntimeException ex) {
        RadarAddonMod.LOGGER.warn("[FarMesh] Plan rendering suspended for this world, retaining base terrain", ex);
        if (staged != null) staged.close();
        if (live != null) live.close();
        staged = live = null;
        disabled = true;
    }

    static void light(ClientLevel level, ShaderInstance shader, float solarY) {
        strength = 0;
        if (live == null || program != shader || !DhGroundConfig.meshVisualUpgrade()) return;
        float t = Math.max(0f, Math.min(1f, (0.045f - solarY) / 0.205f));
        strength = (float)DhGroundConfig.meshPlanBrightness() * t*t*(3f - 2f*t);
        var mc = Minecraft.getInstance();
        var target = mc.getMainRenderTarget();
        shader.safeGetUniform("FarPlan").set(strength, 2f / Math.max(1, target.viewWidth),
                2f / Math.max(1, target.viewHeight), level.getRainLevel(mc.getFrameTime()));
    }

    static int draw(ShaderInstance sh, Matrix4f view, Matrix4f projection, Vec3 cam, boolean afterPack) {
        if (live == null || program != sh || !DhGroundConfig.meshVisualUpgrade() || !DhGroundObjectQuadGpu.available()) return 0;
        int calls = 0;
        boolean lamps = strength > 0.001f && live.gpu[LAMPS] != null;
        float x = (float)(live.x - cam.x), z = (float)(live.z - cam.z);
        if (Math.abs(x) > 2048 || Math.abs(z) > 2048) return 0;
        var mv = VIEW.set(view).translate(x, (float)-cam.y, z);
        sh.safeGetUniform("FarOrigin").set(x, (float)-cam.y, z);
        try {
            if (DhGroundConfig.meshPlanProxies()) {
                sh.safeGetUniform("FarObject").set(3f);
                for (int i = 0; i < LAMPS; i++) {
                    if (live.gpu[i] == null) continue;
                    live.gpu[i].draw(mv, projection, sh, afterPack);
                    calls++;
                }
            }
            if (live.gpu[FOREST] != null && DhGroundConfig.meshForestBelts()) {
                sh.safeGetUniform("FarObject").set(5f);
                live.gpu[FOREST].draw(mv, projection, sh, afterPack, 20);
                calls++;
            }
            if (lamps) {
                sh.safeGetUniform("FarObject").set(4f);
                glow(live.gpu[LAMPS], sh, mv, projection, afterPack);
                calls++;
            }
        } catch (RuntimeException ex) {
            fail(ex);
        } finally {
            sh.safeGetUniform("FarObject").set(0f);
            VertexBuffer.unbind();
        }
        return calls;
    }

    private static void glow(DhGroundObjectQuadGpu page, ShaderInstance shader, Matrix4f mv, Matrix4f proj, boolean afterPack) {
        // Same pass/depth test as the opaque proxy. Add only RGB. Never stamp depth over water/cloud compositing.
        try {
            if (afterPack) DhGroundMeshAfterPack.beginTier(mv, proj, shader);
            else {
                DhGroundObjectQuadGpu.samplers(shader);
                if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(mv);
                if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(proj);
                shader.apply();
            }
            boolean blend = glIsEnabled(GL_BLEND), depth = glGetBoolean(GL_DEPTH_WRITEMASK);
            int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
            int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
            int rgb = glGetInteger(GL_BLEND_EQUATION_RGB), alpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
            try {
                glDepthMask(false);
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
                page.draw();
            } finally {
                glBlendFuncSeparate(src, dst, srcA, dstA);
                glBlendEquationSeparate(rgb, alpha);
                if (!blend) glDisable(GL_BLEND);
                glDepthMask(depth);
            }
        } finally {
            shader.clear();
        }
    }

    static String status() {
        return " plans=" + (disabled ? "suspended" : live == null ? "none" : live.bytes + "B")
                + (DhGroundConfig.meshPolish() ? "/polish" : "/classic")
                + (live != null && live.gpu[FOREST] != null ? "/woods" : "")
                + (work != null ? "/baking" : staged != null ? "/uploading" : "");
    }
}
