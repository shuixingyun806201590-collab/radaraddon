package com.yourname.radaraddon.array;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ArrayClient {
    private ArrayClient(){}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){
        e.registerBlockEntityRenderer(ArrayContent.PANEL_ENTITY,ArrayRenderer::new);
        e.registerBlockEntityRenderer(ArrayContent.CORE_ENTITY,ArrayRenderer::new);
    }
    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional e){
        for(String s:new String[]{"naval_panel","naval_edge","naval_corner","naval_core","patriot_base","patriot_face","patriot_turntable","patriot_carriage","patriot_legs"})e.register(ArrayContent.id("custom/fixed_array/"+s));
    }
    public static void open(BlockPos p){
        var mc=Minecraft.getInstance();if(mc.level!=null&&mc.level.getBlockEntity(p) instanceof ArrayPart part)
            mc.setScreen(new ArrayScreen(p,part,mc.level.getBlockState(p).is(ArrayContent.PATRIOT)));
    }
    public static void sync(ArraySyncPacket packet){
        var mc=Minecraft.getInstance();
        if(mc.level==null||!mc.level.dimension().location().equals(packet.dimension())||!packet.pose().valid())return;
        if(!mc.level.hasChunk(packet.pos().getX()>>4,packet.pos().getZ()>>4))return;
        var be=mc.level.getBlockEntity(packet.pos());
        if(be instanceof ArrayPart part)part.configure(packet.pose(),packet.deployed());
        if(be instanceof ArrayCoreEntity core)core.applyClientSync(packet.callsign(),packet.cmdYaw(),packet.cmdPitch(),packet.wiggle());
    }
}
