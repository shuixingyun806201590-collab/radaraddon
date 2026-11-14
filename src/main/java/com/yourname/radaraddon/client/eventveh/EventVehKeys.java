package com.yourname.radaraddon.client.eventveh;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * PL-010 活动载具键位（选项 → 控制可改）：OP 采集准星船（用户 11-10：默认不绑定，原 F7；要用请在控制里自己绑），F6 打开召唤面板。
 * 顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class EventVehKeys {
    public static final KeyMapping CAPTURE = new KeyMapping("活动载具：保存准星目标（OP）", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.radaraddon");
    public static final KeyMapping PANEL = new KeyMapping("活动载具：召唤面板", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F6, "key.categories.radaraddon");

    private EventVehKeys() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(CAPTURE);
        event.register(PANEL);
    }
}
