package com.yourname.radaraddon.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.network.CompanyHallActionPacket.Action;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.tank.client.TankSeatClient;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class DailyMissionHudCue {
    private static final DailyMissionCueState STATE=new DailyMissionCueState();
    private static String line="";
    private static int heading;

    private DailyMissionHudCue() {}

    static void accept(CompanySnapshot snapshot) {
        STATE.accept(snapshot);
        DailyMissionXaeroLayer.invalidate();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        accept(null);
        line="";
    }

    static DailyMission current() {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.level.dimension()!=Level.OVERWORLD || mc.player==null) return null;
        return STATE.current(mc.player.getUUID());
    }

    private static boolean flying(Minecraft mc) {
        var player=mc.player;
        if (!player.isPassenger() || CraftClient.coldSeat()) return false;
        var ship=VsPhysics.seatedShip(player);
        if (ship==null) return false;
        if (CraftClient.flightControlActive()) return true;
        boolean driving=TankSeatClient.active() || player.getRootVehicle().getControllingPassenger()==player
                || TrackDriveFx.isTrackShip(VsPhysics.shipId(ship));
        return driving && VsPhysics.linearVelocity(ship).lengthSqr()>1;
    }

    private static boolean visible(Minecraft mc) {
        return mc.screen==null && !mc.options.hideGui && !mc.isPaused() && mc.player.isAlive() && !mc.player.isSpectator();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var m=current();
        if (m==null) return;
        var mc=Minecraft.getInstance();
        long now=Util.getMillis();
        boolean visible=visible(mc);
        int cue=STATE.next(now,visible,STATE.needsVehicle() && flying(mc));
        if (cue!=0) {
            Action ack=cue==DailyMissionCueState.FIRST ? Action.FIRST_CUE_SEEN : Action.VEHICLE_CUE_SEEN;
            RadarAddonNetwork.sendToServer(new CompanyHallActionPacket(ack,m.id,0,"",BlockPos.ZERO));
        }
        if (!visible || cue==0 && STATE.alpha(now)==0) return;
        var observer=VsPhysics.viewerPosition(mc.player);
        int x=DailyMissionXaeroLayer.moving(m) ? m.movingX : m.x;
        int z=DailyMissionXaeroLayer.moving(m) ? m.movingZ : m.z;
        double dx=x-observer.x,dz=z-observer.z;
        heading=DailyMissionBearing.degrees(dx,dz);
        line=(m.kind.fighter() ? "[空战] " : "[对地] ")+m.kind.title()+"  ·  方位 "
                +DailyMissionBearing.compass(heading)+"  ·  "+DailyMissionBearing.range(dx,dz)+"  ·  X "+x+"  Z "+z;
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        float a=STATE.alpha(Util.getMillis());
        if (a<.025f || current()==null) return;
        var mc=Minecraft.getInstance();
        if (!visible(mc)) return;
        var g=event.getGuiGraphics();
        int w=mc.font.width(line)+35;
        float scale=Math.min(1,(g.guiWidth()-16f)/w);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate((g.guiWidth()-w*scale)/2,Math.max(12,g.guiHeight()*.105f),160);
            pose.scale(scale,scale,1);
            g.fill(0,0,w,16,(int)(147*a)<<24 | 0x091d1b);
            int accent=(int)(239*a)<<24 | 0x7ce1c7;
            g.fill(0,0,2,16,accent);
            g.drawString(mc.font,line,23,4,(int)(249*a)<<24 | 0xeaf7ee,false);
            pose.translate(12,8,0);
            pose.mulPose(Axis.ZP.rotationDegrees(heading-mc.gameRenderer.getMainCamera().getYRot()-180f));
            g.fill(-1,-5,1,5,accent);
            for (int i=1;i<=3;i++) g.fill(-i-1,-5+i,i+1,-4+i,accent);
        } finally {
            pose.popPose();
        }
    }
}
