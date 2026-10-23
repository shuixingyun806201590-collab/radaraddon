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
 * Transonic vapour cone drawn as a translucent bell-shaped shell on the airframe (user 10-23: the particle collar looked
 * worse than the old smoke; real photos and War Thunder show one continuous cone, not separate puffs).
 * Shape: thin around the canopy (+0.18 L, r 0.12 W), flaring over the wings to a hard rear edge (-0.30 L, r 0.58 W) where
 * the shock recompresses the air and the cloud evaporates (ragged, drifting); soft front, streaks along the flow, three
 * nested shells for depth, slight flicker. Fluffy puffs and wisps riding with it are particles (SonicBoomClient).
 * Placed through the ship's render transform each frame, so it stays glued to the hull; the ridden craft's own cone is
 * faint so it does not blind the pilot. Own mesh buffer; top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicVapourRenderer {

    static final ResourceLocation TEXTURE = new ResourceLocation(RadarAddonMod.MOD_ID, "textures/effect/vapour_cone.png");
    static final double FRONT = 0.18, REAR = -0.30, FRONT_R = 0.12, REAR_R = 0.58;
    private static final int AROUND = 40, ALONG = 16;
    /** Fade time constant, seconds; a tick without an update counts as target 0. */
    private static final double FADE_S = 0.15;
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
        double fade = 1 - Math.exp(-dt / FADE_S), secs = now / 1.0e9;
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
                if (!mc.isPaused()) s.shown += (target - s.shown) * fade;
                if (s.shown < 0.01) {
                    if (target <= 0) it.remove();
                    continue;
                }
                Vec3 c = centre(mc, e.getKey(), s);
                if (c == null) continue;
                double flick = 0.85 + 0.15 * Math.sin(secs * 31.0) * Math.sin(secs * 17.0 + 1.3);
                double alpha = Math.min(1, s.shown * 1.6) * 0.85 * flick * (s.ridden ? 0.3 : 1.0);
                if (buf == null) buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
                float scroll = (float) (-(secs * 0.6) % 1.0), time = (float) (secs % 3600.0);
                Vec3 rel = c.subtract(cam);
                shell(buf, mat, rel, s, 0.86, 0.02 * s.length, 0.61f, scroll, time, alpha * 0.7);
                shell(buf, mat, rel, s, 1.0, 0.0, 0.0f, scroll, time, alpha);
                shell(buf, mat, rel, s, 1.12, -0.03 * s.length, 0.37f, scroll, time, alpha * 0.6);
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

    /** One bell shell: u runs front (0) to the rear edge (1); r(u) = rf + (rr - rf)(1 - (1 - u)^2). */
    private static void shell(BufferBuilder buf, Matrix4f mat, Vec3 c, SonicVapourState s, double scale, double shift,
                              float uOff, float vOff, float time, double alpha) {
        double L = s.length, W = s.span;
        double sf = FRONT * L + shift, sr = REAR * L + shift, rf = FRONT_R * W * scale, rr = REAR_R * W * scale;
        double fx = s.dx, fy = s.dy, fz = s.dz;
        double ax = Math.abs(fy) > 0.94 ? 1 : 0, ay = Math.abs(fy) > 0.94 ? 0 : 1;
        double ux = -fz * ay, uy = fz * ax, uz = fx * ay - fy * ax, ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (ul < 1e-6) { ux = 0; uy = 0; uz = 1; ul = 1; }
        ux /= ul; uy /= ul; uz /= ul;
        double vx = fy * uz - fz * uy, vy = fz * ux - fx * uz, vz = fx * uy - fy * ux;
        for (int j = 0; j < ALONG; j++) {
            for (int i = 0; i < AROUND; i++) {
                vertex(buf, mat, c, s, j, i, sf, sr, rf, rr, fx, fy, fz, ux, uy, uz, vx, vy, vz, uOff, vOff, time, alpha);
                vertex(buf, mat, c, s, j + 1, i, sf, sr, rf, rr, fx, fy, fz, ux, uy, uz, vx, vy, vz, uOff, vOff, time, alpha);
                vertex(buf, mat, c, s, j + 1, i + 1, sf, sr, rf, rr, fx, fy, fz, ux, uy, uz, vx, vy, vz, uOff, vOff, time, alpha);
                vertex(buf, mat, c, s, j, i + 1, sf, sr, rf, rr, fx, fy, fz, ux, uy, uz, vx, vy, vz, uOff, vOff, time, alpha);
            }
        }
    }

    private static void vertex(BufferBuilder buf, Matrix4f mat, Vec3 c, SonicVapourState s, int j, int i,
                               double sf, double sr, double rf, double rr, double fx, double fy, double fz,
                               double ux, double uy, double uz, double vx, double vy, double vz,
                               float uOff, float vOff, float time, double alpha) {
        double u = j / (double) ALONG, th = i / (double) AROUND * Math.PI * 2.0;
        double r = rf + (rr - rf) * (1 - (1 - u) * (1 - u)), along = sf + (sr - sf) * u;
        double ca = Math.cos(th) * r, sa = Math.sin(th) * r;
        float x = (float) (c.x + fx * along + ux * ca + vx * sa);
        float y = (float) (c.y + fy * along + uy * ca + vy * sa);
        float z = (float) (c.z + fz * along + uz * ca + vz * sa);
        buf.vertex(mat, x, y, z).color(0.96f, 0.97f, 1.0f, (float) Math.min(1, alpha * profile(u) * edge(u, th, time)))
                .uv(i / (float) AROUND * 3f + uOff, (float) u * 0.8f + vOff).endVertex();
    }

    /** Soft front (smoothstep over the first 35 %), denser toward the back. */
    static double profile(double u) {
        double soft = Math.min(1, u / 0.35);
        return soft * soft * (3 - 2 * soft) * (0.65 + 0.35 * u);
    }

    /** Ragged rear edge: around the cone the cloud ends 0-30 % early, drifting slowly. */
    static double edge(double u, double th, double time) {
        double jag = 0.5 + 0.5 * Math.sin(th * 3.0 + time * 0.7) * Math.sin(th * 5.0 - time * 0.45 + 2.0);
        double a = 0.97 - 0.3 * jag, b = 1.0 - 0.3 * jag, k = Math.max(0, Math.min(1, (u - a) / (b - a)));
        return 1 - k * k * (3 - 2 * k);
    }
}
