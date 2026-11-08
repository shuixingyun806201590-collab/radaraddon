package com.yourname.radaraddon.client.rcws;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.network.RcwsImpactPacket;
import com.yourname.radaraddon.network.RcwsShotPacket;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsRound;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client tracers from Shot/Impact. Own buffer. Does not decide hits. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RcwsTracerRenderer {

    private static final int MAX = 512;
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("rcws-tracer", 8192);
    private static final List<RcwsTrace> LIVE = new ArrayList<>();

    private RcwsTracerRenderer() {}

    public static void onShot(RcwsShotPacket pkt) {
        if (pkt == null) return;
        if (pkt.weapon == RcwsRound.MG && (pkt.roundId % 3) != 0) return;
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? pkt.serverTick : mc.level.getGameTime();
        RcwsBallistics.Spec spec = pkt.weapon == RcwsRound.MG ? RcwsBallistics.MG : RcwsBallistics.CANNON;
        Vec3 dir = new Vec3(pkt.dx, pkt.dy, pkt.dz);
        if (dir.lengthSqr() < 1.0E-8) dir = new Vec3(0, 0, 1);
        else dir = dir.normalize();
        RcwsBallistics.Vec3d pos = new RcwsBallistics.Vec3d(pkt.origin.x, pkt.origin.y, pkt.origin.z);
        RcwsBallistics.Vec3d vel = new RcwsBallistics.Vec3d(dir.x * spec.speedMps(), dir.y * spec.speedMps(), dir.z * spec.speedMps());
        int late = (int) Math.max(0L, Math.min(spec.lifeTicks(), now - pkt.serverTick));
        for (int i = 0; i < late; i++) {
            pos = RcwsBallistics.step(pos, vel, spec);
            vel = RcwsBallistics.stepVel(vel, spec);
        }
        if (LIVE.size() >= MAX) LIVE.remove(0);
        LIVE.add(new RcwsTrace(pkt.roundId, spec, pos, vel, late, now));
    }

    public static void onImpact(RcwsImpactPacket pkt) {
        if (pkt == null) return;
        Iterator<RcwsTrace> it = LIVE.iterator();
        while (it.hasNext()) {
            RcwsTrace t = it.next();
            if (t.id == pkt.roundId) {
                t.pos = new RcwsBallistics.Vec3d(pkt.at.x, pkt.at.y, pkt.at.z);
                t.dead = true;
                it.remove();
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() != null && event.getLevel().isClientSide()) LIVE.clear();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LIVE.clear();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (LIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!MESH.tryEnter()) return;
        long game = mc.level.getGameTime();
        Vec3 cam = event.getCamera().getPosition();
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            Iterator<RcwsTrace> it = LIVE.iterator();
            int drawn = 0;
            while (it.hasNext()) {
                RcwsTrace t = it.next();
                while (t.tick < game && t.age < t.spec.lifeTicks() && !t.dead) {
                    t.pos = RcwsBallistics.step(t.pos, t.vel, t.spec);
                    t.vel = RcwsBallistics.stepVel(t.vel, t.spec);
                    t.tick++;
                    t.age++;
                }
                if (t.age > t.spec.lifeTicks() || t.dead) {
                    it.remove();
                    continue;
                }
                RcwsBallistics.Vec3d tip = RcwsBallistics.step(t.pos, t.vel, t.spec);
                if (drawn < MAX) {
                    float g = t.spec == RcwsBallistics.MG ? 0.85f : 0.55f;
                    float b = t.spec == RcwsBallistics.MG ? 0.2f : 0.15f;
                    vertex(buf, cam, t.pos, 1f, g, b, 0.95f);
                    vertex(buf, cam, tip, 1f, g, b, 0.15f);
                    drawn++;
                }
            }
            if (drawn > 0) MESH.drawIfBuilding();
            else MESH.discardQuiet();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            RenderSystem.disableBlend();
            MESH.exit();
        }
    }

    private static void vertex(BufferBuilder buf, Vec3 cam, RcwsBallistics.Vec3d p, float r, float g, float b, float a) {
        buf.vertex(p.x() - cam.x, p.y() - cam.y, p.z() - cam.z).color(r, g, b, a).endVertex();
    }
}
