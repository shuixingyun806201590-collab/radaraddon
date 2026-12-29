package com.yourname.radaraddon.client.eo;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class EoKeys {
    public static final KeyMapping TRACK = key("光电：锁定／解锁（准星下目标；空地即区域跟踪）", GLFW.GLFW_KEY_F);
    public static final KeyMapping UNTRACK = key("光电：解除跟踪", GLFW.GLFW_KEY_G);
    public static final KeyMapping LASER = key("光电：激光照射", GLFW.GLFW_KEY_L);
    public static final KeyMapping CHANNEL = key("光电：电视→热像白热→热像黑热", GLFW.GLFW_KEY_N);
    public static final KeyMapping SEEKER = key("光电：弹头视图", GLFW.GLFW_KEY_V);
    public static final KeyMapping PREVIOUS = key("光电：上一枚在途弹", GLFW.GLFW_KEY_LEFT_BRACKET);
    public static final KeyMapping NEXT = key("光电：下一枚在途弹", GLFW.GLFW_KEY_RIGHT_BRACKET);
    public static final KeyMapping PANEL = key("光电：控制面板", GLFW.GLFW_KEY_P);
    public static final KeyMapping DECLUTTER = key("光电：精简／完整显示", GLFW.GLFW_KEY_X);
    public static final KeyMapping GPS = key("光电：装定GPS点（跟踪点或准星地面点）", GLFW.GLFW_KEY_M);
    public static final KeyMapping RACK_SEEKER = key("光电：选中挂架的导引头视角（人在回路，弹还在架上）", GLFW.GLFW_KEY_I);
    public static final KeyMapping PRECUE = key("光电：吊舱预指（舱外准星处，进吊舱即对准）", GLFW.GLFW_KEY_KP_DECIMAL);
    private EoKeys() {}
    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, InputConstants.Type.KEYSYM, code, "key.categories.radaraddon");
    }
    public static boolean down(KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (key.getValue() < 0) return false;
        return key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                : InputConstants.isKeyDown(window, key.getValue());
    }
    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        for (KeyMapping key : new KeyMapping[]{TRACK, UNTRACK, LASER, CHANNEL, SEEKER, PREVIOUS, NEXT, PANEL, DECLUTTER, GPS, RACK_SEEKER, PRECUE}) event.register(key);
    }
}
