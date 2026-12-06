package com.yourname.radaraddon.testflight.craft.client;
import com.yourname.radaraddon.testflight.craft.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CraftClient {
    private static CraftStatePacket state;
    private static Object level;
    public static void receive(CraftStatePacket p){state=p.mode()==1 || p.mode()==2?p:null;level=Minecraft.getInstance().level;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();
        boolean toggle=false;while(CraftKeys.MODE.consumeClick())toggle=true;
        if(state==null)return;
        if(mc.level!=level || mc.player==null || mc.player.getVehicle()==null || mc.getConnection()==null){state=null;return;}
        int keys=0;
        if(mc.screen==null && mc.isWindowActive()){
            if(CraftKeys.UP.isDown())keys|=1;if(CraftKeys.DOWN.isDown())keys|=2;
            if(CraftKeys.PITCH_UP.isDown())keys|=4;if(CraftKeys.PITCH_DOWN.isDown())keys|=8;
            if(CraftKeys.LEFT.isDown())keys|=16;if(CraftKeys.RIGHT.isDown())keys|=32;if(toggle)keys|=64;
        }
        CraftNetwork.CHANNEL.sendToServer(new CraftInputPacket(state.token(),keys));
        if(mc.player.tickCount%10==0)mc.player.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT,
            "控制学 · %s  |  油门 %.0f%%",state.mode()==1?String.format(java.util.Locale.ROOT,"鼠标辅助 · 目标 %.0f m/s",state.speed()):"键盘手动",state.throttle()*100)),true);
    }
}
