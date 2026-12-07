package com.yourname.radaraddon.testflight.craft.client;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CraftKeys {
    private static KeyMapping key(String name,int key){return new KeyMapping(name,KeyConflictContext.IN_GAME,InputConstants.Type.KEYSYM,key,"控制学飞行辅助");}
    public static final KeyMapping UP=key("增加油门",GLFW.GLFW_KEY_PAGE_UP), DOWN=key("降低油门",GLFW.GLFW_KEY_PAGE_DOWN),
        PITCH_UP=key("控制学：抬头",GLFW.GLFW_KEY_DOWN),PITCH_DOWN=key("控制学：低头",GLFW.GLFW_KEY_UP),
        LEFT=key("控制学：向左滚转",GLFW.GLFW_KEY_LEFT),RIGHT=key("控制学：向右滚转",GLFW.GLFW_KEY_RIGHT),
        LEVEL=key("控制学：一键回平",GLFW.GLFW_KEY_H), MODE=key("控制学：切换鼠标／手动",GLFW.GLFW_KEY_RIGHT_ALT);
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){for(var k:new KeyMapping[]{UP,DOWN,PITCH_UP,PITCH_DOWN,LEFT,RIGHT,MODE,LEVEL})e.register(k);}
}
