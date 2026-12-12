package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Transonic vapour cone drawn as a milky cone on the airframe (user 10-23, after comparing with the F/A-18 photo and War
 * Thunder: particle puffs read as "a lump of dough with lumps", the real thing is one smooth cloud).
 * Shape (user: "a cone, not an arc"): apex at -0.05 L on the axis, straight sides at 58 degrees to the axis, reaching
 * 1.6 span. The front is crisp and the cloud fades backward through nested cones over 0.4 L, and outward past half the
 * radius; milky texture, slow drift, slight flicker. Placed through the ship's render transform each frame, so it stays
 * glued to the hull; the ridden craft's own cone is faint. Own mesh buffer; top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicVapourRenderer {

    static final ResourceLocation TEXTURE = new ResourceLocation(RadarAddonMod.MOD_ID, "textures/effect/vapour_cone.png");
    static final double APEX = -0.05, SLOPE = 1.0 / Math.tan(Math.toRadians(58)), REACH = 1.6, DEPTH = 0.4;
    private static final double NORMAL_SCALE = 1.0 / Math.sqrt(1.0 + SLOPE * SLOPE);
    private static final int SHELLS = 12, RINGS = 9, AROUND = 32;
    /** Fade in / out time constants, seconds; a tick without an update counts as target 0. */
    private static final double FADE_IN_S = 0.12, FADE_OUT_S = 0.35;
    /** Unit shape, filled once: per ring the radius fraction and outward fade, per shell the offset / growth / alpha,
     *  per segment cos/sin. */
    private static final double[] RING_Q = new double[RINGS + 1], COS = new double[AROUND + 1], SIN = new double[AROUND + 1];
    private static final double[] SHELL_ALPHA = new double[SHELLS], SHELL_BACK = new double[SHELLS], SHELL_GROW = new double[SHELLS];
    private static final double[] RING_FADE = new double[RINGS + 1];

    static {
        for (int j = 0; j <= RINGS; j++) {
            double q = j / (double) RINGS, e = Math.max(0, Math.min(1, (q - 0.45) / 0.55));
            RING_Q[j] = q;
            RING_FADE[j] = 1 - e * e * (3 - 2 * e);
        }
        for (int i = 0; i <= AROUND; i++) {
            COS[i] = Math.cos(i / (double) AROUND * Math.PI * 2.0);
            SIN[i] = Math.sin(i / (double) AROUND * Math.PI * 2.0);
        }
        for (int k = 0; k < SHELLS; k++) {
            double t = k / (double) (SHELLS - 1);
            SHELL_BACK[k] = t * DEPTH;
            SHELL_GROW[k] = 1 + 0.15 * t;
            SHELL_ALPHA[k] = (k == 0 ? 0.3 : 0.19) * Math.pow(1 - 0.9 * t, 1.6);
        }
    }

    private static final Map<Long, SonicVapourState> STATES = new HashMap<>();
    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("vapour", 131072);
    private static long lastNanos, nextBatch, submittedBatch;

    static boolean drawn(SonicVapourState state, long sampleTick) {
        return state != null && state.submitted(sampleTick, submittedBatch);
    }

    private SonicVapourRenderer() {}

    static SonicVapourState state(long shipId) {
        return STATES.computeIfAbsent(shipId, k -> new SonicVapourState());
    }

    static SonicVapourState peek(long shipId) {
        return STATES.get(shipId);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || STATES.isEmpty()) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        if (!MESH.tryEnter()) return;
        try {
            draw(event, mc);
        } finally {
            MESH.exit();
        }
    }

    private static void draw(RenderLevelStageEvent event, Minecraft mc) {
        boolean pack = ShaderPipelineCompat.packInUse();
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0.05 : Math.min(0.25, (now - lastNanos) / 1.0e9);
        lastNanos = now;
        double fadeIn = 1 - Math.exp(-dt / FADE_IN_S), fadeOut = 1 - Math.exp(-dt / FADE_OUT_S), secs = now / 1.0e9;
        long tick = SonicBoomClient.tick(), batch = ++nextBatch;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        Matrix4f mat = pose.last().pose();
        Matrix3f normal = pose.last().normal();
        BufferBuilder buf = null;
        try {
            for (Iterator<Map.Entry<Long, SonicVapourState>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Long, SonicVapourState> e = it.next();
                SonicVapourState s = e.getValue();
                double target = tick - s.tick > 1 ? 0 : s.target;
                if (!mc.isPaused()) s.shown += (target - s.shown) * (target > s.shown ? fadeIn : fadeOut);
                if (s.shown < 0.01) {
                    if (target <= 0) it.remove();
                    continue;
                }
                Vec3 c = centre(mc, e.getKey(), s);
                if (c == null) continue;
                double flick = 0.92 + 0.08 * Math.sin(secs * 31.0) * Math.sin(secs * 17.0 + 1.3);
                double alpha = Math.min(1, s.shown * 2.0) * flick * (s.ridden ? 0.3 : 1.0);
                if (buf == null) buf = MESH.begin(pack ? VertexFormat.Mode.QUADS : VertexFormat.Mode.TRIANGLE_STRIP, SonicVapourMaterial.format(pack));
                int light = pack ? LevelRenderer.getLightColor(mc.level, BlockPos.containing(c)) : 0;
                bowl(buf, mat, normal, c.subtract(cam), s, (float) (-(secs * 0.15) % 1.0), alpha, pack, light);
                // Fade-out geometry is not another onset. Commit only after the shared draw succeeds.
                if (target > 0 && s.tick == tick && !mc.isPaused()) {
                    s.drawTick = tick;
                    s.drawBatch = batch;
                }
            }
            if (buf == null) return;
            try (WorldRenderState ignored = new WorldRenderState(false)) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableCull();
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                if (pack) {
                    mc.gameRenderer.overlayTexture().setupOverlayColor();
                    mc.gameRenderer.lightTexture().turnOnLightLayer();
                }
                RenderSystem.setShader(() -> SonicVapourMaterial.shader(pack));
                RenderSystem.setShaderTexture(0, TEXTURE);
                if (MESH.drawChecked()) submittedBatch = batch;
            }
        } catch (Throwable ignored) {
            MESH.discardQuiet();
        }
    }

    /** Hull centre this frame: shipyard box centre through the render transform (synced with the drawn ship). */
    private static Vec3 centre(Minecraft mc, long shipId, SonicVapourState s) {
        if (!Double.isNaN(s.yx) && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipById(mc.level, shipId);
            if (ship != null) {
                Vec3 c = VS2ReflectionHelper.shipyardPosToWorld(ship, s.yx, s.yy, s.yz);
                if (c != null && Double.isFinite(c.x)) return c;
            }
        }
        return Double.isFinite(s.wx) ? new Vec3(s.wx, s.wy, s.wz) : null;
    }

    /** All nested cones of one craft, around its flow axis. */
    static void bowl(BufferBuilder buf, Matrix4f mat, Matrix3f normal, Vec3 c, SonicVapourState s,
                     float scroll, double alpha, boolean pack, int light) {
        double L = s.length, W = Math.max(1, s.span);
        double fx = s.dx, fy = s.dy, fz = s.dz;
        double ax = Math.abs(fy) > 0.94 ? 1 : 0, ay = Math.abs(fy) > 0.94 ? 0 : 1;
        double ux = -fz * ay, uy = fz * ax, uz = fx * ay - fy * ax, ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (ul < 1e-6) { ux = 0; uy = 0; uz = 1; ul = 1; }
        ux /= ul; uy /= ul; uz /= ul;
        double vx = fy * uz - fz * uy, vy = fz * ux - fx * uz, vz = fx * uy - fy * ux;
        double[] px = new double[RINGS + 1], al = new double[RINGS + 1], rr = new double[RINGS + 1];
        for (int k = 0; k < SHELLS; k++) {
            for (int j = 0; j <= RINGS; j++) {
                double r = REACH * W * SHELL_GROW[k] * RING_Q[j];
                rr[j] = r;
                px[j] = (APEX - SHELL_BACK[k]) * L - SLOPE * r;
                al[j] = Math.min(1, alpha * SHELL_ALPHA[k] * RING_FADE[j]);
            }
            float uo = k * 0.31f;
            for (int j = 0; j < RINGS; j++) {
                if (!pack) {
                    // One even-length strip per ring. Duplicate endpoints join rings and craft
                    // without a bridging triangle, preserving the vanilla quad diagonal and winding.
                    vertex(buf, mat, normal, false, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j + 1], rr[j + 1], 0, j + 1, al[j + 1], uo, scroll);
                    for (int i = 0; i <= AROUND; i++) {
                        vertex(buf, mat, normal, false, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j + 1], rr[j + 1], i, j + 1, al[j + 1], uo, scroll);
                        vertex(buf, mat, normal, false, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j], rr[j], i, j, al[j], uo, scroll);
                    }
                    vertex(buf, mat, normal, false, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j], rr[j], AROUND, j, al[j], uo, scroll);
                    continue;
                }
                for (int i = 0; i < AROUND; i++) {
                    vertex(buf, mat, normal, pack, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j], rr[j], i, j, al[j], uo, scroll);
                    vertex(buf, mat, normal, pack, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j + 1], rr[j + 1], i, j + 1, al[j + 1], uo, scroll);
                    vertex(buf, mat, normal, pack, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j + 1], rr[j + 1], i + 1, j + 1, al[j + 1], uo, scroll);
                    vertex(buf, mat, normal, pack, light, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j], rr[j], i + 1, j, al[j], uo, scroll);
                }
            }
        }
    }

    private static void vertex(BufferBuilder buf, Matrix4f mat, Matrix3f normal, boolean pack, int light,
                               Vec3 c, double fx, double fy, double fz,
                               double ux, double uy, double uz, double vx, double vy, double vz,
                               double along, double r, int i, int j, double alpha, float uOff, float scroll) {
        double rx = ux * COS[i] + vx * SIN[i], ry = uy * COS[i] + vy * SIN[i], rz = uz * COS[i] + vz * SIN[i];
        SonicVapourMaterial.vertex(buf, mat, normal, pack, light,
                (float) (c.x + fx * along + rx * r), (float) (c.y + fy * along + ry * r),
                (float) (c.z + fz * along + rz * r), i / (float) AROUND * 4f + uOff,
                j / (float) RINGS * 1.5f + scroll, (float) alpha,
                (float) ((fx + SLOPE * rx) * NORMAL_SCALE), (float) ((fy + SLOPE * ry) * NORMAL_SCALE),
                (float) ((fz + SLOPE * rz) * NORMAL_SCALE));
    }
}
