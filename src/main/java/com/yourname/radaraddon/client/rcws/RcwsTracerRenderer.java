package com.yourname.radaraddon.client.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.HitSfxClient;
import com.yourname.radaraddon.rcws.DualTurretEntity;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.network.RcwsImpactPacket;
import com.yourname.radaraddon.network.RcwsShotPacket;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsRound;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Interpolate the shot stream for the shared glow pass. Impacts stay server authoritative. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RcwsTracerRenderer {

    private static final int MAX = 512;
    private static final List<RcwsTrace> LIVE = new ArrayList<>();

    private RcwsTracerRenderer() {}

    public static void onShot(RcwsShotPacket pkt) {
        if (pkt == null) return;
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? pkt.serverTick : mc.level.getGameTime();
        RcwsBallistics.Spec spec = RcwsRound.spec(pkt.weapon);
        boolean dual = RcwsRound.dual(pkt.weapon);
        if (dual && mc.level != null) {
            BlockPos source = BlockPos.of(pkt.source);
            boolean gl = RcwsRound.grenade(pkt.weapon);
            if (mc.level.hasChunkAt(source) && mc.level.getBlockEntity(source) instanceof DualTurretEntity be)
                be.animateShot(pkt.weapon);
            HitSfxClient.turret(pkt.origin, gl, false);
            if (!gl) return; // The aircraft trace packet owns the machine-gun streak.
        }
        Vec3 dir = new Vec3(pkt.dx, pkt.dy, pkt.dz);
        if (dir.lengthSqr() < 1.0E-8) dir = new Vec3(0, 0, 1);
        if (!dual) dir = dir.normalize().scale(spec.speedMps());
        RcwsBallistics.Vec3d pos = new RcwsBallistics.Vec3d(pkt.origin.x, pkt.origin.y, pkt.origin.z);
        RcwsBallistics.Vec3d vel = new RcwsBallistics.Vec3d(dir.x, dir.y, dir.z);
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
        boolean dual = pkt.kind == RcwsImpactPacket.DUAL_GL || pkt.kind == RcwsImpactPacket.DUAL_MG;
        if (dual) HitSfxClient.turret(pkt.at, pkt.kind == RcwsImpactPacket.DUAL_GL, true);
        Iterator<RcwsTrace> it = LIVE.iterator();
        while (it.hasNext()) {
            RcwsTrace t = it.next();
            if (t.id == pkt.roundId) {
                if (RcwsBallistics.grenade(t.spec)) {
                    it.remove();
                    return;
                }
                t.terminalLength = pkt.at.distanceTo(new Vec3(t.pos.x(), t.pos.y(), t.pos.z()));
                t.pos = new RcwsBallistics.Vec3d(pkt.at.x, pkt.at.y, pkt.at.z);
                t.dead = true;
                if (dual && Minecraft.getInstance().level != null) t.tick = Long.MIN_VALUE;
                else it.remove();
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
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || LIVE.isEmpty()
                || ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long game = mc.level.getGameTime();
        Vec3 cam = event.getCamera().getPosition();
        boolean grenades = false;
        Iterator<RcwsTrace> it = LIVE.iterator();
        while (it.hasNext()) {
            RcwsTrace t = it.next();
            while (t.tick < game && t.age < t.spec.lifeTicks() && !t.dead) {
                t.pos = RcwsBallistics.step(t.pos, t.vel, t.spec);
                t.vel = RcwsBallistics.stepVel(t.vel, t.spec);
                t.tick++;
                t.age++;
            }
            // Start the terminal segment on its first visible frame, even if both packets arrived between frames.
            if (t.dead && t.tick == Long.MIN_VALUE) t.tick = game;
            if (t.dead ? t.tick < game : t.age >= t.spec.lifeTicks()) {
                it.remove();
                continue;
            }
            if (RcwsBallistics.grenade(t.spec)) {
                grenades = true;
                continue;
            }
            double speed=t.spec.speedPerTick();
            double u=t.dead ? 0 : Math.min(event.getPartialTick(),t.spec.rangeBlocks()/speed-t.age);
            double vx=t.vel.x()*.05, vy=t.vel.y()*.05, vz=t.vel.z()*.05;
            CannonTraces.vehicle(mc.level,t.id,t.spec==RcwsBallistics.MG || t.spec==RcwsBallistics.DUAL_MG,
                    t.pos.x()-cam.x+u*vx,t.pos.y()-cam.y+u*vy,t.pos.z()-cam.z+u*vz,
                    vx,vy,vz,speed*(t.age+u)+(t.dead ? t.terminalLength : 0));
        }
        if (grenades) DualGrenadeRenderer.draw(event, LIVE, cam);
    }
}
