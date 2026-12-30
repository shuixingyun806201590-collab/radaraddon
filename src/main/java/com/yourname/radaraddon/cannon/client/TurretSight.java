package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.cannon.BellyTurretAim;
import com.yourname.radaraddon.cannon.BellyTurretCannonBlockEntity;
import com.yourname.radaraddon.cannon.seat.TurretInputPacket;
import com.yourname.radaraddon.cannon.seat.TurretPosePacket;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class TurretSight {
    private static final int WHITE=0xffddf6ef, RED=0xffff6252;
    private static int lastSeat=-1, lastTick=-1;
    private static Vec3 lastRay, lastLens, impact;
    private static int lastVehicle=-1;
    private static com.yourname.radaraddon.cannon.TurretLaunch lastLaunch;
    private static long lastImpactTick;
    private TurretSight() {}

    public static void receive(TurretPosePacket packet) {
        var level=Minecraft.getInstance().level;
        if (level==null || !level.dimension().location().equals(packet.dimension())) return;
        if (ExistingBlockEntities.get(level,packet.mount()) instanceof BellyTurretCannonBlockEntity gun) {
            float y=gun.yawDegrees(1), p=gun.pitchDegrees(1);
            gun.receivePose(packet.pose(),packet.dispersion());
            if (Math.abs(y-gun.yawDegrees(1))+Math.abs(p-gun.pitchDegrees(1))>=2.8)
                CannonAudioClient.servo(gun);
        }
    }

    public static Vec3 input(Minecraft mc) {
        int mode=CraftClient.turretMode();
        if (mode==0) return null;
        Vec3 camera=HudWorldProjector.centerRay(mc).direction();
        var assisted=mode==1 ? CraftClient.aimDirection() : null;
        if (mode==1 && (FlightPhotoView.selected() || LaserPodClientController.isActive()))
            assisted=camera;
        return BellyTurretAim.input(mode,assisted,camera);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        syncLens(Minecraft.getInstance());
    }

    public static void syncLens(Minecraft mc) {
        if (CraftClient.coldSeat() || mc.level==null || mc.player==null || !mc.player.isAlive() || mc.player.isSpectator()
                || !(mc.player.getVehicle() instanceof Seat2Entity seat) || mc.getConnection()==null
                || mc.isPaused() || mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive()
                || MissileChaseCamController.isActive() || LaserPodClientController.isWsoSession()) {
            lastSeat=-1;
            lastRay=lastLens=impact=null;
            lastVehicle=-1;
            lastLaunch=null;
            return;
        }
        var ship=VsPhysics.clientCarrier(mc.player);
        if (ship==null || CannonRadarClient.turret(ship.getId())==null) return;
        Vec3 view=input(mc);
        if (!BellyTurretAim.valid(view)) return;
        Vec3 lens=VsPhysics.pointToLocal(ship,HudWorldProjector.centerRay(mc).origin(),true);
        if (lens==null || !Double.isFinite(lens.lengthSqr())) return;
        int tick=mc.player.tickCount;
        if (seat.getId()==lastSeat && lastRay!=null && lastRay.distanceToSqr(view)<1.e-8
                && lastLens!=null && lastLens.distanceToSqr(lens)<1.e-6 && tick>=lastTick && tick-lastTick<4) return;
        lastSeat=seat.getId();
        TurretInputPacket.send(lastSeat,lens,view);
        lastLens=lens;
        lastRay=view;
        lastTick=tick;
    }

    public static Vec3 aimPoint(Minecraft mc) {
        if (mc.player==null || mc.level==null) return null;
        var ship=VsPhysics.clientCarrier(mc.player);
        if (ship==null) return null;
        var ray=HudWorldProjector.centerRay(mc);
        Vec3 eye=ray.origin();
        var hit=WorldShipRayClip.clip(mc.level,eye,eye.add(ray.direction().scale(600)),ship.getId());
        return hit.miss() ? null : hit.location();
    }

    public static Vec3 predictedImpact(Minecraft mc) {
        return mc.player!=null && mc.level!=null && mc.player.getVehicle()!=null && lastVehicle==mc.player.getVehicle().getId()
                && Math.abs(mc.level.getGameTime()-lastImpactTick)<=2 ? impact : null;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void draw(RenderGuiEvent.Post e) {
        var mc=Minecraft.getInstance();
        if (CraftClient.coldSeat() || mc.player==null || mc.level==null || mc.screen!=null || mc.options.hideGui
                || !(mc.player.getVehicle() instanceof Seat2Entity) || MissileChaseCamController.isActive()
                || LaserPodClientController.isWsoSession()) return;
        var ship=VsPhysics.clientCarrier(mc.player);
        if (ship==null) return;
        var mount=CannonRadarClient.turret(ship.getId());
        if (mount==null || !(ExistingBlockEntities.get(mc.level,mount) instanceof BellyTurretCannonBlockEntity gun)) return;
        var g=e.getGuiGraphics();
        int w=g.guiWidth(), h=g.guiHeight(), cx=w/2, cy=h/2;
        String mode=gun.trackingMode();
        int ink=gun.canFire() ? WHITE : RED;
        String status=gun.canFire() ? ("MOUSE".equals(mode) ? "" : "  TRK "+mode) : "  GIMBAL LIM";
        HmdSymbology.textCentered(g,mc.font,"30MM TURRET"+status+"  ·  "+gun.rounds(),cx,h-49,ink);
        // Use the same synchronized pose as the server's shot, including the first ready tick.
        var launch=gun.launch(ship,1);
        if (lastVehicle!=mc.player.getVehicle().getId() || lastImpactTick!=mc.level.getGameTime()
                || !java.util.Objects.equals(launch,lastLaunch)) {
            lastVehicle=mc.player.getVehicle().getId();
            lastImpactTick=mc.level.getGameTime();
            lastLaunch=launch;
            impact=launch==null ? null : launch.impact(mc.level,ship.getId(),mc.player.getUUID());
        }
        if (impact==null) return;
        int[] p=HudWorldProjector.project(mc,impact,cx,cy,w,h);
        if (gun.canFire()) ink=0xff83ff8e;
        if (p==null || p.length<3) return;
        if (p[2]==0) {
            HmdSymbology.drawCaret(g,p[0],p[1],Integer.compare(p[0],cx),Integer.compare(p[1],cy),ink);
            return;
        }
        int x=p[0],y=p[1];
        g.fill(x-6,y,x-1,y+1,ink);
        g.fill(x+2,y,x+7,y+1,ink);
        g.fill(x,y-6,x+1,y-1,ink);
        g.fill(x,y+2,x+1,y+7,ink);
        g.fill(x,y,x+1,y+1,ink);
    }
}
