package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.RadarFeedTunePacket;
import com.yourname.radaraddon.radar.RadarAperture;
import com.yourname.radaraddon.radar.RadarFeedFx;
import com.yourname.radaraddon.radar.RadarFeedOpenSnap;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.radar.SensorRf;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 馈源：发射频率 GHz + 喇叭辐射方向图宽度。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class RadarFeedScreen extends Screen {

    private static final int PW = 320;
    private static final int PH = 214;

    private static RadarFeedScreen OPEN;

    private final RadarFeedOpenSnap snap;
    private float ghz;
    private float hpbw;
    private int left;
    private int top;
    private boolean saved;
    private EditBox ghzBox;

    public RadarFeedScreen(RadarFeedOpenSnap snap) {
        super(Component.literal("RADAR FEED"));
        this.snap = snap != null ? snap : new RadarFeedOpenSnap(
                net.minecraft.core.BlockPos.ZERO, 0, net.minecraft.core.BlockPos.ZERO,
                RadarFeedOps.DEFAULT_GHZ, RadarFeedOps.DEFAULT_HPBW, 1, 1, 4f);
        this.ghz = RadarFeedOps.clampGhz(this.snap.ghz);
        this.hpbw = RadarFeedOps.clampHpbw(this.snap.hpbw);
    }

    public static boolean isOpen() {
        return OPEN != null;
    }

    public static void clearLive() {
        OPEN = null;
    }

    public static float liveGhz() {
        return OPEN != null ? RadarFeedOps.clampGhz(OPEN.ghz) : RadarFeedOps.DEFAULT_GHZ;
    }

    public static float liveHpbw() {
        return OPEN != null ? RadarFeedOps.clampHpbw(OPEN.hpbw) : RadarFeedOps.DEFAULT_HPBW;
    }

    public static RadarFeedOpenSnap liveSnap() {
        return OPEN != null ? OPEN.snap : null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        OPEN = this;
        left = (width - PW) / 2;
        top = (height - PH) / 2;
        ghzBox = new EditBox(font, left + 88, top + 36, 72, 14, Component.literal("GHz"));
        ghzBox.setMaxLength(8);
        ghzBox.setValue(String.format("%.2f", ghz));
        ghzBox.setResponder(s -> {
            try {
                ghz = RadarFeedOps.clampGhz(Float.parseFloat(s.replace(',', '.')));
            } catch (Exception ignored) {
            }
        });
        addRenderableWidget(ghzBox);

        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 164, top + 36, 22, 14,
                Component.literal("-"), b -> nudgeGhz(-0.05f)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 188, top + 36, 22, 14,
                Component.literal("+"), b -> nudgeGhz(0.05f)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 214, top + 36, 36, 14,
                Component.literal("−0.5"), b -> nudgeGhz(-0.5f)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 252, top + 36, 36, 14,
                Component.literal("+0.5"), b -> nudgeGhz(0.5f)));

        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 164, top + 72, 22, 14,
                Component.literal("-"), b -> nudgeHpbw(-5f)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 188, top + 72, 22, 14,
                Component.literal("+"), b -> nudgeHpbw(5f)));

        addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + 10, top + PH - 22, 56, 16,
                Component.literal("STORE"), b -> {
                    save();
                    onClose();
                }));
        setInitialFocus(ghzBox);
    }

    private void nudgeGhz(float d) {
        ghz = RadarFeedOps.clampGhz(ghz + d);
        if (ghzBox != null) {
            ghzBox.setValue(String.format("%.2f", ghz));
        }
    }

    private void nudgeHpbw(float d) {
        hpbw = RadarFeedOps.clampHpbw(hpbw + d);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= left + 10 && mx <= left + PW - 10 && my >= top + 30 && my <= top + 56) {
            nudgeGhz(delta > 0 ? 0.05f : -0.05f);
            return true;
        }
        if (mx >= left + 10 && mx <= left + PW - 10 && my >= top + 64 && my <= top + 92) {
            nudgeHpbw(delta > 0 ? 5f : -5f);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88020404);
        RadarWorkstationUi.drawMilFrame(g, left, top, PW, PH);
        RadarGuiTheme.drawScanlines(g, left + 2, top + 16, PW - 4, PH - 18);

        RadarBand band = RadarBand.fromGHz(ghz);
        int bandCol = RadarFeedFx.bandArgb(band);
        g.drawString(font, "RADAR FEED  " + band.code + "-BAND", left + 8, top + 4,
                bandCol, false);

        RadarWorkstationUi.drawGroupBox(g, font, left + 10, top + 24, PW - 20, 36, "发射频率");
        g.drawString(font, "GHz", left + 18, top + 40, RadarWorkstationUi.MIL_MUTED, false);
        long hz = Math.round(ghz * 1_000_000_000.0);
        g.drawString(font, String.format("%d Hz  %s", hz, band.desc), left + 18, top + 52,
                RadarWorkstationUi.MIL_TEXT, false);

        RadarWorkstationUi.drawGroupBox(g, font, left + 10, top + 62, PW - 20, 36, "辐射方向图宽度");
        g.drawString(font, String.format("HPBW  %.0f°  （锥张角）", hpbw), left + 18, top + 76,
                RadarWorkstationUi.MIL_PHOS, false);

        int blocks = Math.max(1, snap.apBlocks);
        double dish = Math.sqrt(blocks);
        double req = RadarAperture.requiredIllumDeg(dish, snap.feedAlong);
        float eta = RadarAperture.illuminEfficiency(hpbw, req);
        boolean spill = RadarAperture.spillover(hpbw, req);
        double range = RadarAperture.detectRangeBlocks(blocks, 0);
        double lam = SensorRf.lambdaGhz(ghz);

        RadarWorkstationUi.drawGroupBox(g, font, left + 10, top + 100, PW - 20, 80, "推算 / 方向图");
        int polarR = 32;
        int polarX = left + PW - 28 - polarR;
        int polarY = top + 142;
        RadarFeedFx.drawPolar(g, polarX, polarY, polarR, hpbw, req, spill, bandCol);
        g.drawString(font, String.format("IEEE %s  λ %.3fm  胶 %d 块",
                band.code, lam, blocks), left + 18, top + 112, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, String.format("锅张角 %.0f°  发波 %.0f%%%s",
                req, eta * 100f, spill ? "  泄漏" : ""), left + 18, top + 124,
                spill ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_TEXT, false);
        String rangeLine = blocks <= 1
                ? String.format("探测约 %.0fm  （胶1块；9块≈1.5km）", range)
                : String.format("探测约 %.0fm  （胶 %d 块）", range, blocks);
        g.drawString(font, rangeLine, left + 18, top + 136, RadarWorkstationUi.MIL_PHOS, false);
        g.drawString(font, "扇=HPBW  虚弧=锅面  世界锥跟拧", left + 18, top + 148,
                RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "L绿 S黄 C橙 X红 Ku粉", left + 18, top + 160,
                bandCol, false);

        RadarWorkstationUi.drawSoftKeyRail(g, left + 2, top + PH - 26, PW - 4, 24);
        g.drawString(font, String.format("%s  %.2fGHz  %.0f°", band.code, ghz, hpbw),
                left + 74, top + PH - 18, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, "ESC", left + PW - 28, top + PH - 18, RadarWorkstationUi.MIL_MUTED, false);

        super.render(g, mx, my, pt);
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
    public void removed() {
        if (OPEN == this) {
            OPEN = null;
        }
        super.removed();
    }

    @Override
    public void onClose() {
        save();
        if (OPEN == this) {
            OPEN = null;
        }
        super.onClose();
    }

    private void save() {
        if (saved) {
            return;
        }
        saved = true;
        try {
            if (ghzBox != null) {
                ghz = RadarFeedOps.clampGhz(Float.parseFloat(ghzBox.getValue().replace(',', '.')));
            }
        } catch (Exception ignored) {
        }
        com.yourname.radaraddon.network.ExtNetwork.sendToServer(new RadarFeedTunePacket(
                snap.worldPos, snap.entityId, snap.localPos, ghz, hpbw));
        try {
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.playNotifySound(ModSounds.RADIO_TUNE.get(), SoundSource.PLAYERS, 0.55f, 1.05f);
            }
        } catch (Throwable ignored) {
        }
    }
}
