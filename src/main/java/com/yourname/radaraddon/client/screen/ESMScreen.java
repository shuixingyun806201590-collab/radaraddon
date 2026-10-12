package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import com.yourname.radaraddon.ew.EwMode;
import com.yourname.radaraddon.ew.EwPodSnap;
import com.yourname.radaraddon.menu.ESMMenu;
import com.yourname.radaraddon.network.ESMMarkSourcePacket;
import com.yourname.radaraddon.network.EwActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.ToggleChaffPacket;
import com.yourname.radaraddon.network.ToggleDeceptionPacket;
import com.yourname.radaraddon.network.ToggleJammingPacket;
import com.yourname.radaraddon.network.TogglePowerPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 舰载 EW 工作台：RWR + 频谱 + 吊舱 EA/EP/GST。无内部 record。
 */
public class ESMScreen extends AbstractContainerScreen<ESMMenu> {
    private boolean powered = true;
    private int threatDirection = -1;
    private boolean isLocked = false;
    private int threatLevel = 0;
    private int chaffCooldown = 0;
    private int chaffCount = ESMBlockEntity.CHAFF_MAX;
    private boolean chaffDispensing = false;
    private int jammingCooldown = 0;
    private int jammingRemaining = 0;
    private boolean deceptionActive = false;
    private int deceptionCooldown = 0;
    private int deceptionRemaining = 0;
    private int missileDir = -1;
    private boolean missileActive = false;
    private byte rwrKind;
    private int rwrPacked;
    private EwPodSnap ew = EwPodSnap.EMPTY;

    private Button chaffButton;
    private Button jamButton;
    private Button decButton;
    private Button stbyBtn;
    private Button eaBtn;
    private Button epBtn;
    private Button gstBtn;

    private int rwrCx, rwrCy, rwrR;
    private int cardX, cardY, cardW, cardH = 42;

    public ESMScreen(ESMMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 340;
        this.imageHeight = 348;
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.92f, 340, 320);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();

        int railY = this.topPos + 16;
        int bx = this.leftPos + 8;
        stbyBtn = this.addRenderableWidget(new RadarGuiTheme.StyledButton(bx, railY, 42, 14,
                Component.literal("STBY"),
                btn -> RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.setMode(menu.getBlockPos(), EwMode.OFF))));
        bx += 45;
        eaBtn = this.addRenderableWidget(new RadarGuiTheme.StyledButton(bx, railY, 42, 14,
                Component.literal("EA"),
                btn -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.setMode(menu.getBlockPos(), EwMode.EA));
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                }));
        bx += 45;
        epBtn = this.addRenderableWidget(new RadarGuiTheme.StyledButton(bx, railY, 42, 14,
                Component.literal("EP"),
                btn -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.setMode(menu.getBlockPos(), EwMode.EP));
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                }));
        bx += 45;
        gstBtn = this.addRenderableWidget(new RadarGuiTheme.StyledButton(bx, railY, 48, 14,
                Component.literal("GST"),
                btn -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.setMode(menu.getBlockPos(), EwMode.GST));
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                }));

        int btnY1 = this.topPos + imageHeight - 50;
        int btnH = 18;
        int gap = 3;
        int x = this.leftPos + 8;
        int[] widths = {36, 52, 48, 48, 64};
        this.addRenderableWidget(new RadarGuiTheme.StyledButton(x, btnY1, widths[0], btnH,
                Component.literal(powered ? "关闭" : "开启"),
                btn -> {
                    powered = !powered;
                    btn.setMessage(Component.literal(powered ? "关闭" : "开启"));
                    RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(), powered));
                }));
        x += widths[0] + gap;
        this.addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, btnY1, widths[1], btnH,
                Component.literal("引导反辐射"),
                btn -> RadarAddonNetwork.INSTANCE.sendToServer(new ESMMarkSourcePacket(menu.getBlockPos()))));
        x += widths[1] + gap;
        jamButton = this.addRenderableWidget(new RadarGuiTheme.StyledButton(x, btnY1, widths[2], btnH,
                Component.literal("干扰 EA"),
                btn -> {
                    boolean on = ew != null && ew.hasEw && ew.mode == EwMode.EA;
                    RadarAddonNetwork.INSTANCE.sendToServer(new ToggleJammingPacket(menu.getBlockPos(), !on));
                    if (!on) {
                        RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                    }
                }));
        x += widths[2] + gap;
        decButton = this.addRenderableWidget(new RadarGuiTheme.StyledButton(x, btnY1, widths[3], btnH,
                Component.literal("欺骗 EP"),
                btn -> {
                    boolean on = ew != null && ew.hasEw && (ew.mode == EwMode.EP || ew.mode == EwMode.GST);
                    RadarAddonNetwork.INSTANCE.sendToServer(new ToggleDeceptionPacket(menu.getBlockPos(), !on));
                    if (!on) {
                        RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                    }
                }));
        x += widths[3] + gap;
        chaffButton = this.addRenderableWidget(new RadarGuiTheme.SelectableButton(x, btnY1, widths[4], btnH,
                Component.literal(chaffDispensing ? "停自动" : "自动诱饵"),
                btn -> RadarAddonNetwork.INSTANCE.sendToServer(new ToggleChaffPacket(menu.getBlockPos(), !chaffDispensing)),
                () -> chaffDispensing));

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 50, this.topPos + imageHeight - 26, 200, btnH,
                Component.literal("停止干扰 / 欺骗 / 自动诱饵"),
                btn -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(new ToggleJammingPacket(menu.getBlockPos(), false));
                    RadarAddonNetwork.INSTANCE.sendToServer(new ToggleDeceptionPacket(menu.getBlockPos(), false));
                    RadarAddonNetwork.INSTANCE.sendToServer(new ToggleChaffPacket(menu.getBlockPos(), false));
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.setMode(menu.getBlockPos(), EwMode.OFF));
                    RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.clear(menu.getBlockPos()));
                }));

        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        RadarGuiTheme.drawWindow(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);

        boolean alert = threatLevel > 0 || missileActive;
        String threatTitle = missileActive ? "MISSILE"
                : (threatLevel == 2 ? "FC LOCK" : (threatLevel == 1 ? "SEARCH" : "CLEAR"));
        int threatColor = missileActive || threatLevel == 2 ? EsmSuitePainter.WARN
                : (threatLevel == 1 ? EsmSuitePainter.PHOS : RadarGuiTheme.C_ACCENT);
        EsmSuitePainter.drawHeader(g, this.font, this.leftPos, this.topPos, this.imageWidth,
                powered, alert, threatTitle, threatColor);

        EsmSuitePainter.drawFeRails(g, this.font, this.leftPos + 8, this.topPos + 32, this.imageWidth - 16, ew);

        int bodyTop = this.topPos + 46;
        int bodyH = this.imageHeight - 148;
        int leftW = (int) (this.imageWidth * 0.56f);
        rwrR = Math.min(78, Math.min(leftW / 2 - 18, bodyH / 2 - 8));
        rwrCx = this.leftPos + leftW / 2;
        rwrCy = bodyTop + bodyH / 2 - 6;
        int statusTop = bodyTop + bodyH;
        EsmSuitePainter.drawRwr(g, this.font, rwrCx, rwrCy, rwrR,
                threatDirection, threatLevel, missileDir, missileActive, ew, rwrKind, statusTop, rwrPacked);

        int rx = this.leftPos + leftW;
        int rw = this.imageWidth - leftW - 10;
        EsmSuitePainter.drawRight(g, this.font, rx, bodyTop, rw, bodyH,
                threatDirection, threatLevel, missileActive, missileDir, ew, rwrKind);

        cardX = this.leftPos + 12;
        cardY = this.topPos + this.imageHeight - 100;
        cardW = this.imageWidth - 24;
        EsmSuitePainter.drawCards(g, this.font, cardX, cardY, cardW,
                chaffCount, ESMBlockEntity.CHAFF_MAX, chaffDispensing, ew, deceptionActive);

        refreshButtonLabels();
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void refreshButtonLabels() {
        if (chaffButton != null) {
            String expected = chaffDispensing ? "停自动" : "自动诱饵";
            if (!chaffButton.getMessage().getString().equals(expected)) {
                chaffButton.setMessage(Component.literal(expected));
            }
        }
        boolean has = ew != null && ew.hasEw;
        if (jamButton != null) {
            String j = !has ? "干扰·需舱" : (ew.mode == EwMode.EA ? "停干扰" : "干扰 EA");
            if (!jamButton.getMessage().getString().equals(j)) jamButton.setMessage(Component.literal(j));
        }
        if (decButton != null) {
            boolean ep = has && (ew.mode == EwMode.EP || ew.mode == EwMode.GST);
            String d = !has ? "欺骗·需舱" : (ep ? "停欺骗" : "欺骗 EP");
            if (!decButton.getMessage().getString().equals(d)) decButton.setMessage(Component.literal(d));
        }
        tintMode(stbyBtn, has && ew.mode == EwMode.OFF);
        tintMode(eaBtn, has && ew.mode == EwMode.EA);
        tintMode(epBtn, has && ew.mode == EwMode.EP);
        tintMode(gstBtn, has && ew.mode == EwMode.GST);
    }

    private static void tintMode(Button b, boolean on) {
        if (b == null) return;
        b.setFocused(on);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (EsmSuitePainter.inDisk(mx, my, rwrCx, rwrCy, rwrR)) {
                double deg = EsmSuitePainter.bearingFromClick(mx, my, rwrCx, rwrCy);
                RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.cue(menu.getBlockPos(), deg));
                return true;
            }
            int card = EsmSuitePainter.cardAt(mx, my, cardX, cardY, cardW, cardH);
            if (card == 0) {
                RadarAddonNetwork.INSTANCE.sendToServer(new ToggleChaffPacket(menu.getBlockPos(), !chaffDispensing));
                return true;
            }
            if (card == 1) {
                boolean on = ew != null && ew.hasEw && ew.mode == EwMode.EA;
                RadarAddonNetwork.INSTANCE.sendToServer(new ToggleJammingPacket(menu.getBlockPos(), !on));
                if (!on) RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                return true;
            }
            if (card == 2) {
                boolean on = ew != null && ew.hasEw && (ew.mode == EwMode.EP || ew.mode == EwMode.GST);
                RadarAddonNetwork.INSTANCE.sendToServer(new ToggleDeceptionPacket(menu.getBlockPos(), !on));
                if (!on) RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.designate(menu.getBlockPos(), 0, 0, 0, 0));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    public void updateState(int threatDir, boolean locked, int tLevel, int chaffCd, int jamCd, int jamRem, boolean pwr,
                            boolean deceptionAct, int deceptionCd, int deceptionRem,
                            int missileDir, boolean missileActive,
                            int chaffCount, boolean chaffDispensing) {
        updateState(threatDir, locked, tLevel, chaffCd, jamCd, jamRem, pwr,
                deceptionAct, deceptionCd, deceptionRem, missileDir, missileActive,
                chaffCount, chaffDispensing, (byte) 0, EwPodSnap.EMPTY);
    }

    public void updateState(int threatDir, boolean locked, int tLevel, int chaffCd, int jamCd, int jamRem, boolean pwr,
                            boolean deceptionAct, int deceptionCd, int deceptionRem,
                            int missileDir, boolean missileActive,
                            int chaffCount, boolean chaffDispensing,
                            byte rwrKind, EwPodSnap ew) {
        updateState(threatDir, locked, tLevel, chaffCd, jamCd, jamRem, pwr,
                deceptionAct, deceptionCd, deceptionRem, missileDir, missileActive,
                chaffCount, chaffDispensing, rwrKind, ew, 0);
    }

    public void updateState(int threatDir, boolean locked, int tLevel, int chaffCd, int jamCd, int jamRem, boolean pwr,
                            boolean deceptionAct, int deceptionCd, int deceptionRem,
                            int missileDir, boolean missileActive,
                            int chaffCount, boolean chaffDispensing,
                            byte rwrKind, EwPodSnap ew, int rwrPacked) {
        this.threatDirection = threatDir;
        this.isLocked = locked;
        this.threatLevel = tLevel;
        this.chaffCooldown = chaffCd;
        this.jammingCooldown = jamCd;
        this.jammingRemaining = jamRem;
        this.powered = pwr;
        this.deceptionActive = deceptionAct;
        this.deceptionCooldown = deceptionCd;
        this.deceptionRemaining = deceptionRem;
        this.missileDir = missileDir;
        this.missileActive = missileActive;
        this.chaffCount = chaffCount;
        this.chaffDispensing = chaffDispensing;
        this.rwrKind = rwrKind;
        this.rwrPacked = rwrPacked;
        this.ew = ew == null ? EwPodSnap.EMPTY : ew;
    }
}
