package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.network.CannonScopeSettingsPacket;
import com.yourname.radaraddon.network.ModernCannonScopeActionPacket;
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
 * 手持现代炮镜长按：倍率 + 镜头前后左右一格。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class ModernCannonScopeConfigScreen extends Screen {

    private final InteractionHand hand;
    private float defaultMag;
    private float maxMag;
    private int camFwd;
    private int camSide;
    private boolean saved;
    private int openTicks;
    private boolean openedWithRmb;

    private int barDefaultX, barDefaultY, barDefaultW, barDefaultH;
    private int barMaxX, barMaxY, barMaxW, barMaxH;
    private int padY;
    private int btnW = 56;
    private int btnH = 18;

    public ModernCannonScopeConfigScreen(InteractionHand hand) {
        super(Component.literal("现代炮镜"));
        this.hand = hand;
        ItemStack stack = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getItemInHand(hand) : ItemStack.EMPTY;
        CannonScopeSettings.Data d = ModernCannonScopeBind.magOrDefault(stack);
        this.defaultMag = d.defaultMag();
        this.maxMag = d.maxMag();
        this.camFwd = ModernCannonScopeBind.camFwd(stack);
        this.camSide = ModernCannonScopeBind.camSide(stack);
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
        barDefaultY = cy - 78;
        barMaxW = 200;
        barMaxH = 14;
        barMaxX = cx - barMaxW / 2;
        barMaxY = cy - 50;
        padY = cy + 8;
    }

    private boolean physicalRmbDown() {
        long win = Minecraft.getInstance().getWindow().getWindow();
        return GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
    }

    @Override
    public void tick() {
        openTicks++;
        if (openTicks < 3) {
            if (physicalRmbDown()) openedWithRmb = true;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            saveAndClose();
            return;
        }
        if (openedWithRmb && !physicalRmbDown()) {
            saveAndClose();
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (hit(mx, my, barDefaultX, barDefaultY, barDefaultW, barDefaultH)) {
            defaultMag = magFromBar(mx, barDefaultX, barDefaultW);
            if (maxMag < defaultMag) maxMag = defaultMag;
            return true;
        }
        if (hit(mx, my, barMaxX, barMaxY, barMaxW, barMaxH)) {
            maxMag = magFromBar(mx, barMaxX, barMaxW);
            if (maxMag < defaultMag) maxMag = defaultMag;
            return true;
        }
        int cx = width / 2;
        if (hitBtn(mx, my, cx, padY - 22, "前")) {
            camFwd = camFwd == 1 ? 0 : 1;
            return true;
        }
        if (hitBtn(mx, my, cx, padY + 22, "后")) {
            camFwd = camFwd == -1 ? 0 : -1;
            return true;
        }
        if (hitBtn(mx, my, cx - 64, padY, "左")) {
            camSide = camSide == -1 ? 0 : -1;
            return true;
        }
        if (hitBtn(mx, my, cx + 64, padY, "右")) {
            camSide = camSide == 1 ? 0 : 1;
            return true;
        }
        if (hitBtn(mx, my, cx, padY, "复位")) {
            camFwd = 0;
            camSide = 1;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0) {
            if (hit(mx, my, barDefaultX, barDefaultY - 4, barDefaultW, barDefaultH + 8)) {
                defaultMag = magFromBar(mx, barDefaultX, barDefaultW);
                if (maxMag < defaultMag) maxMag = defaultMag;
                return true;
            }
            if (hit(mx, my, barMaxX, barMaxY - 4, barMaxW, barMaxH + 8)) {
                maxMag = magFromBar(mx, barMaxX, barMaxW);
                if (maxMag < defaultMag) maxMag = defaultMag;
                return true;
            }
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        this.renderBackground(g);
        super.render(g, mx, my, pt);
        int cx = width / 2;
        g.drawCenteredString(font, "现代炮镜 · GPS", cx, barDefaultY - 24, 0xFFE8E0C8);
        g.drawString(font, String.format("通常 ×%.1f", defaultMag), barDefaultX, barDefaultY - 12, 0xFFC8C0A0, false);
        drawBar(g, barDefaultX, barDefaultY, barDefaultW, barDefaultH, defaultMag);
        g.drawString(font, String.format("上限 ×%.1f", maxMag), barMaxX, barMaxY - 12, 0xFFC8C0A0, false);
        drawBar(g, barMaxX, barMaxY, barMaxW, barMaxH, maxMag);
        g.drawCenteredString(font, String.format("镜头 前%d 侧%d（相对炮管）", camFwd, camSide),
                cx, padY - 44, 0xFFA0C8A0);
        drawBtn(g, cx, padY - 22, "前", camFwd == 1);
        drawBtn(g, cx, padY + 22, "后", camFwd == -1);
        drawBtn(g, cx - 64, padY, "左", camSide == -1);
        drawBtn(g, cx + 64, padY, "右", camSide == 1);
        drawBtn(g, cx, padY, "复位", camFwd == 0 && camSide == 1);
        g.drawCenteredString(font, "松开右键保存", cx, padY + 52, 0xFF808080);
    }

    private void saveAndClose() {
        if (saved) return;
        saved = true;
        RadarAddonNetwork.sendToServer(new CannonScopeSettingsPacket(hand, defaultMag, maxMag,
                CannonScopeSettings.RETICLE_US_M70));
        RadarAddonNetwork.sendToServer(ModernCannonScopeActionPacket.offset(hand, camFwd, camSide));
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void onClose() {
        saveAndClose();
        super.onClose();
    }

    private void drawBar(GuiGraphics g, int x, int y, int w, int h, float mag) {
        g.fill(x, y, x + w, y + h, 0xFF202018);
        float t = (mag - CannonScopeSettings.MAG_MIN) / (CannonScopeSettings.MAG_MAX - CannonScopeSettings.MAG_MIN);
        int fill = Math.round(w * Mth.clamp(t, 0f, 1f));
        g.fill(x, y, x + fill, y + h, 0xFF6A8A4A);
        g.fill(x, y, x + w, y + 1, 0xFFA0A090);
        g.fill(x, y + h - 1, x + w, y + h, 0xFFA0A090);
    }

    private void drawBtn(GuiGraphics g, int cx, int cy, String label, boolean on) {
        int x0 = cx - btnW / 2;
        int y0 = cy - btnH / 2;
        g.fill(x0, y0, x0 + btnW, y0 + btnH, on ? 0xFF3A5A28 : 0xFF2A2A24);
        g.drawCenteredString(font, label, cx, cy - 4, on ? 0xFFE8FFE0 : 0xFFC8C0A0);
    }

    private boolean hitBtn(double mx, double my, int cx, int cy, String ignored) {
        int x0 = cx - btnW / 2;
        int y0 = cy - btnH / 2;
        return hit(mx, my, x0, y0, btnW, btnH);
    }

    private boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private float magFromBar(double mx, int x, int w) {
        float t = (float) ((mx - x) / (double) w);
        float mag = CannonScopeSettings.MAG_MIN + Mth.clamp(t, 0f, 1f)
                * (CannonScopeSettings.MAG_MAX - CannonScopeSettings.MAG_MIN);
        return CannonScopeSettings.snap(mag);
    }
}
