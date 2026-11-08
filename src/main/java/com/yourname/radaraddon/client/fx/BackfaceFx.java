package com.yourname.radaraddon.client.fx;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ClientRecoilHandler;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.particle.BackfaceChipParticle;
import com.yourname.radaraddon.destruction.BackfaceFxPayload;
import com.yourname.radaraddon.destruction.BackfaceMath;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * OP-01 client effect: glow on the back face, a cone of hot chips, an expanding ring inside the space behind, puff,
 * smoke, ash and small flames, plus a low thump and a short shake for a local player inside R. Everything is placed
 * in the hit domain's own frame and re-read every tick/frame, so it stays on a moving ship. Counts follow vanilla's
 * particle setting (all / decreased / minimal = 1 / 0.5 / 0.2; minimal keeps only the glow and the ring).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BackfaceFx {
    private BackfaceFx() {}

    private static final List<BackfaceBurst> ACTIVE = new ArrayList<>();
    private static final int MAX_ACTIVE = 16;
    /** Kept alive past the ring so chips can still ride the ship until they fade. */
    private static final int LIFE = 36;
    private static final int GLOW_TICKS = 5, RING_GROW = 10, RING_FADE = 6;
    private static final double CONE = Math.toRadians(35);
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("backface", 16384);

    public static void accept(BackfaceFxPayload p) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || p == null || !p.finite()) return;
        if (!level.dimension().location().toString().equals(p.dimension())) return;
        Object ship = null;
        if (p.shipId() != 0) {
            ship = VsPhysics.shipById(level, p.shipId());
            if (ship == null) return; // ship not loaded here: nothing to anchor to, play nothing
        }
        double quality = quality(mc);
        boolean minimal = mc.options.particles().get() == ParticleStatus.MINIMAL;
        BackfaceBurst burst = new BackfaceBurst(p, ship, minimal ? 0 : (int) Math.round(6 * quality));
        if (!burst.refresh()) return;
        while (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.remove(0);
        ACTIVE.add(burst);
        spawn(mc, level, burst, quality, minimal);
        localPlayer(mc, burst);
    }

    static double quality(Minecraft mc) {
        return switch (mc.options.particles().get()) {
            case ALL -> 1.0;
            case DECREASED -> 0.5;
            case MINIMAL -> 0.2;
        };
    }

    private static void spawn(Minecraft mc, ClientLevel level, BackfaceBurst b, double quality, boolean minimal) {
        Random rng = new Random(b.payload.seed());
        Vec3 at = b.world;
        Vec3 dir = b.vectorToWorld(b.localDir);
        dir = dir.lengthSqr() < 1e-12 ? new Vec3(0, -1, 0) : dir.normalize();
        float r = b.payload.radius();
        // Ring puff: always (scaled), it belongs with the ring.
        int poof = Math.max(2, (int) Math.round(12 * quality));
        for (int i = 0; i < poof; i++) {
            double a = rng.nextDouble() * Math.PI * 2, s = 0.12 + rng.nextDouble() * 0.1;
            level.addParticle(ParticleTypes.POOF, at.x, at.y, at.z, Math.cos(a) * s, (rng.nextDouble() - 0.5) * 0.06, Math.sin(a) * s);
        }
        if (minimal) return;
        Vec3[] basis = basis(dir);
        int chips = (int) Math.round(BackfaceMath.particles(b.payload.power()) * quality);
        double cosMax = Math.cos(CONE);
        for (int i = 0; i < chips; i++) {
            double cos = 1 - rng.nextDouble() * (1 - cosMax), sin = Math.sqrt(Math.max(0, 1 - cos * cos));
            double phi = rng.nextDouble() * Math.PI * 2;
            Vec3 v = dir.scale(cos).add(basis[0].scale(sin * Math.cos(phi))).add(basis[1].scale(sin * Math.sin(phi)));
            double speed = (7 + rng.nextDouble() * 12) / 20.0; // 7..19 blocks per second
            Vec3 from = at.subtract(dir.scale(0.35));
            Particle chip = mc.particleEngine.createParticle(ModParticles.BACKFACE_CHIP.get(), from.x, from.y, from.z,
                    v.x * speed, v.y * speed, v.z * speed);
            if (chip instanceof BackfaceChipParticle c) c.attach(b);
        }
        int smoke = (int) Math.round(10 * quality);
        for (int i = 0; i < smoke; i++) {
            Vec3 p = at.add(jitter(rng, 0.4));
            Vec3 v = dir.scale(0.01 + rng.nextDouble() * 0.015).add(0, 0.008, 0);
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y, p.z, v.x, v.y, v.z);
        }
        int ash = (int) Math.round(24 * quality);
        for (int i = 0; i < ash; i++) {
            Vec3 p = at.add(jitter(rng, Math.max(0.5, r * 0.5)));
            level.addParticle(ParticleTypes.WHITE_ASH, p.x, p.y, p.z, 0, 0, 0);
        }
    }

    private static Vec3 jitter(Random rng, double s) {
        return new Vec3((rng.nextDouble() - 0.5) * 2 * s, (rng.nextDouble() - 0.5) * 2 * s, (rng.nextDouble() - 0.5) * 2 * s);
    }

    /** Two unit vectors perpendicular to d and to each other. */
    static Vec3[] basis(Vec3 d) {
        Vec3 ref = Math.abs(d.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = d.cross(ref).normalize();
        return new Vec3[]{u, d.cross(u).normalize()};
    }

    private static void localPlayer(Minecraft mc, BackfaceBurst b) {
        if (mc.player == null) return;
        double d = mc.player.getEyePosition().distanceTo(b.world);
        float r = b.payload.radius();
        if (d > r + 1) return;
        float near = (float) Math.max(0, 1 - d / (r + 1));
        mc.getSoundManager().play(new BackfaceRumbleSound(b.world, 0.6f + 0.6f * near));
        ClientRecoilHandler.triggerScreenShake(0.5f + 0.7f * near, 6); // 0.3 s
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        // START: the frame (and so each chip's shift) is fresh before the particle engine ticks.
        if (event.phase != TickEvent.Phase.START || ACTIVE.isEmpty()) return;
        if (Minecraft.getInstance().level == null) { ACTIVE.clear(); return; }
        Iterator<BackfaceBurst> it = ACTIVE.iterator();
        while (it.hasNext()) {
            BackfaceBurst b = it.next();
            b.age++;
            if (!b.lost) b.refresh();
            if (b.age > LIFE) it.remove();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ACTIVE.isEmpty()) return;
        float partial = event.getPartialTick();
        boolean glows = false, rings = false;
        for (BackfaceBurst b : ACTIVE) {
            float t = b.age + partial;
            glows |= t < GLOW_TICKS;
            rings |= t >= 1 && t < RING_GROW + RING_FADE;
        }
        if (!glows && !rings || !MESH.tryEnter()) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            Vec3 cam = event.getCamera().getPosition();
            pose.translate(-cam.x, -cam.y, -cam.z);
            Matrix4f mat = pose.last().pose();
            for (BackfaceBurst b : ACTIVE) b.refreshRender();
            RenderSystem.enableBlend();
            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            if (glows) {
                // Additive: the glow brightens the face it sits on.
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                for (BackfaceBurst b : ACTIVE) glow(buf, mat, b, b.age + partial);
                MESH.drawIfBuilding();
            }
            if (rings) {
                RenderSystem.defaultBlendFunc();
                BufferBuilder buf = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                for (BackfaceBurst b : ACTIVE) ring(buf, mat, b, b.age + partial);
                MESH.drawIfBuilding();
            }
        } catch (RuntimeException e) {
            MESH.discardQuiet();
            throw e;
        } finally {
            pose.popPose();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            MESH.exit();
        }
    }

    /** Back-face glow: a lit square on the face the effect came through, orange to dark red, gone by tick 5. */
    private static boolean glow(BufferBuilder buf, Matrix4f mat, BackfaceBurst b, float t) {
        if (t >= GLOW_TICKS) return false;
        float f = 1 - t / GLOW_TICKS;
        Vec3 n = b.normal;
        Vec3[] uv = basis(n);
        // The face sits half a block behind the back point (towards the hit); lift it off the face a little.
        Vec3 c = n.scale(-0.5 + 0.02);
        quad(buf, mat, b, c, uv[0], uv[1], 0.5, 1f, 0.35f + 0.3f * f, 0.08f, 0.85f * f);
        quad(buf, mat, b, c.add(n.scale(0.01)), uv[0], uv[1], 1.1, 1f, 0.25f, 0.05f, 0.30f * f);
        return true;
    }

    /** Pressure ring: a cream annulus in the local horizontal plane, out to R by tick 10, faded by tick 16. */
    private static boolean ring(BufferBuilder buf, Matrix4f mat, BackfaceBurst b, float t) {
        if (t < 1 || t >= RING_GROW + RING_FADE) return false;
        float r = b.payload.radius();
        double grow = Math.min(1, (t - 1) / (RING_GROW - 1));
        double outer = 0.3 + (r - 0.3) * (1 - (1 - grow) * (1 - grow));
        double inner = Math.max(0, outer - 0.35 - 0.1 * r);
        float alpha = (t < RING_GROW ? 0.45f : 0.45f * (1 - (t - RING_GROW) / RING_FADE));
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
            Vec3 o0 = b.toRender(Math.cos(a0) * outer, 0, Math.sin(a0) * outer);
            Vec3 o1 = b.toRender(Math.cos(a1) * outer, 0, Math.sin(a1) * outer);
            Vec3 i1 = b.toRender(Math.cos(a1) * inner, 0, Math.sin(a1) * inner);
            Vec3 i0 = b.toRender(Math.cos(a0) * inner, 0, Math.sin(a0) * inner);
            vertex(buf, mat, o0, 1f, 0.94f, 0.82f, alpha);
            vertex(buf, mat, o1, 1f, 0.94f, 0.82f, alpha);
            vertex(buf, mat, i1, 1f, 0.94f, 0.82f, 0f);
            vertex(buf, mat, i0, 1f, 0.94f, 0.82f, 0f);
        }
        return true;
    }

    private static void quad(BufferBuilder buf, Matrix4f mat, BackfaceBurst b, Vec3 c, Vec3 u, Vec3 v, double h,
                             float red, float green, float blue, float alpha) {
        Vec3[] corners = {c.add(u.scale(-h)).add(v.scale(-h)), c.add(u.scale(h)).add(v.scale(-h)),
                c.add(u.scale(h)).add(v.scale(h)), c.add(u.scale(-h)).add(v.scale(h))};
        for (Vec3 k : corners) vertex(buf, mat, b.toRender(k.x, k.y, k.z), red, green, blue, alpha);
    }

    private static void vertex(BufferBuilder buf, Matrix4f mat, Vec3 p, float r, float g, float b, float a) {
        buf.vertex(mat, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).endVertex();
    }
}
