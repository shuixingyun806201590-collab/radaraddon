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
    static final VarHandle camera,centered,rail,bar,heli,selected,foes;
    static {
        try{
            var c=OperationScreen.class;
            var lookup=MethodHandles.privateLookupIn(c,MethodHandles.lookup());
            camera=lookup.findVarHandle(c,"camera",WorldMapView.class);
            centered=lookup.findVarHandle(c,"centered",boolean.class);
            rail=lookup.findVarHandle(c,"rail",int.class);
            bar=lookup.findVarHandle(c,"bar",int.class);
            var map=c.getDeclaredField("heli").getType();
            heli=lookup.findVarHandle(c,"heli",map);
            var state=MethodHandles.privateLookupIn(map,MethodHandles.lookup());
            selected=state.findVarHandle(map,"selected",java.util.Set.class);
            foes=state.findVarHandle(map,"foes",net.minecraft.nbt.ListTag.class);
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
        view.pxPerBlock=Math.max(.08,Math.min(.8,(bottom-143)/245.));
        double clickY=53;
        view.center(HeliProbe.ax,HeliProbe.az+(30+(bottom-36)*.5-clickY)/view.pxPerBlock);
        var state=heli.get(screen);
        if(!((java.util.Set<?>)selected.get(state)).contains(HeliProbe.sortie)){
            if(frames%10==8)((net.minecraft.client.gui.screens.Screen)screen).mouseClicked(right*.5,clickY,0);
            return;
        }
        var contacts=(net.minecraft.nbt.ListTag)foes.get(state);
        for(int i=0;i<contacts.size();i++){
            var tag=contacts.getCompound(i);
            if(!tag.hasUUID("mob") || !tag.getUUID("mob").equals(HeliProbe.target.getUUID()))continue;
            double x=right*.5+(tag.getDouble("x")-HeliProbe.ax)*view.pxPerBlock;
            double y=clickY+(tag.getDouble("z")-HeliProbe.az)*view.pxPerBlock;
            HeliProbe.clicked=((net.minecraft.client.gui.screens.Screen)screen).mouseClicked(x,y,1);
            break;
        }
    }
}
