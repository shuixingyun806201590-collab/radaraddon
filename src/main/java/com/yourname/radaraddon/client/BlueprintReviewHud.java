package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.network.BlueprintImportResultPacket;
import com.yourname.radaraddon.network.BlueprintReviewPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * myship 现场审查 HUD：准星对准 VS 船体高亮，按住 X / Alt 出指针点按钮。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlueprintReviewHud {

    private static final double PICK_RANGE = 256.0;
    private static final int BTN_W = 56;
    private static final int BTN_H = 16;

    private static boolean active;
    private static long targetId;
    private static Object targetShip;
    private static String targetName = "";
    private static boolean scanning;
    private static long scanStartedMs;
    private static BlueprintImportResultPacket result;
    private static String status = "";

    private static boolean cursor;
    private static double curX = -1;
    private static double curY = -1;
    private static float holdYaw;
    private static float holdPitch;
    private static boolean wasEsc;
    private static boolean clickArmed;

    private BlueprintReviewHud() {}

    public static boolean isActive() {
        return active;
    }

    public static Object targetShip() {
        return active ? targetShip : null;
    }

    public static long targetId() {
        return active ? targetId : 0L;
    }

    public static boolean passedHighlight() {
        return result != null && result.passed;
    }

    public static boolean failedHighlight() {
        return result != null && !result.passed;
    }

    public static void activate() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (LaserPodClientController.isActive()
                || PeriscopeClientController.isActive
                || CannonScopeClientController.isActive
                || BatteryTelescopeClientController.isActive
                || MissileChaseCamController.isActive()
                || DesignatorRtsHudRenderer.rtsModeActive
                || CarrierTacticalController.active) {
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§c请先退出当前瞄准/镜头"), true);
            return;
        }
        active = true;
        targetId = 0L;
        targetShip = null;
        targetName = "";
        scanning = false;
        result = null;
        status = "对准船体 · 按住 X 或 Alt 点按钮";
        cursor = false;
        wasEsc = true;
        clickArmed = false;
        if (mc.screen != null) mc.setScreen(null);
    }

    public static void deactivate() {
        active = false;
        targetShip = null;
        cursor = false;
        scanning = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.mouseHandler != null && !mc.mouseHandler.isMouseGrabbed()) {
            mc.mouseHandler.grabMouse();
        }
    }

    public static void onResult(BlueprintImportResultPacket pkt) {
        if (!active) return;
        scanning = false;
        result = pkt;
        if (pkt == null) {
            status = "无回包";
            return;
        }
        if (pkt.passed && hasQuote(pkt)) {
            status = "PASS  " + pkt.price + " 券 · 可支付放出";
        } else if (pkt.passed) {
            status = "诊断通过 · 绑定后才能支付放出";
        } else {
            status = "FAIL";
        }
    }

    private static boolean hasQuote(BlueprintImportResultPacket pkt) {
        if (pkt == null || !pkt.passed || pkt.price <= 0) return false;
        UUID q = pkt.quoteId;
        return q != null && (q.getMostSignificantBits() != 0 || q.getLeastSignificantBits() != 0);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            deactivate();
            return;
        }
        if (mc.screen != null && !(mc.screen instanceof ChatScreen)) {
            deactivate();
            return;
        }
        while (KeyBindings.HUD_FIRE.consumeClick()) {
            // X 留给指针，不进机载开火
        }
        while (KeyBindings.HUD_DECOY.consumeClick()) {
            // 审查 HUD 不喷诱饵
        }
        long win = mc.getWindow().getWindow();
        if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ESCAPE) != GLFW.GLFW_PRESS) wasEsc = false;
        tickCursor(mc);
        if (!cursor) pickTarget(mc);
        if (scanning && System.currentTimeMillis() - scanStartedMs > 45_000L) {
            scanning = false;
            status = "审查超时";
        }
    }

    private static void pickTarget(Minecraft mc) {
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 look = mc.player.getViewVector(1f);
        Vec3 end = eye.add(look.scale(PICK_RANGE));
        Object standing = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
        long standingId = standing == null ? 0L : VS2ReflectionHelper.getShipId(standing);
        Object best = null;
        double bestT = Double.MAX_VALUE;
        boolean insideStanding = false;
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            if (ship == null) continue;
            AABB box = VS2ReflectionHelper.getShipAABB(ship);
            if (box == null) continue;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (box.contains(eye)) {
                if (id == standingId && standingId != 0) insideStanding = true;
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
        if (best == null && insideStanding) best = standing;
        if (best == null && standing != null) best = standing;
        long prev = targetId;
        targetShip = best;
        targetId = best == null ? 0L : VS2ReflectionHelper.getShipId(best);
        if (targetId != prev) result = null;
        if (best == null) {
            targetName = "";
            status = "未瞄准船体";
        } else {
            String slug = VS2ReflectionHelper.getShipSlug(best);
            targetName = slug == null || slug.isBlank() ? ("#" + targetId) : slug;
            if (!scanning && result == null) {
                status = "目标 「" + targetName + "」  #" + targetId;
            }
        }
    }

    private static void tickCursor(Minecraft mc) {
        boolean want = cursorHeld(mc);
        if (want && !cursor) {
            cursor = true;
            int sw = mc.getWindow().getGuiScaledWidth();
            int sh = mc.getWindow().getGuiScaledHeight();
            curX = sw / 2.0;
            curY = sh / 2.0;
            holdYaw = mc.player.getYRot();
            holdPitch = mc.player.getXRot();
            clickArmed = true;
        } else if (want) {
            driveCursor(mc);
        } else {
            cursor = false;
            clickArmed = false;
        }
    }

    private static void driveCursor(Minecraft mc) {
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        float dyaw = yaw - holdYaw;
        float dpitch = pitch - holdPitch;
        mc.player.setYRot(holdYaw);
        mc.player.setXRot(holdPitch);
        mc.player.yRotO = holdYaw;
        mc.player.xRotO = holdPitch;
        mc.player.yHeadRot = holdYaw;
        mc.player.yHeadRotO = holdYaw;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        double s = mc.options.sensitivity().get() * 0.6 + 0.2;
        float k = (float) (s * s * 48.0);
        curX = Mth.clamp(curX + dyaw * k, 0, sw - 1);
        curY = Mth.clamp(curY + dpitch * k, 0, sh - 1);
    }

    private static boolean cursorHeld(Minecraft mc) {
        long win = mc.getWindow().getWindow();
        return GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_X) == GLFW.GLFW_PRESS;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPause(ScreenEvent.Opening event) {
        if (!active) return;
        if (event.getNewScreen() instanceof PauseScreen) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onKey(InputEvent.Key event) {
        if (!active) return;
        if (event.getKey() == GLFW.GLFW_KEY_ESCAPE && event.getAction() == GLFW.GLFW_PRESS) {
            if (wasEsc) return;
            wasEsc = true;
            deactivate();
        } else if (event.getKey() != GLFW.GLFW_KEY_ESCAPE) {
            wasEsc = false;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouse(InputEvent.MouseButton.Pre event) {
        if (!active || !cursor) return;
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        if (event.isCancelable()) event.setCanceled(true);
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            clickArmed = true;
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS || !clickArmed) return;
        clickArmed = false;
        click((int) curX, (int) curY);
    }

    @SubscribeEvent
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (active && cursor) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private static void click(int mx, int my) {
        Hit h = hitButton(mx, my);
        if (h == Hit.NONE) return;
        Minecraft mc = Minecraft.getInstance();
        switch (h) {
            case SCAN -> {
                if (targetId <= 0 || scanning) {
                    status = "先对准船体";
                    return;
                }
                scanning = true;
                scanStartedMs = System.currentTimeMillis();
                result = null;
                status = "审查中…";
                RadarAddonNetwork.sendToServer(new BlueprintReviewPacket(BlueprintReviewPacket.Kind.SCAN, targetId));
            }
            case EXPORT -> {
                if (targetId <= 0) {
                    status = "先对准船体";
                    return;
                }
                RadarAddonNetwork.sendToServer(new BlueprintReviewPacket(BlueprintReviewPacket.Kind.EXPORT, targetId));
                status = "正在导出…";
            }
            case PAY -> {
                if (!hasQuote(result)) {
                    status = "没有有效报价";
                    return;
                }
                BlueprintImportClient.pay(result.quoteId);
                status = "正在支付放出…";
            }
            case CLOSE -> deactivate();
            default -> {
            }
        }
        if (mc.player != null && h == Hit.SCAN) {
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§7审查 「" + targetName + "」"), true);
        }
    }

    private enum Hit { NONE, SCAN, EXPORT, PAY, CLOSE }

    private static final class Layout {
        final int x, y, w, h, btnY, innerW;
        final List<String> reasonLines;
        Layout(int x, int y, int w, int h, int btnY, int innerW, List<String> reasonLines) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.btnY = btnY;
            this.innerW = innerW;
            this.reasonLines = reasonLines;
        }
    }

    private static Layout layout(Minecraft mc) {
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int w = Math.min(sw - 16, 460);
        int innerW = w - 20;
        List<String> lines = new ArrayList<>();
        if (result != null && !result.passed) {
            for (String r : result.reasons) {
                if (r == null || r.isBlank()) continue;
                List<String> wrapped = wrapPx(font, "· " + r, innerW);
                if (wrapped.isEmpty()) continue;
                lines.addAll(wrapped);
            }
        }
        int body = scanning || (result != null && result.passed) || result == null ? 12 : lines.size() * 10;
        int h = 56 + Math.max(12, body) + 28;
        h = Math.min(h, Math.max(118, sh - 20));
        int x = (sw - w) / 2;
        int y = sh - h - 10;
        int btnY = y + h - 24;
        return new Layout(x, y, w, h, btnY, innerW, lines);
    }

    private static List<String> wrapPx(Font font, String s, int maxW) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        String rest = s;
        int guard = 0;
        while (!rest.isEmpty() && guard++ < 48) {
            String piece = font.plainSubstrByWidth(rest, maxW);
            if (piece == null || piece.isEmpty()) {
                out.add(rest);
                break;
            }
            out.add(piece);
            if (piece.length() >= rest.length()) break;
            rest = rest.substring(piece.length());
        }
        return out;
    }

    private static int[] btnBox(int panelX, int btnY, Hit which) {
        int x0 = panelX + 10;
        return switch (which) {
            case SCAN -> new int[]{x0, btnY, BTN_W, BTN_H};
            case EXPORT -> new int[]{x0 + 62, btnY, BTN_W, BTN_H};
            case PAY -> new int[]{x0 + 124, btnY, BTN_W, BTN_H};
            case CLOSE -> new int[]{x0 + 186, btnY, 48, BTN_H};
            default -> new int[]{0, 0, 0, 0};
        };
    }

    private static Hit hitButton(int mx, int my) {
        Minecraft mc = Minecraft.getInstance();
        Layout L = layout(mc);
        for (Hit h : new Hit[]{Hit.SCAN, Hit.EXPORT, Hit.PAY, Hit.CLOSE}) {
            int[] b = btnBox(L.x, L.btnY, h);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) return h;
        }
        return Hit.NONE;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;

        int accent = result == null ? RadarGuiTheme.C_BRASS
                : (result.passed ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN);
        RadarGuiTheme.drawCornerBox(g, cx, cy, 22, 6, 1, accent);
        g.fill(cx - 8, cy, cx + 9, cy + 1, 0x66FFFFFF);
        g.fill(cx, cy - 8, cx + 1, cy + 9, 0x66FFFFFF);

        Layout L = layout(mc);
        RadarGuiTheme.drawBrassPlate(g, L.x, L.y, L.w, L.h);
        g.drawString(font, "BLUEPRINT SCAN", L.x + 10, L.y + 6, RadarGuiTheme.C_BRASS, false);
        g.drawString(font, cursor ? "指针 ON  · 松开 X/Alt 看准星" : "按住 X 或 Alt 唤出鼠标",
                L.x + 10, L.y + 18, RadarGuiTheme.C_MUTED, false);

        String line = targetId > 0 ? ("VS  「" + targetName + "」  #" + targetId) : "未锁定 VS 实体";
        g.drawString(font, line, L.x + 10, L.y + 32,
                targetId > 0 ? RadarGuiTheme.C_TEXT : RadarGuiTheme.C_AMBER, false);
        g.drawString(font, status == null ? "" : status, L.x + 10, L.y + 44, RadarGuiTheme.C_BRASS_HI, false);

        int ty = L.y + 56;
        if (scanning) {
            g.drawString(font, "快照扫描中（大船需几秒）", L.x + 10, ty, RadarGuiTheme.C_AMBER, false);
        } else if (result != null) {
            if (result.passed) {
                RadarGuiTheme.drawStamp(g, font, L.x + L.w - 36, L.y + 28, "PASS", RadarGuiTheme.C_GREEN, 0);
                g.drawString(font, result.blocks + " 块  ·  " + result.price + " 券",
                        L.x + 10, ty, RadarGuiTheme.C_GREEN, false);
            } else {
                RadarGuiTheme.drawStamp(g, font, L.x + L.w - 36, L.y + 16, "FAIL", RadarGuiTheme.C_WARN, 0);
                for (int i = 0; i < L.reasonLines.size(); i++) {
                    int ly = ty + i * 10;
                    if (ly + 10 > L.btnY - 2) break;
                    g.drawString(font, L.reasonLines.get(i), L.x + 10, ly, RadarGuiTheme.C_AMBER, false);
                }
            }
        } else {
            g.drawString(font, "容器/弹库会剥掉 · 创造/命令/维度仓拒收",
                    L.x + 10, ty, RadarGuiTheme.C_MUTED, false);
        }

        int mx = cursor ? (int) curX : -1;
        int my = cursor ? (int) curY : -1;
        drawBtn(g, font, L.x, L.btnY, Hit.SCAN, "审查", !scanning && targetId > 0, mx, my);
        drawBtn(g, font, L.x, L.btnY, Hit.EXPORT, "导出", targetId > 0, mx, my);
        drawBtn(g, font, L.x, L.btnY, Hit.PAY, "支付", hasQuote(result), mx, my);
        drawBtn(g, font, L.x, L.btnY, Hit.CLOSE, "关闭", true, mx, my);

        if (cursor) {
            g.fill((int) curX - 6, (int) curY, (int) curX + 7, (int) curY + 1, 0xFFE8D040);
            g.fill((int) curX, (int) curY - 6, (int) curX + 1, (int) curY + 7, 0xFFE8D040);
            g.fill((int) curX - 1, (int) curY - 1, (int) curX + 2, (int) curY + 2, 0xFFFFFFFF);
        }
    }

    private static void drawBtn(GuiGraphics g, Font font, int px, int btnY, Hit which,
                                String label, boolean on, int mx, int my) {
        int[] b = btnBox(px, btnY, which);
        boolean hover = on && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
        int bg = !on ? RadarGuiTheme.C_BTN_DISABLED : (hover ? RadarGuiTheme.C_BTN_HOVER : RadarGuiTheme.C_BTN);
        int fg = !on ? 0xFF666666 : (hover ? 0xFFFFFFFF : RadarGuiTheme.C_BRASS_HI);
        g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], bg);
        RadarGuiTheme.drawBorder(g, b[0], b[1], b[2], b[3], hover ? RadarGuiTheme.C_BRASS : RadarGuiTheme.C_NAVY_EDGE);
        g.drawCenteredString(font, label, b[0] + b[2] / 2, b[1] + 4, fg);
    }
}
