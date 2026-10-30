package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.console.ConsoleSeatContent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** 席位客户端 MOD 总线：乘坐实体不画（椅子方块自己有模型）、Z 贴近键（可改键；与机载 HUD 诱饵键同默认，两者不会同时用）。 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConsoleSeatClient {

    public static final KeyMapping ZOOM = new KeyMapping("key.radaraddon.console_zoom", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, "key.categories.radaraddon");

    private ConsoleSeatClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(ConsoleSeatContent.SEAT_ENTITY, NoopRenderer::new);
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(ZOOM);
    }
}
