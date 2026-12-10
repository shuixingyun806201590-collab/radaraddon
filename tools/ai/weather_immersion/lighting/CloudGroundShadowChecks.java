package com.yourname.radaraddon.dhground.client.cloud;

import java.util.Arrays;
import java.util.Random;
import com.yourname.radaraddon.weather.WeatherConfig;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL33C;
import static org.lwjgl.opengl.GL33C.*;

/** Full production scheduler, cache resource owner and GL guard; recorded GL boundary. */
public final class CloudGroundShadowChecks {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void schedule() {
        CloudGroundShadowPlan plan = new CloudGroundShadowPlan();
        check(!plan.ready(), "new field is unavailable");
        for (int i = 0; i < 8; i++) {
            check(plan.begin(i * 10.0, 100.0 + i, -i * 5.0, 100, i * .1, 63.0, 0.0) == i,
                    "one successive slice per completed frame");
            check(plan.x() == 0.0 && plan.y() == 100.0 && plan.z() == 0.0 && plan.tick() == 100
                    && plan.partial() == 0.0, "generation freezes camera and time across layers");
            check(plan.complete(100, i * .1) == (i == 7), "publish only eighth layer");
            check(plan.ready() == (i == 7), "never expose incomplete field");
        }
        check(plan.begin(0, 100, 0, 101, 0, 63, 0) == -1, "no refresh earlier than interval");
        check(plan.fade(101, 0) > 0 && plan.fade(101, 0) < 1, "first result fades in");
        for (int i = 0; i < 8; i++) {
            check(plan.begin(600, 150, 400, 104, i * .1, 63, 0) == i, "new complete generation progresses");
            check(plan.offsetX(600) == 600, "front retains prior world anchor while back builds");
            check(plan.ready(), "old complete front remains usable");
            plan.complete(104, i * .1);
        }
        check(plan.offsetX(600) == 88 && plan.offsetZ(400) == 144, "world-locked cell anchor swaps atomically");
        check(plan.fade(105, 0) == 1, "ordinary refresh does not restart fade");
        plan.begin(20000, 150, 400, 105, 0, 63, 0);
        check(!plan.ready() && plan.layer() == 0, "teleport invalidates old footprint and restarts generation");
        plan.begin(20000, 150, 400, 105, .1, 63, Math.PI);
        check(!plan.ready() && plan.layer() == -1, "night never keeps a stale sun map");
        plan.begin(-29999999.875, 300, 29999999.5, 200, 0, 63, 0);
        check(Double.isFinite(plan.originX()) && Math.abs(plan.originX()) <= 256
                && Math.abs(plan.originZ()) <= 256, "large world positions are reduced in double precision");
        plan.begin(-29999999.875, 300, 29999999.5, 201, 0, 90, 0);
        check(plan.layer() == 0 && plan.sea() == 90, "sea bounds change restarts pending generation");
        plan.begin(-29999999.875, 300, 29999999.5, 201, .1, 90, .5);
        check(plan.layer() == 0 && plan.angle() == .5, "sun jump restarts pending generation");
        plan.begin(-29999999.875, 300, 29999999.5, 190, 0, 90, .5);
        check(plan.layer() == 0 && plan.tick() == 190, "time rewind cannot finish old generation");
        plan.begin(Double.NaN, 0, 0, 190, 0, 63, 0);
        check(plan.layer() == -1 && !plan.ready(), "nonfinite positions fail open");
        plan.invalidate(); check(!plan.ready() && plan.layer() == -1, "invalidation is idempotent");
        for (int i = 0; i < 8; i++) {
            plan.begin(0, 100, 0, Long.MAX_VALUE - 1, i * .1, 63, 0);
            plan.complete(Long.MAX_VALUE - 1, i * .1);
        }
        plan.begin(0, 100, 0, Long.MIN_VALUE + 4, 0, 63, 0);
        check(!plan.ready() && plan.layer() == 0, "signed clock-limit jump cannot masquerade as a fresh field");
        check(CloudGroundShadowPlan.SIZE * CloudGroundShadowPlan.SIZE * CloudGroundShadowPlan.SAMPLES <= 65536,
                "per-frame density candidate bound");
    }
    private static void unpackSeed() {
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 817);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 8); glPixelStorei(GL_UNPACK_ROW_LENGTH, 17);
        glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, 23); glPixelStorei(GL_UNPACK_SKIP_PIXELS, 3);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 4); glPixelStorei(GL_UNPACK_SKIP_IMAGES, 2);
        glPixelStorei(GL_UNPACK_SWAP_BYTES, 1); glPixelStorei(GL_UNPACK_LSB_FIRST, 1);
    }
    private static void fresh() {
        CloudGroundShadow.release(); GL33C.reset(); CloudProgram.closed = 0;
        CloudProgram.failCreate = false; CloudProgram.created = 0; GL33C.draws = 0;
        com.mojang.logging.LogUtils.errors = 0;
        WeatherConfig.groundShadows = true;
    }
    private static void cacheLifecycle() {
        fresh(); unpackSeed();
        var unpack = new java.util.TreeMap<>(GL33C.values);
        CloudProgram display = new CloudProgram();
        int firstFront = 0;
        for (int i = 0; i < 8; i++) {
            CloudProgram layer = CloudGroundShadow.prepare(new Vec3(i * 5, 100, 0), 100, i * .1, 63, 0);
            check(layer != null, "initial eight slices scheduled");
            check(GL33C.textures.size() == 2 && GL33C.fbos.size() == 2, "two textures/two targets bounded");
            check(GL33C.images.values().stream().allMatch(a -> a[0] == GL_R16F && a[2] == 64 && a[3] == 512),
                    "exact R16F atlas allocation");
            check(GL33C.viewport[0] == 0 && GL33C.viewport[1] == i * 64
                    && GL33C.viewport[2] == 64 && GL33C.viewport[3] == 64, "one layer viewport");
            check(CloudGroundShadow.camera().x == 0 && CloudGroundShadow.tick() == 100
                    && CloudGroundShadow.partial() == 0, "uniform snapshot remains frozen");
            int previous = GL33C.draws; CloudGroundShadow.drawLayer();
            check(GL33C.draws == previous + 1, "one cache draw per prepare");
            CloudGroundShadow.bind(display, new Vec3(0, 100, 0), 100, i * .1);
            check((int)display.uniforms.get("GroundShadowReady") == (i == 7 ? 1 : 0), "front readiness generation fence");
            check((int)display.uniforms.get("GroundShadowMap") == 8, "dedicated two-dimensional sampler slot");
            if (i < 7) check(GL33C.texture2[8] == 0, "incomplete generation texture never exposed");
            else firstFront = GL33C.texture2[8];
        }
        check(firstFront != 0 && GL33C.textures.contains(firstFront), "complete texture published");
        check(unpack.equals(new java.util.TreeMap<>(GL33C.values)) && GL33C.unpackBuffer == 817,
                "foreign pixel unpack state restored exactly");
        check(CloudGroundShadow.prepare(new Vec3(0, 100, 0), 101, 0, 63, 0) == null, "no too-early cache draw");
        for (int i = 0; i < 8; i++) {
            check(CloudGroundShadow.prepare(new Vec3(600, 100, 400), 104, i * .1, 63, 0) != null,
                    "second generation scheduled");
            int back = GL33C.attachments.get(GL33C.draw).get(GL_COLOR_ATTACHMENT0);
            check(back != firstFront, "write target differs from sampled complete front");
            CloudGroundShadow.drawLayer();
            CloudGroundShadow.bind(display, new Vec3(600, 100, 400), 104, i * .1);
            check((GL33C.texture2[8] == firstFront) == (i < 7), "front changes only once at final slice");
        }
        check(GL33C.draws == 16 && CloudProgram.created == 1, "no hidden extra draws or program churn");
        CloudGroundShadow.invalidate(); CloudGroundShadow.bind(display, Vec3.ZERO, 105, 0);
        check((int)display.uniforms.get("GroundShadowReady") == 0 && GL33C.texture2[8] == 0,
                "world/mode invalidation removes stale sampler use");
        CloudGroundShadow.release(); CloudGroundShadow.release();
        check(GL33C.textures.isEmpty() && GL33C.fbos.isEmpty() && CloudProgram.closed == 1,
                "release frees own resources exactly once");
    }
    private static void failures() {
        for (int slot = 1; slot <= 2; slot++) {
            fresh(); unpackSeed(); var unpack = new java.util.TreeMap<>(GL33C.values);
            GL33C.failUpload = slot;
            check(CloudGroundShadow.prepare(Vec3.ZERO, 100, 0, 63, 0) == null, "upload failure falls back");
            check(GL33C.textures.isEmpty() && GL33C.fbos.isEmpty(), "partial upload handles released");
            check(unpack.equals(new java.util.TreeMap<>(GL33C.values)) && GL33C.unpackBuffer == 817,
                    "failed upload restores foreign unpack state");
            check(com.mojang.logging.LogUtils.errors == 1, "failure logged with exception");
            GL33C.failUpload = 0;
            check(CloudGroundShadow.prepare(Vec3.ZERO, 101, 0, 63, 0) == null && CloudProgram.created == 1,
                    "failed field does not spin-retry each frame");
            CloudGroundShadow.release();
            check(CloudGroundShadow.prepare(Vec3.ZERO, 102, 0, 63, 0) != null, "resource reload allows retry");
        }
        for (int slot = 1; slot <= 2; slot++) {
            fresh(); GL33C.failCheck = slot;
            check(CloudGroundShadow.prepare(Vec3.ZERO, 100, 0, 63, 0) == null, "incomplete FBO falls back");
            check(GL33C.textures.isEmpty() && GL33C.fbos.isEmpty(), "incomplete FBO cleanup");
        }
        fresh(); CloudProgram.failCreate = true;
        check(CloudGroundShadow.prepare(Vec3.ZERO, 100, 0, 63, 0) == null, "compile failure falls back");
        check(GL33C.textures.isEmpty() && GL33C.fbos.isEmpty() && com.mojang.logging.LogUtils.errors == 1,
                "compile failure has no leaked handles");
        CloudGroundShadow.release();
    }
    private static void configToggle() {
        fresh(); WeatherConfig.groundShadows = false;
        check(CloudGroundShadow.prepare(Vec3.ZERO, 100, 0, 63, 0) == null,
                "disabled field schedules no cache layer");
        CloudGroundShadow.drawLayer();
        check(CloudProgram.created == 0 && GL33C.draws == 0 && GL33C.textures.isEmpty(),
                "disabled initial mode creates no field resources or draws");
        WeatherConfig.groundShadows = true;
        for (int i = 0; i < 8; i++) {
            check(CloudGroundShadow.prepare(Vec3.ZERO, 101, i * .1, 63, 0) != null,
                    "enabled field fills all layers");
            CloudGroundShadow.drawLayer();
        }
        CloudProgram display = new CloudProgram();
        CloudGroundShadow.bind(display, Vec3.ZERO, 101, .8);
        check((int)display.uniforms.get("GroundShadowReady") == 1, "enabled complete front is available");
        WeatherConfig.groundShadows = false;
        CloudGroundShadow.bind(display, Vec3.ZERO, 102, 0);
        check((int)display.uniforms.get("GroundShadowReady") == 0 && GL33C.texture2[8] == 0,
                "disable before bind removes attenuation immediately");
        WeatherConfig.groundShadows = true;
        CloudGroundShadow.bind(display, Vec3.ZERO, 102, .1);
        check((int)display.uniforms.get("GroundShadowReady") == 0 && GL33C.texture2[8] == 0,
                "reenable cannot reuse stale complete front");
        check(CloudGroundShadow.prepare(new Vec3(1000, 100, 0), 102, .2, 63, 0) != null
                && CloudGroundShadow.firstLayer(), "reenable restarts from layer zero");
        WeatherConfig.groundShadows = false;
        int draws = GL33C.draws;
        CloudGroundShadow.drawLayer();
        check(GL33C.draws == draws, "disable between prepare and draw cancels pending layer");
        WeatherConfig.groundShadows = true;
        for (int i = 0; i < 8; i++) {
            check(CloudGroundShadow.prepare(new Vec3(2000, 100, 0), 103, i * .1, 63, 0) != null,
                    "reenabled complete generation progresses");
            check(CloudGroundShadow.camera().x == 2000, "disabled partial generation is discarded");
            CloudGroundShadow.drawLayer();
        }
        CloudGroundShadow.bind(display, new Vec3(2000, 100, 0), 104, 0);
        check((int)display.uniforms.get("GroundShadowReady") == 1,
                "fresh complete front resumes ground shading");
        check(CloudProgram.created == 1 && GL33C.textures.size() == 2 && GL33C.fbos.size() == 2,
                "toggle retains bounded resources without allocation churn");
        CloudGroundShadow.release();
    }
    private static void state() {
        Random random = new Random(918293);
        for (int sample = 0; sample < 32; sample++) {
            fresh(); unpackSeed();
            for (int i = 0; i < 16; i++) {
                GL33C.texture2[i] = random.nextInt(4000); GL33C.texture3[i] = random.nextInt(4000);
                GL33C.samplers[i] = random.nextInt(4000);
            }
            GL33C.active = 12; GL33C.read = 31; GL33C.draw = 33;
            GL33C.program = 35; GL33C.vao = 37; GL33C.depthWrite = true;
            glBlendFuncSeparate(11, 12, 13, 14); glBlendEquationSeparate(15, 16);
            GL33C.viewport[0] = 3; GL33C.viewport[1] = 5; GL33C.viewport[2] = 1024; GL33C.viewport[3] = 720;
            String before = GL33C.state();
            CloudGlState guard = new CloudGlState(); guard.save();
            for (int i = 0; i < 9; i++) {
                glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, 8100 + i);
                glBindTexture(GL_TEXTURE_3D, 8200 + i); glBindSampler(i, 8300 + i);
            }
            glBindFramebuffer(GL_FRAMEBUFFER, 77); glViewport(0, 448, 64, 64);
            glUseProgram(88); glBindVertexArray(99); glDepthMask(false);
            guard.restore();
            check(before.equals(GL33C.state()), "all nine texture/sampler slots and GL ownership restored");
        }
    }
    public static void main(String[] args) {
        schedule(); cacheLifecycle(); configToggle(); failures(); state();
        System.out.println("PASS cloud_ground_shadow_checks=" + checks + " realMC=Vec3 GL=recorder fullForge=false");
    }
}
