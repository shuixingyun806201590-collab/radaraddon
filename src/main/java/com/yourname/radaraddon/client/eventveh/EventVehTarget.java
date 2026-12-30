package com.yourname.radaraddon.client.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.eventveh.EventVehAction;
import com.yourname.radaraddon.eventveh.EventVehRules;
import com.yourname.radaraddon.eventveh.net.EventVehActionPacket;
import com.yourname.radaraddon.eventveh.net.EventVehNetwork;
import com.yourname.radaraddon.eventveh.net.EventVehStateView;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-010 客户端准星选船 + 键位：OP 且采集模式开时每 tick 选准星船（供荧光线框/HUD 提示），F7 发采集请求；F6 请求召唤面板。
 * 选船只读（AABB 射线），服务端会重新复核。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EventVehTarget {

    private static Object target;
    private static long targetId;
    private static String targetName = "";

    private EventVehTarget() {}

    /** 采集 HUD/线框是否激活：OP + 采集模式。 */
    public static boolean active() {
        EventVehStateView s = EventVehClient.state();
        return s.isOp && s.captureMode;
    }

    public static Object target() {
        return active() ? target : null;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            target = null;
            targetId = 0L;
            return;
        }
        while (EventVehKeys.PANEL.consumeClick()) {
            if (com.yourname.radaraddon.eventplatform.client.EventClient.openHotkey()) continue;
            EventVehNetwork.sendToServer(new EventVehActionPacket(EventVehAction.OPEN_PANEL, null, 0L, 0, ""));
        }
        if (active()) {
            pick(mc);
        } else {
            target = null;
            targetId = 0L;
        }
        while (EventVehKeys.CAPTURE.consumeClick()) {
            if (!active()) {
                mc.player.displayClientMessage(Component.literal("§7[活动] 需要 OP 且采集模式开启"), true);
            } else if (targetId <= 0L) {
                mc.player.displayClientMessage(Component.literal("§7[活动] 准星没有对准 VS 船"), true);
            } else {
                EventVehNetwork.sendToServer(new EventVehActionPacket(EventVehAction.CAPTURE, null, targetId, 0, ""));
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        target = null;
        targetId = 0L;
        EventVehClient.reset();
    }

    /** 立即按当前视线选船（锚定按钮用，与采集模式无关）。0 = 没对准。 */
    public static long pickNow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0L;
        pick(mc);
        return targetId;
    }

    public static String targetName() {
        return targetName;
    }

    private static void pick(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(1.0f);
        Vec3 end = eye.add(mc.player.getViewVector(1.0f).scale(EventVehRules.CAPTURE_RANGE));
        Object best = null;
        double bestT = Double.MAX_VALUE;
        Object inside = null;
        for (Object ship : VsPhysics.allShips(mc.level)) {
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null) continue;
            if (box.contains(eye)) {
                inside = ship;
                continue;
            }
            var hit = box.clip(eye, end);
            if (hit.isEmpty()) continue;
            double t = hit.get().distanceTo(eye);
            if (t < bestT) {
                bestT = t;
                best = ship;
            }
        }
        if (best == null) best = inside;
        target = best;
        targetId = best == null ? 0L : VsPhysics.shipId(best);
        String n = best == null ? "" : VsPhysics.shipName(best);
        targetName = n == null || n.isBlank() ? (targetId > 0L ? "#" + targetId : "") : n;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.options.hideGui || target() == null) return;
        if (EventVehKeys.CAPTURE.isUnbound()) return;   // user 11-10: the save key is unbound by default - no hint until it is bound
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        String key = EventVehKeys.CAPTURE.getTranslatedKeyMessage().getString();
        String line = "[" + key + "] 保存为活动载具：" + targetName;
        int w = font.width(line) + 12;
        int x = (g.guiWidth() - w) / 2;
        int y = g.guiHeight() - 78;
        g.fill(x, y, x + w, y + 14, 0xC0050C08);
        RadarGuiTheme.drawBorder(g, x, y, w, 14, RadarGuiTheme.C_BORDER);
        g.drawString(font, line, x + 6, y + 3, 0xFF3CFFD8, false);
    }
}
