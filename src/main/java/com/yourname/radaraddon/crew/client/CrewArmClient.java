package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Bearing-only ARM display, bound to the actual client world and selected weapon epoch. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewArmClient {
    private static CrewArmStatePacket state;
    private static Level world;
    private static long received;
    private static boolean down;
    private CrewArmClient() {}
    private static boolean optical(){return CrewOpticalClient.active()||com.yourname.radaraddon.client.LaserPodClientController.isActive;}
    public static CrewArmStatePacket state() {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        return state!=null&&mc.level!=null&&mc.level==world&&status!=null&&state.ship()==CrewWeaponsClient.ship()
            &&state.epoch()==status.weaponEpoch&&mc.level.getGameTime()>=received&&mc.level.getGameTime()-received<=20?state:null;
    }
    public static void receive(CrewArmStatePacket p) {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        if(mc.level==null||status==null||p.ship()!=CrewWeaponsClient.ship()||p.epoch()!=status.weaponEpoch)return;
        state=p;world=mc.level;received=mc.level.getGameTime();
        if(p.open()&&mc.screen instanceof CrewWeaponToolsScreen&&!optical())mc.setScreen(new CrewArmScreen(p.ship(),p.epoch()));
    }
    public static void action(int action) {
        var list=CrewWeaponsClient.list();var status=CrewGunView.status();
        if(list!=null&&status!=null&&CrewWeaponsClient.ship()>=0&&list.ship()==CrewWeaponsClient.ship()&&list.epoch()==status.weaponEpoch&&list.tools().supports(CrewWeaponTools.ARM))
            CrewNetwork.sendToServer(new CrewArmActionPacket(CrewWeaponsClient.ship(),list.epoch(),action));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        boolean pressed=CrewGunKeys.ARM_NEXT.isDown(),edge=pressed&&!down;down=pressed;
        while(CrewGunKeys.ARM_NEXT.consumeClick()){}
        var mc=Minecraft.getInstance();
        if(CrewWeaponsClient.ship()<0){state=null;world=null;return;}
        // K already operates the original airborne/FCR HUD. Explicit crew receiver buttons remain available.
        if(edge&&mc.screen==null&&!optical()
            &&com.yourname.radaraddon.client.screen.HeadTrackRenderer.activeRadarPos==null
            &&com.yourname.radaraddon.client.screen.HeadTrackRenderer.activeFcrPos==null)action(CrewArmActionPacket.CYCLE);
    }
    public static Component detail(CrewArmStatePacket p) {
        return Component.translatable(p==null?"crew.radaraddon.weapon_wait":"crew.radaraddon.arm_state."+p.state());
    }
    public static String letter(int kind){return switch(kind){case 0->"S";case 1->"T";case 2->"A";case 3->"J";default->"?";};}
    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();var list=CrewWeaponsClient.list();var status=CrewGunView.status();
        if(mc.screen!=null||mc.options.hideGui||optical()||CrewWeaponsClient.ship()<0||list==null||status==null
            ||list.epoch()!=status.weaponEpoch||!list.tools().supports(CrewWeaponTools.ARM))return;
        var p=state();var g=event.getGuiGraphics();int color=p!=null&&p.state()==1?0xFF91D6A1:0xFFD8CC9F;
        String line=mc.font.plainSubstrByWidth(Component.translatable("crew.radaraddon.arm_hud",CrewGunKeys.ARM_NEXT.getTranslatedKeyMessage(),detail(p)).getString(),Math.max(80,g.guiWidth()/2-20));
        g.fill(6,39,Math.min(g.guiWidth()-6,mc.font.width(line)+14),55,0xD0212827);g.drawString(mc.font,line,10,42,color,false);
        if(p==null||!CrewArmHead.finite(p.origin()))return;
        mark(g,p.origin(),p.axis(),"+",0xFF8DA396,3);
        for(var c:p.contacts())mark(g,p.origin(),c.direction(),letter(c.kind()),0xFFB8D3BE,4);
        if(p.state()!=0)mark(g,p.origin(),p.selected(),letter(p.selectedKind()),color,8);
    }
    private static void mark(GuiGraphics g,Vec3 origin,Vec3 direction,String label,int color,int r) {
        if(!CrewArmHead.finite(direction)||direction.lengthSqr()<1e-10)return;
        var mc=Minecraft.getInstance();var xy=com.yourname.radaraddon.client.hmd.HudWorldProjector.projectOnScreen(mc,origin.add(direction.normalize().scale(1000)),g.guiWidth(),g.guiHeight());
        if(xy==null)return;int x=xy[0],y=xy[1];
        g.fill(x-r,y-r,x+r+1,y-r+1,color);g.fill(x-r,y+r,x+r+1,y+r+1,color);
        g.fill(x-r,y-r,x-r+1,y+r,color);g.fill(x+r,y-r,x+r+1,y+r,color);
        g.drawString(mc.font,label,x+r+3,y-4,color,false);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){state=null;world=null;down=false;}
}
