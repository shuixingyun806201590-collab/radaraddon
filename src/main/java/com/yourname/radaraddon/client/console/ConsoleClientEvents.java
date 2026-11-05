package com.yourname.radaraddon.client.console;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 客户端 FORGE 总线：准星点 / 滚轮 / 拖动 tick / 端口悬停 HUD（D2b）/ 断线清理（照 {@code SensorDisplayClientEvents}）。 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ConsoleClientEvents {

    private ConsoleClientEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void rightClick(PlayerInteractEvent.RightClickBlock e) {
        ConsoleClientInteract.onRightClick(e);
    }

    /** 摇杆鼠标操控中：右键 = 退出（不再交给方块 / 物品），左键吃掉（免得误拆台子）。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useKey(InputEvent.InteractionKeyMappingTriggered e) {
        if (!ConsoleStickCapture.active()) return;
        if (e.isUseItem()) ConsoleStickCapture.exit();
        if (e.isUseItem() || e.isAttack()) {
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        ConsoleClientInteract.onScroll(e);
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ConsoleClientInteract.tick();
        ConsoleStickCapture.tick();
        ConsoleClientCable.tick();
        ConsoleBuzzerSounds.tick();
    }

    /** 端口悬停提示：名称 · 方向 · 类型 · 当前值（TK-007 §3.4） */
    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        ConsoleClientCable.drawHud(e.getGuiGraphics(), e.getWindow().getGuiScaledWidth(), e.getWindow().getGuiScaledHeight());
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ConsoleClientInteract.reset();
        ConsoleClientLease.clear();
        ConsoleClientCable.reset();
        ConsoleBuzzerSounds.clear();
        ConsoleCrtRenderer.reset();
        ConsoleCoreDisplayCache.clear();
        com.yourname.radaraddon.console.ConsoleFcStare.clear();
    }
}
