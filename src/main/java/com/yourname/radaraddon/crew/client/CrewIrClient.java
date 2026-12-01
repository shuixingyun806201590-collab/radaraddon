package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A confirmed, short-lived IR indication; input never includes a target or a weapon address. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewIrClient {
    private static CrewIrStatePacket state;
    private static Level world;
    private static long received;
    private static boolean down;
    private CrewIrClient() {}
    private static boolean optical() { return CrewOpticalClient.active()||com.yourname.radaraddon.client.LaserPodClientController.isActive; }
    public static CrewIrStatePacket state() {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        return state!=null&&mc.level!=null&&mc.level==world&&status!=null&&state.ship()==CrewWeaponsClient.ship()
            &&state.epoch()==status.weaponEpoch&&mc.level.getGameTime()>=received&&mc.level.getGameTime()-received<=12?state:null;
    }
    public static void receive(CrewIrStatePacket p) {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        if(mc.level==null||status==null||p.ship()!=CrewWeaponsClient.ship()||p.epoch()!=status.weaponEpoch)return;
        state=p;world=mc.level;received=mc.level.getGameTime();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        boolean pressed=CrewGunKeys.IR_SEARCH.isDown(),edge=pressed&&!down;down=pressed;
        while(CrewGunKeys.IR_SEARCH.consumeClick()) { }
        var mc=Minecraft.getInstance();
        if(CrewWeaponsClient.ship()<0) { state=null;world=null;return; }
        // I belongs to the original EO rack camera while that view owns input. Do not queue a toggle for later.
        if(edge&&mc.screen==null&&!optical())CrewWeaponsClient.tool(CrewWeaponTools.IR);
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();var list=CrewWeaponsClient.list();var status=CrewGunView.status();
        if(mc.screen!=null||mc.options.hideGui||optical()||CrewWeaponsClient.ship()<0||list==null||status==null
            ||list.epoch()!=status.weaponEpoch||!list.tools().supports(CrewWeaponTools.IR))return;
        var p=state();var g=event.getGuiGraphics();
        Component detail=p==null?Component.translatable(list.tools().on(CrewWeaponTools.IR)?"crew.radaraddon.weapon_wait":"crew.radaraddon.off"):
            Component.translatable(p.enabled()?"crew.radaraddon.ir_state."+p.code():"crew.radaraddon.off");
        var text=Component.translatable("crew.radaraddon.ir_hud",CrewGunKeys.IR_SEARCH.getTranslatedKeyMessage(),detail);
        int color=p!=null&&p.enabled()&&p.code()==IrCaptureRules.CAPTURED?0xFF91D6A1:0xFFD8CC9F;
        String line=mc.font.plainSubstrByWidth(text.getString(),Math.max(80,g.guiWidth()/2-20));
        g.fill(6,39,Math.min(g.guiWidth()-6,mc.font.width(line)+14),65,0xD0212827);g.drawString(mc.font,line,10,42,color,false);
        float signal=p!=null&&p.enabled()&&Float.isFinite(p.signal())?Math.max(0,Math.min(1,p.signal())):0;
        g.fill(10,57,110,61,0xFF48534D);g.fill(10,57,10+Math.round(signal*100),61,color);
        if(p==null||!p.enabled()||p.origin()==null||p.axis()==null||!Double.isFinite(p.origin().lengthSqr())||!Double.isFinite(p.axis().lengthSqr()))return;
        var point=p.origin().add(p.axis().scale(1000));
        int[] xy=com.yourname.radaraddon.client.hmd.HudWorldProjector.projectOnScreen(mc,point,g.guiWidth(),g.guiHeight());
        if(xy==null)return;int x=xy[0],y=xy[1],r=p.code()==IrCaptureRules.CAPTURED?5:9;
        g.fill(x-r,y-r,x+r+1,y-r+1,color);g.fill(x-r,y+r,x+r+1,y+r+1,color);
        g.fill(x-r,y-r,x-r+1,y+r,color);g.fill(x+r,y-r,x+r+1,y+r,color);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { state=null;world=null;down=false; }
}
