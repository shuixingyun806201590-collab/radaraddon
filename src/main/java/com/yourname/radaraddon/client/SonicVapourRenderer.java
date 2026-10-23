package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Transonic vapour cone drawn as a milky bowl on the airframe (user 10-23, after comparing with the F/A-18 photo and War
 * Thunder: particle puffs read as "a lump of dough with lumps", the real thing is one smooth cloud).
 * Shape: apex at -0.08 L on the axis; the front surface is a paraboloid lying 0.2 L further back at r = span and reaching
 * 1.4 span. The front is crisp and the cloud fades backward through nested bowls over 0.4 L, and outward past half the
 * radius; milky texture, slow drift, slight flicker. Placed through the ship's render transform each frame, so it stays
 * glued to the hull; the ridden craft's own cone is faint. Own mesh buffer; top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicVapourRenderer {

    static final ResourceLocation TEXTURE = new ResourceLocation(RadarAddonMod.MOD_ID, "textures/effect/vapour_cone.png");
    static final double APEX = -0.08, CURVE = 0.2, REACH = 1.4, DEPTH = 0.4;
    private static final int SHELLS = 12, RINGS = 9, AROUND = 32;
    /** Fade in / out time constants, seconds; a tick without an update counts as target 0. */
    private static final double FADE_IN_S = 0.12, FADE_OUT_S = 0.35;
    /** Unit shape, filled once: per shell and ring the radius (× span) and axial offset (× length, excluding the
     *  span-dependent curve) and the alpha; per segment cos/sin. */
    private static final double[] RING_Q = new double[RINGS + 1], COS = new double[AROUND + 1], SIN = new double[AROUND + 1];
    private static final double[] SHELL_ALPHA = new double[SHELLS], SHELL_BACK = new double[SHELLS], SHELL_GROW = new double[SHELLS];
    private static final double[] RING_FADE = new double[RINGS + 1];

    static {
        for (int j = 0; j <= RINGS; j++) {
            double q = j / (double) RINGS, e = Math.max(0, Math.min(1, (q - 0.45) / 0.55));
            RING_Q[j] = Math.pow(q, 1.3);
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
    private static long lastNanos;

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
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0.05 : Math.min(0.25, (now - lastNanos) / 1.0e9);
        lastNanos = now;
        double fadeIn = 1 - Math.exp(-dt / FADE_IN_S), fadeOut = 1 - Math.exp(-dt / FADE_OUT_S), secs = now / 1.0e9;
        long tick = SonicBoomClient.tick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        Matrix4f mat = pose.last().pose();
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
                double alpha = Math.min(1, s.shown * 1.6) * flick * (s.ridden ? 0.3 : 1.0);
                if (buf == null) buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
                bowl(buf, mat, c.subtract(cam), s, (float) (-(secs * 0.15) % 1.0), alpha);
            }
            if (buf == null) return;
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorTexShader);
            RenderSystem.setShaderTexture(0, TEXTURE);
            MESH.drawIfBuilding();
        } catch (Throwable ignored) {
            MESH.discardQuiet();
        } finally {
            if (buf != null) {
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
            }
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

    /** All nested bowls of one craft, around its flow axis. */
    private static void bowl(BufferBuilder buf, Matrix4f mat, Vec3 c, SonicVapourState s, float scroll, double alpha) {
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
                double r = REACH * W * SHELL_GROW[k] * RING_Q[j], q = r / W;
                rr[j] = r;
                px[j] = (APEX - SHELL_BACK[k]) * L - CURVE * L * q * q;
                al[j] = Math.min(1, alpha * SHELL_ALPHA[k] * RING_FADE[j]);
            }
            float uo = k * 0.31f;
            for (int j = 0; j < RINGS; j++) {
                for (int i = 0; i < AROUND; i++) {
                    vertex(buf, mat, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j], rr[j], i, j, al[j], uo, scroll);
                    vertex(buf, mat, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j + 1], rr[j + 1], i, j + 1, al[j + 1], uo, scroll);
                    vertex(buf, mat, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j + 1], rr[j + 1], i + 1, j + 1, al[j + 1], uo, scroll);
                    vertex(buf, mat, c, fx, fy, fz, ux, uy, uz, vx, vy, vz, px[j], rr[j], i + 1, j, al[j], uo, scroll);
                }
            }
        }
    }

    private static void vertex(BufferBuilder buf, Matrix4f mat, Vec3 c, double fx, double fy, double fz,
                               double ux, double uy, double uz, double vx, double vy, double vz,
                               double along, double r, int i, int j, double alpha, float uOff, float scroll) {
        double ca = COS[i] * r, sa = SIN[i] * r;
        buf.vertex(mat, (float) (c.x + fx * along + ux * ca + vx * sa), (float) (c.y + fy * along + uy * ca + vy * sa),
                        (float) (c.z + fz * along + uz * ca + vz * sa))
                .color(0.97f, 0.98f, 1.0f, (float) alpha)
                .uv(i / (float) AROUND * 4f + uOff, j / (float) RINGS * 1.5f + scroll).endVertex();
    }
}
