package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonFlight;
import com.yourname.radaraddon.cannon.CannonTracePacket;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Client-only predictions. A launch provides all motion data, a contact can only shorten a trace. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonTraces {
    private static final int CAPACITY = 512;
    private static final LinkedHashMap<Integer, CannonStreak> ACTIVE = new LinkedHashMap<>();
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldGlow("cannon-traces", 65536);
    private static ClientLevel world;

    private CannonTraces() {}

    public static void receive(CannonTracePacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location()) || !VsPhysics.isLiveLevel(level)) return;
        if (level != world) {
            ACTIVE.clear();
            world = level;
        }
        for (var trace : packet.traces()) {
            if (!trace.tracer() || !packet.gun().accepts(trace.ammo())) continue;
            double speedSq = trace.velocity().lengthSqr();
            if (!(speedSq > 1e-10 && speedSq <= 128 * 128) || !Double.isFinite(trace.muzzle().lengthSqr())) continue;
            ACTIVE.remove(trace.id());
            if (ACTIVE.size() >= CAPACITY) ACTIVE.remove(ACTIVE.keySet().iterator().next());
            CannonStreak streak = new CannonStreak(packet.gun(), trace.muzzle(), trace.velocity());
            streak.prepare(level);
            ACTIVE.put(trace.id(), streak);
        }
    }

    /** Use only the first contact. A later APHE burst must never move the head past the entry face. */
    public static void stop(int id, Vec3 point) {
        if (world != Minecraft.getInstance().level || point == null || !Double.isFinite(point.lengthSqr())) return;
        CannonStreak streak = ACTIVE.get(id);
        if (streak == null || streak.hit != null) return;
        streak.hit = point;
        streak.limit();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || world == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) { reset(); return; }
        if (mc.isPaused() || ACTIVE.isEmpty()) return;
        try (ShipRayQuery ignored = ShipRayQuery.open()) {
            var it = ACTIVE.values().iterator();
            while (it.hasNext()) {
                CannonStreak streak = it.next();
                if (streak.terminal || streak.age >= streak.gun.lifetime()) {
                    it.remove();
                } else if (streak.tick != world.getGameTime()) {
                    streak.from = streak.to;
                    streak.velocity = CannonFlight.velocity(streak.gun, streak.velocity);
                    streak.prepare(world);
                }
            }
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()
                || world != Minecraft.getInstance().level || ParticleWaterDepth.skipFrame()) return;
        Vec3 eye = event.getCamera().getPosition();
        double far = RenderSystem.getShaderFogEnd();
        if (!(far > 0)) far = 160;
        far = Math.min(160, far);
        double near = Math.min(far - .001, RenderSystem.getShaderFogStart());
        if (!MESH.tryEnter()) return;
        WorldRenderState state = null;
        try {
            VertexConsumer out = null;
            for (CannonStreak streak : ACTIVE.values()) {
                if (!streak.loaded) continue;
                Vec3 head = streak.terminal ? streak.to : streak.from.lerp(streak.to, event.getPartialTick());
                double distance = head.distanceTo(eye);
                if (distance >= far || distance < .01) continue;
                double length = Math.min(2.7, Math.max(1.8, streak.velocity.length() * .26));
                if (streak.age == 1 || streak.terminal) length = Math.min(length, head.distanceTo(streak.from));
                if (length < .0001) continue;
                if (out == null) {
                    state = new WorldRenderState(false);
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                    RenderSystem.setShaderColor(1, 1, 1, 1);
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(GL11.GL_LEQUAL);
                    RenderSystem.depthMask(false);
                    RenderSystem.disableCull();
                    RenderSystem.enableBlend();
                    RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                    out = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                }
                double opacity = Math.min(1, (far - distance) / (far - near));
                Vec3 tip = head.subtract(eye);
                Vec3 direction = streak.velocity.normalize();
                Vec3 side = tip.cross(direction).normalize();
                if (side.lengthSqr() < .1)
                    side = direction.cross(Math.abs(direction.y) < .99 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
                Vec3 tail = tip.subtract(direction.scale(length));
                Matrix4f pose = event.getPoseStack().last().pose();
                double width = streak.gun.large() ? 1.17 : 1;
                ribbon(out, pose, tail, tip, side.scale(.021 * width), 196, (int)(80 * opacity));
                ribbon(out, pose, tail.lerp(tip, .32), tip, side.scale(.009 * width), 230, (int)(225 * opacity));
            }
            if (out != null) MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            MESH.exit();
            if (state != null) state.close();
        }
    }

    private static void ribbon(VertexConsumer vc, Matrix4f m, Vec3 start, Vec3 end, Vec3 w, int green, int alpha) {
        Vec3 thin = w.scale(.21);
        vertex(vc, m, start, thin, 1, 112, 0);
        vertex(vc, m, start, thin, -1, 112, 0);
        vertex(vc, m, end, w, -1, green, alpha);
        vertex(vc, m, end, w, 1, green, alpha);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 v, Vec3 w, float scale, int green, int alpha) {
        vc.vertex(m, (float)(v.x + w.x * scale), (float)(v.y + w.y * scale), (float)(v.z + w.z * scale))
                .color(alpha == 0 ? 168 : 255, green, green == 230 ? 152 : 54, alpha).endVertex();
    }

    private static void reset() {
        ACTIVE.clear();
        world = null;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) reset();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
}

/** Only the current swept segment is retained. No level, chunk, entity or ship references. */
final class CannonStreak {
    final AircraftCannonProfile gun;
    Vec3 from, to, velocity, hit;
    int age;
    long tick;
    boolean terminal, loaded;

    CannonStreak(AircraftCannonProfile gun, Vec3 from, Vec3 velocity) {
        this.gun = gun;
        this.from = from;
        this.velocity = velocity;
    }

    void prepare(ClientLevel level) {
        age++;
        tick = level.getGameTime();
        to = from.add(velocity);
        if (hit != null) limit();
        // clipWorldBlock skips missing columns itself. Still test the loaded half of a boundary
        // crossing, otherwise a wall just inside the client's terrain would be skipped too.
        var block = WorldShipRayClip.clipWorldBlock(level, from, to);
        if (block != null) {
            to = block.getLocation();
            terminal = true;
        }
        loaded = WorldShipRayClip.loadedColumns(level, from, to);
    }

    void limit() {
        // A contact may arrive ahead of or behind client prediction. Never draw a backwards segment.
        double lengthSq = velocity.lengthSqr();
        double fraction = hit.subtract(from).dot(velocity) / Math.max(1e-12, lengthSq);
        if (fraction > 1 + 1e-7) return;
        if (fraction <= 0) to = from;
        else if (fraction * fraction * lengthSq < from.distanceToSqr(to)) to = from.add(velocity.scale(fraction));
        terminal = true;
    }
}
