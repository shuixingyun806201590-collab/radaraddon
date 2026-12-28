package com.yourname.radaraddon.ai.ground.guards;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class AssaultCamera {
    static int due;
    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent e){
        int t=AssaultProbe.elapsed;
        if(e.phase!=TickEvent.Phase.END||t<due||AssaultProbe.done)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.screen!=null)return;
        mc.options.hideGui=true;
        due=t+20;
        Screenshot.grab(mc.gameDirectory,String.format("push-%04d.png",t),mc.getMainRenderTarget(),msg->{});
    }
}
