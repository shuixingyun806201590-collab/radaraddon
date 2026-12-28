package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.campaign.client.OperationScreen;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import java.lang.invoke.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class HeliProbeUi {
    static final VarHandle camera,centered,rail,bar;
    static {
        try{
            var c=OperationScreen.class;
            var lookup=MethodHandles.privateLookupIn(c,MethodHandles.lookup());
            camera=lookup.findVarHandle(c,"camera",WorldMapView.class);
            centered=lookup.findVarHandle(c,"centered",boolean.class);
            rail=lookup.findVarHandle(c,"rail",int.class);
            bar=lookup.findVarHandle(c,"bar",int.class);
        }catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    static int frames;
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !HeliProbe.open || System.getProperty("tk017.clientId")==null)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null)return;
        if(!(mc.screen instanceof OperationScreen screen)){
            mc.setScreen(new OperationScreen(null,BlockPos.ZERO));return;
        }
        if(HeliProbe.clicked || ++frames<28)return;
        centered.set(screen,true);
        WorldMapView view=(WorldMapView)camera.get(screen);
        int right=(int)rail.get(screen),bottom=(int)bar.get(screen);
        // Reserve the lower 65 px for the panel and leave space for the rotor label.
        view.pxPerBlock=Math.min(.8,(bottom-143)/245.);
        double clickY=53;
        view.center(HeliProbe.ax,HeliProbe.az+(30+(bottom-36)*.5-clickY)/view.pxPerBlock);
        HeliProbe.clicked=screen.mouseClicked(right*.5,clickY,0);
    }
}
