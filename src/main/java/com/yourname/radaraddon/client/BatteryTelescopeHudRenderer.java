package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** 炮队镜 HUD：复用光学晕影/密位，状态行显示多数装药与炮组。 */
@OnlyIn(Dist.CLIENT)
public final class BatteryTelescopeHudRenderer {

    private BatteryTelescopeHudRenderer() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hideVanillaCrosshair(RenderGuiOverlayEvent.Pre event) {
        if (!BatteryTelescopeClientController.isActive) return;
        if (event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Post event) {
        if (!BatteryTelescopeClientController.isActive) return;
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;

        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = event.getGuiGraphics();

        CannonScopeOptics.renderBattery(
                g, mc,
                BatteryTelescopeClientController.reticle(),
                BatteryTelescopeClientController.milTable(),
                BatteryTelescopeClientController.zeroMil(),
                BatteryTelescopeClientController.effectiveFovDeg(),
                BatteryTelescopeClientController.rangeZero());

        int h = mc.getWindow().getGuiScaledHeight();
        int banks = BatteryTelescopeClientController.bankCount();
        if (banks > 0) {
            StringBuilder sb = new StringBuilder("炮组 ");
            int sel = BatteryTelescopeClientController.selectedBank();
            var counts = BatteryTelescopeClientController.bankGunCounts();
            for (int i = 0; i < banks; i++) {
                if (i > 0) sb.append(' ');
                int guns = i < counts.size() ? counts.get(i) : 0;
                if (i == sel) {
                    sb.append("[").append(i + 1).append(":").append(guns).append("门]");
                } else {
                    sb.append(i + 1).append(":").append(guns);
                }
            }
            if (banks > 1) sb.append("  [1-").append(banks).append("切换]");
            g.drawString(mc.font, sb.toString(), 8, h - 26, 0xFFE8DCC0, true);
        }

        String line = String.format(
                "x%.1f  敏x%s  零%d格/%.0f密位  %s  [G推点 · 环视 · Ctrl灵敏度 · X调零 · 左键齐射 · 右键退出]",
                BatteryTelescopeClientController.currentMagnification(),
                BatteryTelescopeClientController.lookSensitivityLabel(),
                BatteryTelescopeClientController.rangeZero(),
                BatteryTelescopeClientController.zeroMil(),
                BatteryTelescopeClientController.loadLabel());
        g.drawString(mc.font, line, 8, h - 14, 0xFFC8C0A0, true);
    }
}
