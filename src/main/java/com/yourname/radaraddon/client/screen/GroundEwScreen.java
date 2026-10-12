package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.GroundEwBlockEntity;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetIffCodePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 地面干扰站：IFF 井格 + FE + 开/关。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class GroundEwScreen extends Screen {

    private static final int PW = 280;
    private static final int PH = 148;

    private final BlockPos pos;
    private IffXpdrPanel iff;
    private int left;
    private int top;
    private boolean saved;

    public GroundEwScreen(BlockPos pos) {
        super(Component.literal("GROUND EW"));
        this.pos = pos;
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
        GroundEwBlockEntity be = be();
        int bound = be != null ? be.iffCode() : 0;
        iff = new IffXpdrPanel().create(font, this::sendNow);
        iff.layout(left + 12, top + 28);
        iff.syncFrom(bound);
        addRenderableWidget(iff.box);
        addRenderableWidget(iff.setBtn);
        addRenderableWidget(iff.clrBtn);
        setInitialFocus(iff.box);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xC0020404);
        RadarWorkstationUi.drawMilFrame(g, left, top, PW, PH);
        RadarGuiTheme.drawScanlines(g, left + 2, top + 16, PW - 4, PH - 18);

        GroundEwBlockEntity be = be();
        int bound = be != null ? be.iffCode() : 0;
        if (iff != null) iff.syncFrom(bound);
        int shown = iff != null ? iff.parseCode() : bound;
        boolean live = be != null && be.radiating();
        int fe = be != null ? be.feStored() : 0;

        String title = "GROUND EW"
                + (shown > 0 ? "  IFF " + String.format("%04d", shown) : "  IFF ----");
        g.drawString(font, title, left + 8, top + 4, RadarWorkstationUi.MIL_PHOS, false);
        RadarGuiTheme.drawLamp(g, left + PW - 28, top + 5, 5, RadarWorkstationUi.MIL_PHOS, live);
        RadarGuiTheme.drawLamp(g, left + PW - 18, top + 5, 5, RadarWorkstationUi.MIL_FRIEND, shown > 0);

        if (iff != null) iff.draw(g, font, bound);

        RadarWorkstationUi.drawGroupBox(g, font, left + 10, top + 50, PW - 20, 52, "JAM");
        g.drawString(font, live ? "TX ON  DOME 480m" : "STBY", left + 18, top + 64,
                live ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, String.format("FE %d / %d", fe, GroundEwBlockEntity.ENERGY_CAP),
                left + 18, top + 76, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, "同码不致盲  <" + (int) GroundEwIndex.BURN_THROUGH_M + "m 烧穿",
                left + 18, top + 88, RadarWorkstationUi.MIL_MUTED, false);

        RadarWorkstationUi.drawSoftKeyRail(g, left + 2, top + PH - 26, PW - 4, 24);
        g.drawString(font, live ? "RADIATE" : "SAFE", left + 10, top + PH - 18,
                live ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "SNEAK+USE IFF   USE TOGGLE", left + 74, top + PH - 18,
                RadarWorkstationUi.MIL_TEXT, false);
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
        RadarAddonNetwork.sendToServer(new SetIffCodePacket(pos, parseIff()));
    }

    private void save() {
        if (saved) return;
        saved = true;
        sendNow();
    }

    private int parseIff() {
        return iff != null ? iff.parseCode() : 0;
    }

    private GroundEwBlockEntity be() {
        if (minecraft == null || minecraft.level == null) return null;
        BlockEntity e = minecraft.level.getBlockEntity(pos);
        return e instanceof GroundEwBlockEntity g ? g : null;
    }
}
