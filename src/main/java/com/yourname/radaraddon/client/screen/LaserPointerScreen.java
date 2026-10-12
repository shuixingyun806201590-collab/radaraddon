package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.network.LaserPointerConfigPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;

/**
 * 手持激光指示器 IFF / 优先级。搜索雷达 CRT 风格。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class LaserPointerScreen extends Screen {

    private static final int PW = 392;
    private static final int PH = 210;
    private static final int PPI = 112;

    private final InteractionHand hand;
    private IffXpdrPanel iff;
    private int pri;
    private boolean saved;
    private int left;
    private int top;

    public LaserPointerScreen(InteractionHand hand) {
        super(Component.literal("LG DESIGNATOR"));
        this.hand = hand;
        var mc = net.minecraft.client.Minecraft.getInstance();
        ItemStack stack = mc.player != null ? mc.player.getItemInHand(hand) : ItemStack.EMPTY;
        this.pri = LaserPointerOps.priority(stack);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        left = (width - PW) / 2;
        top = (height - PH) / 2;
        ItemStack stack = minecraft != null && minecraft.player != null
                ? minecraft.player.getItemInHand(hand)
                : ItemStack.EMPTY;
        int bound = LaserPointerOps.iff(stack);

        int rx = left + 8 + PPI + 12;
        int iffY = top + 22;
        iff = new IffXpdrPanel().create(font, this::sendNow);
        iff.layout(rx, iffY);
        iff.syncFrom(bound);
        addRenderableWidget(iff.box);
        addRenderableWidget(iff.setBtn);
        addRenderableWidget(iff.clrBtn);

        int priY = iffY + IffXpdrPanel.H + 12;
        int bh = 14;
        addRenderableWidget(new RadarGuiTheme.SelectableButton(rx + 6, priY, 36, bh,
                Component.literal("1"), b -> pri = 1, () -> pri == 1));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(rx + 44, priY, 36, bh,
                Component.literal("2"), b -> pri = 2, () -> pri == 2));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(rx + 82, priY, 36, bh,
                Component.literal("3"), b -> pri = 3, () -> pri == 3));

        addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + 10, top + PH - 22, 56, 16,
                Component.literal("STORE"), b -> {
                    save();
                    onClose();
                }));
        setInitialFocus(iff.box);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xC0020404);
        RadarWorkstationUi.drawMilFrame(g, left, top, PW, PH);
        RadarGuiTheme.drawScanlines(g, left + 2, top + 16, PW - 4, PH - 18);

        ItemStack stack = minecraft != null && minecraft.player != null
                ? minecraft.player.getItemInHand(hand)
                : ItemStack.EMPTY;
        boolean lase = LaserPointerOps.isOn(stack);
        if (iff != null) iff.syncFrom(LaserPointerOps.iff(stack));
        int bound = iff != null ? iff.parseCode() : LaserPointerOps.iff(stack);

        String title = "LG DESIGNATOR"
                + (bound > 0 ? "  IFF " + String.format("%04d", bound) : "  IFF ----");
        g.drawString(font, title, left + 8, top + 4, RadarWorkstationUi.MIL_PHOS, false);
        RadarGuiTheme.drawLamp(g, left + PW - 28, top + 5, 5, RadarWorkstationUi.MIL_PHOS, lase);
        RadarGuiTheme.drawLamp(g, left + PW - 18, top + 5, 5, RadarWorkstationUi.MIL_FRIEND, bound > 0);

        int ppiX = left + 8;
        int ppiY = top + 22;
        double sweep = (System.currentTimeMillis() / 28.0) % 360.0;
        RadarWorkstationUi.drawSituationSa(g, font, ppiX, ppiY, PPI,
                sweep, 14.0, LaserPointerOps.FAR_GATE,
                null, null, false, 0f,
                90f, List.of(), List.of(), List.of(), 0L, -1L);
        g.drawString(font, "600m", ppiX + 4, ppiY + 4, RadarWorkstationUi.MIL_MUTED, false);
        if (lase) {
            g.drawCenteredString(font, "LASE", ppiX + PPI / 2, ppiY + PPI / 2 - 4, RadarWorkstationUi.MIL_WARN);
        } else if (bound <= 0) {
            g.drawCenteredString(font, "NO IFF", ppiX + PPI / 2, ppiY + PPI / 2 - 4, RadarWorkstationUi.MIL_WARN);
        }

        int rx = left + 8 + PPI + 12;
        int rightW = left + PW - 10 - rx;
        if (iff != null) iff.draw(g, font, bound);

        int priBoxY = top + 22 + IffXpdrPanel.H + 8;
        RadarWorkstationUi.drawGroupBox(g, font, rx - 2, priBoxY, rightW + 4, 22, "PRI");
        g.drawString(font, "HAND / POD / LOW", rx + 124, priBoxY + 8, RadarWorkstationUi.MIL_MUTED, false);

        int hookY = priBoxY + 28;
        int hookH = 72;
        RadarWorkstationUi.drawGroupBox(g, font, rx - 2, hookY, rightW + 4, hookH, "HOOK");
        g.drawString(font, "本舰光电吊舱占用 PRI 2", rx + 6, hookY + 10, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, "手持选 2 与吊舱同级、取近者", rx + 6, hookY + 22, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "激光弹优先 PRI 1 单兵", rx + 6, hookY + 36, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, "其次本舰吊舱，再次 PRI 3", rx + 6, hookY + 48, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "远火进光斑或指示员 600m 才跟激光", rx + 6, hookY + 60, RadarWorkstationUi.MIL_AMBER, false);

        RadarWorkstationUi.drawSoftKeyRail(g, left + 2, top + PH - 26, PW - 4, 24);
        String status = String.format("PRI %d  %s  IFF %s",
                pri,
                lase ? "LASE" : "STBY",
                bound > 0 ? String.format("%04d", bound) : "----");
        g.drawString(font, status, left + 74, top + PH - 18, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, "ESC", left + PW - 28, top + PH - 18, RadarWorkstationUi.MIL_MUTED, false);

        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (iff != null && iff.clickDigits(this, mx, my)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 || key == 335) {
            save();
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        save();
        super.onClose();
    }

    private void sendNow() {
        RadarAddonNetwork.sendToServer(new LaserPointerConfigPacket(
                hand == InteractionHand.OFF_HAND ? 1 : 0, parseIff(), pri));
    }

    private void save() {
        if (saved) return;
        saved = true;
        sendNow();
    }

    private int parseIff() {
        return iff != null ? iff.parseCode() : 0;
    }
}
