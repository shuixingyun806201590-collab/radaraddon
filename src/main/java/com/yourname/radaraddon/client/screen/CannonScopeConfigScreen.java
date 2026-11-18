package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.crew.client.CrewScopeZero;
import com.yourname.radaraddon.network.CannonScopeSettingsPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 手持炮镜右键：倍率 + 二战准星样式 + 归零距离。松开右键保存。
 * CREW-P3S（用户 11-18“两种都要”，卡 3.4）：归零一行，挂上前在物品上预设；经车组通道 {@link CrewScopeZero#sendHand} 发，
 * 服务端收到时再看那只手里是不是 T0 炮镜。倍率 / 样式仍走原来的主通道包，没改。
 */
@OnlyIn(Dist.CLIENT)
public class CannonScopeConfigScreen extends Screen {

    private final InteractionHand hand;
    private float defaultMag;
    private float maxMag;
    private String reticle;
    /** CREW-P3S: the zero range preset (RANGE_STEPS) and the value the item had when the screen opened. */
    private int rangeZero;
    private final int rangeZeroOpened;
    private boolean saved;
    private int openTicks;

    private int barDefaultX, barDefaultY, barDefaultW, barDefaultH;
    private int barMaxX, barMaxY, barMaxW, barMaxH;
    private int reticleY;
    private int zeroY;
    private static final int ZERO_BTN_W = 20;
    private int btnW = 72;
    private int btnH = 16;
    private int btnGap = 6;

    public CannonScopeConfigScreen(InteractionHand hand) {
        super(Component.literal("光学炮镜设置"));
        this.hand = hand;
        ItemStack stack = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getItemInHand(hand) : ItemStack.EMPTY;
        CannonScopeSettings.Data d = CannonScopeSettings.read(stack);
        this.defaultMag = d.defaultMag();
        this.maxMag = d.maxMag();
        this.reticle = d.reticle();
        this.rangeZero = CannonScopeSettings.readRangeZero(stack);
        this.rangeZeroOpened = this.rangeZero;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int cy = height / 2;
        barDefaultW = 200;
        barDefaultH = 14;
        barDefaultX = cx - barDefaultW / 2;
        barDefaultY = cy - 58;
        barMaxW = 200;
        barMaxH = 14;
        barMaxX = cx - barMaxW / 2;
        barMaxY = cy - 30;
        reticleY = cy + 8;
        zeroY = cy + 70;
    }

    private boolean physicalRmbDown() {
        long win = Minecraft.getInstance().getWindow().getWindow();
        return GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
    }

    @Override
    public void tick() {
        openTicks++;
        if (openTicks < 3) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !physicalRmbDown()) {
            saveAndClose();
        }
    }

    private int reticleButtonX(int index, int rowCount) {
        int total = rowCount * btnW + (rowCount - 1) * btnGap;
        int x0 = width / 2 - total / 2;
        return x0 + index * (btnW + btnGap);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (hitBar(mx, my, barDefaultX, barDefaultY, barDefaultW, barDefaultH)) {
            defaultMag = magFromBar(mx, barDefaultX, barDefaultW);
            if (maxMag < defaultMag) maxMag = defaultMag;
            return true;
        }
        if (hitBar(mx, my, barMaxX, barMaxY, barMaxW, barMaxH)) {
            maxMag = magFromBar(mx, barMaxX, barMaxW);
            if (maxMag < defaultMag) maxMag = defaultMag;
            return true;
        }
        if (my >= zeroY && my <= zeroY + btnH) {                          // CREW-P3S: zero range - / +
            int cx = width / 2;
            if (mx >= cx - 60 && mx <= cx - 60 + ZERO_BTN_W) {
                rangeZero = CannonScopeBallistics.stepRange(rangeZero, -1);
                return true;
            }
            if (mx >= cx + 40 && mx <= cx + 40 + ZERO_BTN_W) {
                rangeZero = CannonScopeBallistics.stepRange(rangeZero, 1);
                return true;
            }
        }
        String[] ids = CannonScopeSettings.builtinReticles();
        // 第一行 3 个，第二行 2 个
        for (int i = 0; i < ids.length; i++) {
            int row = i < 3 ? 0 : 1;
            int col = i < 3 ? i : i - 3;
            int rowLen = row == 0 ? 3 : 2;
            int bx = reticleButtonX(col, rowLen);
            int by = reticleY + row * (btnH + 6);
            if (mx >= bx && mx <= bx + btnW && my >= by && my <= by + btnH) {
                reticle = ids[i];
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0) {
            if (my >= barDefaultY - 4 && my <= barDefaultY + barDefaultH + 4
                    && mx >= barDefaultX && mx <= barDefaultX + barDefaultW) {
                defaultMag = magFromBar(mx, barDefaultX, barDefaultW);
                if (maxMag < defaultMag) maxMag = defaultMag;
                return true;
            }
            if (my >= barMaxY - 4 && my <= barMaxY + barMaxH + 4
                    && mx >= barMaxX && mx <= barMaxX + barMaxW) {
                maxMag = magFromBar(mx, barMaxX, barMaxW);
                if (maxMag < defaultMag) maxMag = defaultMag;
                return true;
            }
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(width / 2 - 140, height / 2 - 88, width / 2 + 140, height / 2 + 104, 0xC0101018);
        g.drawCenteredString(font, "光学炮镜设置", width / 2, height / 2 - 80, 0xE8D090);
        g.drawCenteredString(font, "松开右键保存 · Esc 退出", width / 2, height / 2 + 92, 0x88998870);
        drawZero(g);

        drawMagBar(g, "通常倍率", defaultMag, barDefaultX, barDefaultY, barDefaultW, barDefaultH, 0xFFC0A050);
        drawMagBar(g, "放大上限", maxMag, barMaxX, barMaxY, barMaxW, barMaxH, 0xFF70A0C0);

        g.drawCenteredString(font, "镜内样式（二战）", width / 2, reticleY - 12, 0xAAB0A080);
        String[] ids = CannonScopeSettings.builtinReticles();
        for (int i = 0; i < ids.length; i++) {
            int row = i < 3 ? 0 : 1;
            int col = i < 3 ? i : i - 3;
            int rowLen = row == 0 ? 3 : 2;
            int bx = reticleButtonX(col, rowLen);
            int by = reticleY + row * (btnH + 6);
            boolean sel = ids[i].equals(reticle) || CannonScopeSettings.normalizeReticle(reticle).equals(ids[i]);
            g.fill(bx, by, bx + btnW, by + btnH, sel ? 0xFF406028 : 0xFF282830);
            g.drawCenteredString(font, CannonScopeSettings.reticleLabel(ids[i]),
                    bx + btnW / 2, by + 4, sel ? 0xFFE8F0C0 : 0xFFA0A090);
        }
        g.drawCenteredString(font, CannonScopeSettings.reticleHint(reticle),
                width / 2, reticleY + 2 * (btnH + 6) + 2, 0x8890A080);
        super.render(g, mx, my, pt);
    }

    /** CREW-P3S: "归零距离  [-]  250 格  [+]" - the preset the scope takes onto the mount (the crew changes it there with X + wheel). */
    private void drawZero(GuiGraphics g) {
        int cx = width / 2;
        g.drawString(font, "归零距离", cx - 120, zeroY + 4, 0xFFD0C8A0, false);
        g.fill(cx - 60, zeroY, cx - 60 + ZERO_BTN_W, zeroY + btnH, 0xFF282830);
        g.drawCenteredString(font, "-", cx - 60 + ZERO_BTN_W / 2, zeroY + 4, 0xFFE8F0C0);
        g.drawCenteredString(font, rangeZero > 0 ? rangeZero + " 格" : "未设（50 格交会）", cx, zeroY + 4, 0xFFE8D090);
        g.fill(cx + 40, zeroY, cx + 40 + ZERO_BTN_W, zeroY + btnH, 0xFF282830);
        g.drawCenteredString(font, "+", cx + 40 + ZERO_BTN_W / 2, zeroY + 4, 0xFFE8F0C0);
    }

    /** CREW-P3S: a changed zero preset goes to the server (crew channel); the item shows it at once, the server's write wins. */
    private void sendZero(ItemStack stack) {
        if (rangeZero == rangeZeroOpened) return;
        CannonScopeSettings.writeRangeZero(stack, rangeZero);
        CrewScopeZero.sendHand(hand, rangeZero);
    }

    private void drawMagBar(GuiGraphics g, String label, float mag, int x, int y, int w, int h, int fill) {
        g.drawString(font, label + String.format("  ×%.1f", mag), x, y - 12, 0xFFD0C8A0, false);
        g.fill(x, y, x + w, y + h, 0xFF1A1A22);
        float t = (mag - CannonScopeSettings.MAG_MIN) / (CannonScopeSettings.MAG_MAX - CannonScopeSettings.MAG_MIN);
        int fw = Math.max(2, Math.round(w * Mth.clamp(t, 0f, 1f)));
        g.fill(x, y, x + fw, y + h, fill);
        g.fill(x + fw - 2, y - 1, x + fw + 1, y + h + 1, 0xFFFFFFF0);
    }

    private static boolean hitBar(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static float magFromBar(double mx, int x, int w) {
        float t = (float) ((mx - x) / (double) w);
        float mag = CannonScopeSettings.MAG_MIN
                + Mth.clamp(t, 0f, 1f) * (CannonScopeSettings.MAG_MAX - CannonScopeSettings.MAG_MIN);
        return CannonScopeSettings.snap(mag);
    }

    private void saveAndClose() {
        if (saved) return;
        saved = true;
        CannonScopeSettings.Data data = new CannonScopeSettings.Data(defaultMag, maxMag, reticle).sanitized();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ItemStack stack = mc.player.getItemInHand(hand);
            CannonScopeSettings.write(stack, data);
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new CannonScopeSettingsPacket(hand, data.defaultMag(), data.maxMag(), data.reticle()));
            sendZero(stack);
        }
        onClose();
    }

    @Override
    public void onClose() {
        if (!saved) {
            saved = true;
            CannonScopeSettings.Data data = new CannonScopeSettings.Data(defaultMag, maxMag, reticle).sanitized();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                ItemStack stack = mc.player.getItemInHand(hand);
                CannonScopeSettings.write(stack, data);
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new CannonScopeSettingsPacket(hand, data.defaultMag(), data.maxMag(), data.reticle()));
                sendZero(stack);
            }
        }
        super.onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == 256) {
            saveAndClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
