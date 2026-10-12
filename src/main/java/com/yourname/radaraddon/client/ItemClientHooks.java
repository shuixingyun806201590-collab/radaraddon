package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.AamRackConfigScreen;
import com.yourname.radaraddon.client.screen.CannonScopeConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/** 手持物品开设置屏；由 {@code SafeClientDispatch} 反射调用，物品类常量池不含 Minecraft。 */
public final class ItemClientHooks {

    private ItemClientHooks() {}

    public static void openAamRackConfig(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AamRackConfigScreen) return;
        mc.setScreen(new AamRackConfigScreen(hand, false));
    }

    public static void openRocketRackConfig(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AamRackConfigScreen) return;
        mc.setScreen(new AamRackConfigScreen(hand, false, true));
    }

    public static void openBombRackConfig(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AamRackConfigScreen) return;
        mc.setScreen(new AamRackConfigScreen(hand, true));
    }

    public static void openCannonScopeConfig(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CannonScopeConfigScreen) return;
        mc.setScreen(new CannonScopeConfigScreen(hand));
    }

    public static void openModernCannonScopeConfig(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.ModernCannonScopeConfigScreen) return;
        mc.setScreen(new com.yourname.radaraddon.client.screen.ModernCannonScopeConfigScreen(hand));
    }

    public static void openLaserPointerConfig(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.LaserPointerScreen) return;
        mc.setScreen(new com.yourname.radaraddon.client.screen.LaserPointerScreen(hand));
    }
}
