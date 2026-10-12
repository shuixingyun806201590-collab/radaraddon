package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.ModernCannonScopeActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 面包 cannonscope 物品没有 UseDuration：客户端计时长按开设置、短按进镜。
 * 顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ModernCannonScopeHoldClient {

    public static final int LONG_PRESS_TICKS = 12;

    private static boolean holding;
    private static int holdTicks;
    private static InteractionHand hand = InteractionHand.MAIN_HAND;

    private ModernCannonScopeHoldClient() {}

    public static void begin(InteractionHand usedHand) {
        if (CannonScopeClientController.isActive || CannonScopeClientController.exitGuarded()) return;
        holding = true;
        holdTicks = 0;
        hand = usedHand == null ? InteractionHand.MAIN_HAND : usedHand;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !holding) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || CannonScopeClientController.isActive
                || CannonScopeClientController.exitGuarded()) {
            holding = false;
            return;
        }
        if (mc.screen != null) {
            holding = false;
            return;
        }
        long win = mc.getWindow().getWindow();
        boolean rmb = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (!rmb) {
            if (holdTicks < LONG_PRESS_TICKS && mc.getConnection() != null) {
                RadarAddonNetwork.sendToServer(ModernCannonScopeActionPacket.enter(hand));
            }
            holding = false;
            return;
        }
        holdTicks++;
        if (holdTicks == LONG_PRESS_TICKS) {
            holding = false;
            ItemClientHooks.openModernCannonScopeConfig(hand);
        }
    }
}
