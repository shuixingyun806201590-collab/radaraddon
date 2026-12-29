package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.client.display.AirbornePpiGeom;
import com.yourname.radaraddon.client.display.AirborneContactView;
import com.yourname.radaraddon.client.display.AirborneContactStyle;
import com.yourname.radaraddon.client.display.AirborneDisplayRange;
import com.yourname.radaraddon.client.display.AirborneHudControls;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.client.display.PpiFx;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.network.AirborneMarkSourcePacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.AirborneRackFirePacket;
import com.yourname.radaraddon.network.CrewHandoffPacket;
import com.yourname.radaraddon.network.LockAirborneTargetPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAirborneChannelPacket;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.radar.AirborneScanRaster;
import com.yourname.radaraddon.client.AirborneBeam;
import com.yourname.radaraddon.network.SetHudCuesPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 战争雷霆风格 AZ/EL B-scope，画在面罩右下角。屏幕空间固定，不随机体滚转。
 */
public final class HudRadarScope {

    /** A/B fallback for profiling against the original immediate-fill path. */
    private static final boolean LEGACY_DASHES = Boolean.getBoolean("radaraddon.hudLegacyDashes");

    public static final int AZ_HALF_TWS = 60;
    public static final int EL_HALF_TWS = 30;

    private static HudRadarLayout last;
    private static int dragCorner = -1;
    private static int dragAnchorX;
    private static int dragAnchorY;
    private static final int CORNER = 10;
    /** HUD 雷达图当前选中（未锁也可在面罩上画绿框）。 */
    public static long selectedShipId;
    private static long lastFireMs;
    private static long lastFireFeedbackMs;
    private static long lastDecoyMs;
    private static int rocketRipple;
    private static final long FIRE_GAP_MS = 750L;
    private static final long ROCKET_GAP_MS = 80L;

    /** 面罩黄框：TWS/STT 自动，SCR 由 F 进表。 */
    private static final List<Long> cueIds = new ArrayList<>();
    private static final List<Long> lastSentCues = new ArrayList<>();
    private static int cueSyncCooldown;
    /** 新进黄框约 40°；已进表要偏到约 60° 才掉。 */
    private static final float VIEW_ENTER_COS = 0.7660f;
    private static final float VIEW_KEEP_COS = 0.5000f;
    private static final float AIM_COS = 0.9397f; // 20° 兜底锥（主路径走面罩 TD 框）
    private static long lastLockSentId;
    private static long lastLockSentMs;
    /** 0 藏按钮，1 带字，2 只有框。 */
    private static int chrome = 1;
    /** 0 方位×俯仰，1 方位×距离（型号决定量程档位），2 方位×闭合速度。默认距离镜。 */
    private static int viewMode = 1;
    /** HUD 量程（米）；有 feed 时与控制台/墙屏共用其本地显示设置。 */
    private static int hudRangeM = AirborneDisplayRange.DEFAULT_METERS;
    /** 0 全显，1 只留接近，2 丢掉陷波里的慢目标。 */
    private static int doppler;
    private static boolean dragScan;
    private static BlockPos dragPos;
    private static int dragStartX;
    private static int dragStartY;
    private static float dragBaseAz;
    private static float dragBaseEl;
    private static int dragAzHalf;
    private static int dragElHalf;
    private static float dragSentAz = 999f;
    private static float dragSentEl = 999f;
    private static long dragSentMs;
    private static boolean inFeed(SensorFeedCache.AirborneFeed feed, long shipId) {
        if (feed == null || feed.targets == null || shipId == 0) return false;
        for (var t : feed.targets) {
            if (t.shipId() == shipId) return HudTargetFilter.matches(t) && AirborneContactView.selectable(t, feed);
        }
        return false;
    }

    private static boolean feedFriend(SensorFeedCache.AirborneFeed feed, long shipId) {
        if (feed == null || feed.targets == null || shipId == 0) return false;
        for (var t : feed.targets) {
            if (t.shipId() == shipId && t.iffFriend()) return true;
        }
        return false;
    }

    private HudRadarScope() {}

    public static boolean isCue(long shipId) {
        return shipId != 0 && cueIds.contains(shipId);
    }

    public static List<Long> cues() {
        return cueIds;
    }

    public static HudRadarLayout lastLayout() {
        return last;
    }

    /** 右下角大 B-scope。先调用可让 IAS/ALT/SMS 让位。 */
    public static HudRadarLayout place(int sw, int sh, boolean showButtons) {
        return place(sw, sh, showButtons, false);
    }

    static HudRadarLayout place(int sw, int sh, boolean showButtons, boolean compact) {
        HudRadarLayout L = new HudRadarLayout();
        HudLayoutPrefs.Data p = HudLayoutPrefs.get();
        int maxW = Math.max(HudLayoutPrefs.MIN_RADAR_W, Math.min(HudLayoutPrefs.MAX_RADAR_W, sw - 8));
        int maxH = Math.max(HudLayoutPrefs.MIN_RADAR_H, Math.min(HudLayoutPrefs.MAX_RADAR_H, sh - 8));
        int defW = Mth.clamp((int) (sw * 0.26f), 150, Math.min(220, maxW));
        int defH = Mth.clamp((int) (sh * 0.38f), 150, Math.min(200, maxH));
        L.w = p.radarW > 0 ? Mth.clamp(p.radarW, HudLayoutPrefs.MIN_RADAR_W, maxW) : defW;
        L.h = p.radarH > 0 ? Mth.clamp(p.radarH, HudLayoutPrefs.MIN_RADAR_H, maxH) : defH;
        if (compact && !p.radarPlaced && p.radarW <= 0 && p.radarH <= 0) {
            L.w = Mth.clamp(sw / 5, 120, 176);
            L.h = Mth.clamp(sh * 29 / 100, 116, 156);
        }
        if (p.radarPlaced) {
            L.x = Mth.clamp(p.radarX, 0, Math.max(0, sw - L.w));
            L.y = Mth.clamp(p.radarY, 0, Math.max(0, sh - L.h));
        } else {
            L.x = sw - 5 - L.w;
            L.y = sh - 4 - L.h;
        }
        if (com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos != null
                && HudLayoutPrefs.placed(HudLayoutPrefs.Piece.WSOSLAVE)) {
            L.x = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.WSOSLAVE), 0, Math.max(0, sw - L.w));
            L.y = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.WSOSLAVE), 0, Math.max(0, sh - L.h));
        }
        L.gx = L.x + 22;
        L.gy = L.y + (compact ? 40 : 56);
        L.gw = Math.max(24, L.w - 28);
        L.gh = Math.max(24, showButtons ? L.h - 90 : L.h - (compact ? 46 : 62));
        last = L;
        return L;
    }

    public static boolean isResizing() {
        return dragCorner >= 0;
    }

    /** 0=NW 1=NE 2=SW 3=SE，未命中 -1。 */
    public static int hitCorner(int mx, int my) {
        HudRadarLayout L = last;
        if (L == null) return -1;
        if (inCorner(mx, my, L.x, L.y)) return 0;
        if (inCorner(mx, my, L.x + L.w - CORNER, L.y)) return 1;
        if (inCorner(mx, my, L.x, L.y + L.h - CORNER)) return 2;
        if (inCorner(mx, my, L.x + L.w - CORNER, L.y + L.h - CORNER)) return 3;
        return -1;
    }

    public static boolean beginResize(int mx, int my) {
        HudRadarLayout L = last;
        int c = hitCorner(mx, my);
        if (L == null || c < 0) return false;
        dragCorner = c;
        switch (c) {
            case 0 -> {
                dragAnchorX = L.x + L.w;
                dragAnchorY = L.y + L.h;
            }
            case 1 -> {
                dragAnchorX = L.x;
                dragAnchorY = L.y + L.h;
            }
            case 2 -> {
                dragAnchorX = L.x + L.w;
                dragAnchorY = L.y;
            }
            default -> {
                dragAnchorX = L.x;
                dragAnchorY = L.y;
            }
        }
        return true;
    }

    public static void dragResize(int mx, int my, int sw, int sh) {
        if (dragCorner < 0) return;
        int minW = HudLayoutPrefs.MIN_RADAR_W;
        int minH = HudLayoutPrefs.MIN_RADAR_H;
        int maxW = Math.max(minW, Math.min(HudLayoutPrefs.MAX_RADAR_W, sw - 4));
        int maxH = Math.max(minH, Math.min(HudLayoutPrefs.MAX_RADAR_H, sh - 4));
        int x;
        int y;
        int w;
        int h;
        switch (dragCorner) {
            case 0 -> {
                x = Mth.clamp(mx, Math.max(0, dragAnchorX - maxW), dragAnchorX - minW);
                y = Mth.clamp(my, Math.max(0, dragAnchorY - maxH), dragAnchorY - minH);
                w = dragAnchorX - x;
                h = dragAnchorY - y;
            }
            case 1 -> {
                y = Mth.clamp(my, Math.max(0, dragAnchorY - maxH), dragAnchorY - minH);
                x = dragAnchorX;
                w = Mth.clamp(mx - x, minW, Math.min(maxW, sw - x));
                h = dragAnchorY - y;
            }
            case 2 -> {
                x = Mth.clamp(mx, Math.max(0, dragAnchorX - maxW), dragAnchorX - minW);
                y = dragAnchorY;
                w = dragAnchorX - x;
                h = Mth.clamp(my - y, minH, Math.min(maxH, sh - y));
            }
            default -> {
                x = dragAnchorX;
                y = dragAnchorY;
                w = Mth.clamp(mx - x, minW, Math.min(maxW, sw - x));
                h = Mth.clamp(my - y, minH, Math.min(maxH, sh - y));
            }
        }
        x = Mth.clamp(x, 0, Math.max(0, sw - w));
        y = Mth.clamp(y, 0, Math.max(0, sh - h));
        HudLayoutPrefs.applyRadarBox(x, y, w, h);
    }

    public static void endResize() {
        if (dragCorner < 0) return;
        dragCorner = -1;
        HudLayoutPrefs.save();
    }

    private static boolean inCorner(int mx, int my, int x, int y) {
        return mx >= x && mx < x + CORNER && my >= y && my < y + CORNER;
    }

    public static int altTapeX(int sw, int sh) {
        HudRadarLayout L = last != null ? last : place(sw, sh, false);
        return Math.max(sw / 2 + 40, L.x - 48);
    }

    public static void render(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos,
                              SensorFeedCache.AirborneFeed feed, float alpha, boolean showButtons,
                              int mx, int my) {
        // Preserve the complete readout for callers that have not adopted the
        // head-mounted display's single target-information area.
        renderScope(g, font, mc, radarPos, feed, alpha, showButtons, mx, my, true, true);
    }

    public static void render(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos,
                              SensorFeedCache.AirborneFeed feed, float alpha, boolean showButtons,
                              int mx, int my, boolean detailed) {
        renderScope(g, font, mc, radarPos, feed, alpha, showButtons, mx, my, detailed, false);
    }

    private static void renderScope(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos,
                                    SensorFeedCache.AirborneFeed feed, float alpha, boolean showButtons,
                                    int mx, int my, boolean detailed, boolean primaryReadout) {
        HudWeaponClassSync.tick(radarPos); // AIR-GND-1: selected weapon class gates the cockpit radar
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        boolean bars = showButtons && chrome != 0;
        HudRadarLayout L = place(sw, sh, bars, !detailed);

        int bg = HmdSymbology.withAlpha(0xFF03161A, Math.min(detailed ? 0.78f : 0.58f, alpha));
        g.fill(L.x, L.y, L.x + L.w, L.y + L.h, bg);
        int frame = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.9f);
        HmdSymbology.corners(g, L.x, L.y, L.w, L.h, 9, frame);
        g.fill(L.x + 5, L.y + 13, L.x + L.w - 5, L.y + 14, frame & 0x55ffffff);

        int profileId = AirborneContactView.profileId(feed);
        double rangeExtent = AirborneContactView.rangeExtent(feed);
        hudRangeM = AirborneDisplayRange.snap(feed != null ? feed.displayRange : hudRangeM, rangeExtent);
        AirborneRadarBlockEntity.AirborneMode mode = feed != null ? feed.mode : AirborneRadarBlockEntity.AirborneMode.TWS;
        int azHalf = azHalf(mode, feed);
        int elHalf = AirbornePpiGeom.scanElHalf(feed);
        double rangeM;
        if (feed != null) {
            feed.displayRange = hudRangeM;
            rangeM = AirbornePpiGeom.rangeMeters(feed);
        } else {
            rangeM = hudRangeM;
        }
        String leftHdr = mode.name();
        String hardware = detailed ? AirborneContactView.status(feed) : compactHardwareStatus(feed);
        int hardwareWidth = Math.max(20, L.w - (detailed ? 38 : 12));
        if (detailed && feed != null && font.width(hardware) > hardwareWidth) {
            String model = AirborneRadarProfile.labelOf(profileId);
            if (hardware.startsWith(model)) hardware = AirborneRadarProfile.shortLabelOf(profileId)
                    + hardware.substring(model.length());
        }
        HmdSymbology.text(g, font, font.plainSubstrByWidth(hardware, hardwareWidth),
                L.x + 6, L.y + 4, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
        if (detailed) {
            HmdSymbology.text(g, font, "RST", L.x + L.w - 24, L.y + 4,
                    HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha));
            L.hits.add(new HudRadarHit("RESET_SEARCH", L.x + L.w - 28, L.y + 2, L.x + L.w - 3, L.y + 14, 0));
        }
        String rightHdr = String.format("%.0f km", rangeM / 1000.0);
        HmdSymbology.text(g, font, leftHdr, L.x + 6, L.y + 16,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
        HmdSymbology.text(g, font, rightHdr, L.x + L.w - 8 - font.width(rightHdr), L.y + 16,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
        String slew = feed != null && feed.scanAuto ? "AUTO" : "MAN";
        int slewW = font.width(slew);
        int slewX = L.x + (L.w - slewW) / 2;
        int slewCol = HmdSymbology.withAlpha(feed != null && feed.scanAuto
                ? HmdSymbology.AMBER : HmdSymbology.PHOS, alpha);
        HmdSymbology.text(g, font, slew, slewX, L.y + 16, slewCol);
        L.hits.add(new HudRadarHit("SLEW", slewX - 3, L.y + 14, slewX + slewW + 3, L.y + 26, 0));
        L.hits.add(new HudRadarHit("HDR_MODE", L.x + 4, L.y + 14, L.x + 8 + font.width(leftHdr), L.y + 26, 0));
        L.hits.add(new HudRadarHit("HDR_RNG", L.x + L.w - 10 - font.width(rightHdr), L.y + 14, L.x + L.w - 2, L.y + 26, 0));

        // A dedicated row keeps filters clear of mode, range, scan ticks and the bottom controls.
        if (detailed) {
            int filterWidth = Math.min((L.w - 14) / 2, Math.max(font.width("全部类型"), font.width("全部尺寸")) + 8);
            addBtn(g, font, L, L.x + 6, L.y + 29, filterWidth, HudTargetFilter.domainLabel(),
                    "FILTER_DOMAIN", HudTargetFilter.domain() != 0, mx, my, alpha);
            addBtn(g, font, L, L.x + 8 + filterWidth, L.y + 29, filterWidth, HudTargetFilter.sizeLabel(),
                    "FILTER_SIZE", HudTargetFilter.size() != 0, mx, my, alpha);
        }

        int muted = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.45f);
        HmdSymbology.text(g, font, "-" + azHalf + "°", L.gx, L.gy - 9, muted);
        HmdSymbology.text(g, font, azHalf + "°", L.gx + L.gw - font.width(azHalf + "°"), L.gy - 9, muted);
        String viewLab = viewMode == 1 ? "B" : (viewMode == 2 ? "V" : "C");
        if (viewMode == 0) {
            HmdSymbology.text(g, font, elHalf + "°", L.x + 2, L.gy + 2, muted);
            HmdSymbology.text(g, font, "0°", L.x + 2, L.gy + L.gh / 2 - 4, muted);
            HmdSymbology.text(g, font, "-" + elHalf + "°", L.x + 2, L.gy + L.gh - 10, muted);
        } else if (viewMode == 1) {
            HmdSymbology.text(g, font, String.format("%.0f", rangeM / 1000.0), L.x + 2, L.gy + 2, muted);
            HmdSymbology.text(g, font, String.format("%.0f", rangeM / 2000.0), L.x + 2, L.gy + L.gh / 2 - 4, muted);
            HmdSymbology.text(g, font, "0", L.x + 2, L.gy + L.gh - 10, muted);
        } else {
            HmdSymbology.text(g, font, "+150", L.x + 2, L.gy + 2, muted);
            HmdSymbology.text(g, font, "VC", L.x + 2, L.gy + L.gh / 2 - 4, muted);
            HmdSymbology.text(g, font, "-50", L.x + 2, L.gy + L.gh - 10, muted);
        }
        HmdSymbology.text(g, font, viewLab, L.gx - 10, L.gy - 9, muted);
        L.hits.add(new HudRadarHit("VIEW", L.gx - 14, L.gy - 12, L.gx - 2, L.gy, 0));

        int grid = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.22f);
        int cx = L.gx + L.gw / 2;
        int cy = L.gy + L.gh / 2;
        if (viewMode != 1) {
            HmdSymbology.hLine(g, L.gx, L.gx + L.gw - 1, cy, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.4f));
        }
        HmdSymbology.vLine(g, cx, L.gy, L.gy + L.gh - 1, grid);
        int lim = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.65f);
        HmdSymbology.hLine(g, L.gx, L.gx + L.gw - 1, L.gy + 1, lim);
        HmdSymbology.hLine(g, L.gx, L.gx + L.gw - 1, L.gy + L.gh - 2, lim);

        float ownHdg = AirbornePpiGeom.ownHeadingDeg(mc.level, radarPos);
        float displayAz = AirbornePpiGeom.scanAzCenter(feed, ownHdg);
        float displayEl = AirbornePpiGeom.scanElCenter(feed);
        boolean raster = feed != null && feed.powered && feed.scan != null && !Float.isNaN(feed.scan.volAzWorld);
        if (raster) {
            drawRaster(g, font, mc, L, feed, displayAz, displayEl, azHalf, elHalf, alpha, detailed);
        } else if (feed != null && feed.powered && feed.scan != null && feed.scan.rfReady) {
            float sweepAz = sweepAzimuth(feed, displayAz, azHalf);
            int sx = azToX(L, sweepAz, azHalf);
            int sweepCol = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.45f);
            HmdSymbology.fillMark(g, sx, L.gy, sx + 1, L.gy + L.gh, sweepCol);
        }
        if (feed != null) {
            float userAz = feed.scan != null && Float.isFinite(feed.scan.userAzWorld) ? feed.scan.userAzWorld : feed.scrScanAngle;
            float scanAz = HmdSymbology.wrap180(userAz - displayAz);
            int scx = azToX(L, scanAz, azHalf);
            int scanCol = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.85f);
            HmdSymbology.fillMark(g, scx, L.gy, scx + 2, L.gy + L.gh, scanCol);
            HmdSymbology.fillMark(g, scx - 2, L.gy, scx + 4, L.gy + 3, scanCol);
            if (viewMode == 0) {
                float userEl = feed.scan != null && Float.isFinite(feed.scan.userElWorld) ? feed.scan.userElWorld : feed.scrScanEl;
                int ey = elToY(L, userEl - displayEl, elHalf);
                HmdSymbology.fillMark(g, L.gx, ey, L.gx + L.gw, ey + 2, scanCol);
                HmdSymbology.fillMark(g, L.gx, ey - 2, L.gx + 3, ey + 4, scanCol);
            }
        }
        float beam = mode == AirborneRadarBlockEntity.AirborneMode.STT ? 8f
                : (mode == AirborneRadarBlockEntity.AirborneMode.SCR ? 25f : azHalf + 1f);
        float scanRel = feed != null ? HmdSymbology.wrap180(feed.scrScanAngle - displayAz) : 0f;
        for (float azTick = -azHalf; azTick <= azHalf + 0.1f; azTick += 15f) {
            if ((mode == AirborneRadarBlockEntity.AirborneMode.SCR
                    || mode == AirborneRadarBlockEntity.AirborneMode.STT)
                    && Math.abs(HmdSymbology.wrap180(azTick - scanRel)) > beam) {
                continue;
            }
            int xx = azToX(L, azTick, azHalf);
            dashedV(g, xx, L.gy, L.gy + L.gh - 1, grid);
        }
        if (viewMode == 1) {
            int halfY = rangeToY(L, rangeM * 0.5, rangeM);
            HmdSymbology.hLine(g, L.gx, L.gx + L.gw - 1, halfY, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.35f));
            for (int i = 1; i <= 2; i++) {
                int yy = rangeToY(L, rangeM * i / 3.0, rangeM);
                dashedH(g, L.gx, L.gx + L.gw - 1, yy, grid);
            }
            int zeroY = L.gy + L.gh - 1;
            HmdSymbology.fillMark(g, L.gx, zeroY, L.gx + L.gw, zeroY + 1, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.55f));
        }
        paintClutter(g, L, feed, displayAz, azHalf, beam, scanRel, mode, rangeM);
        boolean radarOn = feed != null && feed.powered;
        if (!radarOn) {
            int off = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
            HmdSymbology.line(g, L.gx + 8, L.gy + 8, L.gx + L.gw - 8, L.gy + L.gh - 8, off);
            HmdSymbology.line(g, L.gx + L.gw - 8, L.gy + 8, L.gx + 8, L.gy + L.gh - 8, off);
            HmdSymbology.text(g, font, AirborneHudText.text(feed == null ? "no_signal" : "radar_off"),
                    L.gx + 8, L.gy + L.gh / 2, off);
        }
        if (mode == AirborneRadarBlockEntity.AirborneMode.HMS
                && (System.currentTimeMillis() / 250L) % 2L == 0L) {
            int acm = HmdSymbology.withAlpha(0xFF3CFF6A, alpha);
            int m = 10;
            HmdSymbology.line(g, L.gx, L.gy, L.gx + m, L.gy, acm);
            HmdSymbology.line(g, L.gx, L.gy, L.gx, L.gy + m, acm);
            HmdSymbology.line(g, L.gx + L.gw - m, L.gy, L.gx + L.gw, L.gy, acm);
            HmdSymbology.line(g, L.gx + L.gw, L.gy, L.gx + L.gw, L.gy + m, acm);
            HmdSymbology.line(g, L.gx, L.gy + L.gh - m, L.gx, L.gy + L.gh, acm);
            HmdSymbology.line(g, L.gx, L.gy + L.gh, L.gx + m, L.gy + L.gh, acm);
            HmdSymbology.line(g, L.gx + L.gw - m, L.gy + L.gh, L.gx + L.gw, L.gy + L.gh, acm);
            HmdSymbology.line(g, L.gx + L.gw, L.gy + L.gh - m, L.gx + L.gw, L.gy + L.gh, acm);
        }

        Vec3 origin = feed != null && feed.radarPos != null
                ? feed.radarPos : AirborneHmdHud.radarWorldPos(mc.level, radarPos);
        boolean jamSnow = false;
        long nowMs = System.currentTimeMillis();
        // B/C plots with no Doppler filter need no ownship velocity lookup.
        // Resolve it only when a processed contact actually consumes closing speed.
        Vec3 ownVel = null;
        double notchMs = AamSeekerLogic.NOTCH_CLOSING_MAX * 20.0;
        if (radarOn && feed != null && feed.targets != null) {
            for (AirborneRadarTarget t : feed.targets) {
                if (t == null) continue;
                if (t.distance() > rangeM + 50) continue;
                if (t.jammed() && !t.iffFriend()) jamSnow = true;
                if (t.shipId() == 0L && !t.iffFriend()) continue;
                if (!HudTargetFilter.matches(t)) continue;
                float confidenceAlpha = AirborneContactView.opacity(t, feed, nowMs);
                if (confidenceAlpha <= 0.01f) continue;
                // Scope plots use the target and receiver from the same picture.
                Vec3 displayPos = t.pos();
                if (displayPos == null) continue;
                if (mode == AirborneRadarBlockEntity.AirborneMode.STT
                        && feed.primaryLockedId != 0 && t.shipId() != feed.primaryLockedId) {
                    continue;
                }
                boolean eo = AirborneContactView.eo(t, feed);
                boolean direct = eo || AirborneContactView.hms(t, feed);
                boolean needsClosing = viewMode == 2 || (!direct && doppler != 0)
                        || (primaryReadout && t.shipId() == feed.primaryLockedId);
                double vc = 0.0;
                if (needsClosing) {
                    if (ownVel == null)
                        ownVel = com.yourname.radaraddon.client.display.AirborneScopeMarks.ownVel(mc.level, radarPos);
                    vc = AirborneHmdHud.closingMs(origin, ownVel, t.pos(), t.vel());
                }
                if (!direct && doppler == 1 && vc <= 0) continue;
                if (!direct && doppler == 2 && Math.abs(vc) <= notchMs) continue;
                double dx = displayPos.x - origin.x;
                double dy = displayPos.y - origin.y;
                double dz = displayPos.z - origin.z;
                float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(dx, dz) - displayAz);
                float el = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))) - displayEl;
                if (direct) el = Math.max(-elHalf, Math.min(elHalf, el));
                if (Math.abs(az) > azHalf + 2) continue;
                if (viewMode == 0 && Math.abs(el) > elHalf + 2) continue;
                int px = azToX(L, az, azHalf);
                int py = viewMode == 1 ? rangeToY(L, t.distance(), rangeM)
                        : (viewMode == 2 ? vcToY(L, vc) : elToY(L, el, elHalf));
                int triY = L.gy + 3;
                HmdSymbology.fillMark(g, px, triY, px + 1, triY + 1, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.7f));
                HmdSymbology.fillMark(g, px - 1, triY + 1, px + 2, triY + 2, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.7f));
                int hook = cueIds.indexOf(t.shipId());
                boolean cand = hook >= 0;
                boolean sel = t.shipId() == selectedShipId;
                boolean stable = AirborneContactView.stable(t, feed);
                int mark = com.yourname.radaraddon.client.display.AirborneScopeMarks.kind(
                        t, feed.primaryLockedId, feed.lockedShipIds, sel, cand, direct, stable);
                if (mark == com.yourname.radaraddon.client.display.AirborneScopeMarks.SKIP) continue;
                int col;
                if (mark == com.yourname.radaraddon.client.display.AirborneScopeMarks.FRIEND) {
                    col = HmdSymbology.withAlpha(HmdSymbology.FRIEND, 1f);
                } else if (cand) {
                    col = HmdSymbology.withAlpha(HmdSymbology.CUE, alpha);
                } else {
                    col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
                }
                boolean degraded = AirborneContactView.degraded(t, feed);
                if (degraded) col = HmdSymbology.AMBER;
                col = HmdSymbology.withAlpha(col, alpha * confidenceAlpha);
                com.yourname.radaraddon.client.display.AirborneScopeMarks.gui(g, px, py, mark, col);
                AirbornePylonSnap pylon = detailed && stable && t.shipId() == feed.primaryLockedId
                        ? selectedAam(radarPos) : null;
                double fly = pylon == null ? 0.0 : selectedFly(pylon);
                int labelStep = Math.max(10, font.lineHeight + 1);
                // Reserve both rows together; separate clamping can collapse
                // the status and reference onto the same bottom-edge row.
                int stateY = Math.max(L.gy, Math.min(py + 7,
                        L.gy + L.gh - labelStep - (fly > 1 ? labelStep : 0)));
                if (degraded || t.shipId() == feed.primaryLockedId || sel || cand) {
                    String state = AirborneHudText.contact(AirborneContactView.label(t, feed));
                    state = font.plainSubstrByWidth(state, Math.max(0, L.gw - 4));
                    int stateX = Math.max(L.gx + 2, Math.min(px + 8, L.gx + L.gw - font.width(state) - 2));
                    HmdSymbology.text(g, font, state, stateX, stateY, col);
                }
                if (com.yourname.radaraddon.client.display.AirborneScopeMarks.inertialOn(feed.missiles, t.shipId())) {
                    com.yourname.radaraddon.client.display.AirborneScopeMarks.guiIog(g, px, py, col);
                }
                if (t.shipId() == feed.primaryLockedId) {
                    int ox = cx;
                    int oy = viewMode == 1 ? (L.gy + L.gh - 1) : cy;
                    HmdSymbology.line(g, ox, oy, px, py, col);
                    if (primaryReadout) {
                        com.yourname.radaraddon.client.display.AirborneScopeMarks.guiLockReadout(g, font, px, py,
                                com.yourname.radaraddon.client.display.AirborneScopeMarks.rangeText(t.distance()),
                                String.format("VC %+d", (int) Math.round(vc)), col);
                    }
                    float th = (float) Math.toDegrees(Math.atan2(-t.vel().x, t.vel().z));
                    float rel = HmdSymbology.wrap180(th - ownHdg);
                    double rad = Math.toRadians(rel);
                    HmdSymbology.line(g, px, py + 4, px + (int) (8 * Math.sin(rad)), py + 4 + (int) (8 * Math.cos(rad)), col);
                    if (fly > 1 && stable) {
                        String reference = AirborneHudText.text(t.distance() <= fly ? "reference_in" : "reference_out");
                        reference = font.plainSubstrByWidth(reference, Math.max(0, L.gw - 4));
                        int referenceX = Math.max(L.gx + 2, Math.min(px + 8, L.gx + L.gw - font.width(reference) - 2));
                        int referenceY = stateY + labelStep;
                        HmdSymbology.text(g, font, reference, referenceX, referenceY, col);
                        if (viewMode == 1) {
                            int yMax = rangeToY(L, Math.min(fly, rangeM), rangeM);
                            g.fill(L.gx, yMax, L.gx + L.gw, yMax + 1, HmdSymbology.withAlpha(0xFF3CFF6A, alpha * 0.8f));
                            AamProfile ap = pylon == null ? null : AamProfile.of(pylon.aamKind());
                            if (ap != null && ap.pitbullRange() > 1 && ap.pitbullRange() < fly) {
                                int yPit = rangeToY(L, Math.min(ap.pitbullRange(), rangeM), rangeM);
                                g.fill(L.gx, yPit, L.gx + L.gw, yPit + 1, HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.8f));
                            }
                        }
                    }
                }
                if (hook >= 0 && hook < 8) {
                    HmdSymbology.text(g, font, String.valueOf(hook + 1), px + 6, py - 5, col);
                }
                if (AirborneContactView.selectable(t, feed))
                    L.hits.add(new HudRadarHit("TGT", px - 8, py - 8, px + 8, py + 8, t.shipId()));
            }
        }
        if (jamSnow) {
            int snow = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.4f);
            long t0 = System.currentTimeMillis();
            int gw = Math.max(1, L.gw);
            int gh = Math.max(1, L.gh);
            for (int i = 0; i < 22; i++) {
                int h = (int) (t0 / 18L + i * 131L);
                int nx = L.gx + Math.floorMod(h, gw);
                int ny = L.gy + Math.floorMod(h / 19, gh);
                HmdSymbology.fillMark(g, nx, ny, nx + 1, ny + 1, snow);
            }
            HmdSymbology.text(g, font, "JAM", L.gx + 4, L.gy + 4,
                    HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha));
        }
        if (feed != null && feed.missiles != null) {
            int foe = HmdSymbology.withAlpha(HmdSymbology.MISSILE, alpha);
            int own = HmdSymbology.withAlpha(HmdSymbology.FRIEND, alpha);
            for (AirborneMissileTrack m : feed.missiles) {
                if (m.distance() > rangeM + 50) continue;
                double dx = m.pos().x - origin.x;
                double dy = m.pos().y - origin.y;
                double dz = m.pos().z - origin.z;
                float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(dx, dz) - displayAz);
                float el = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))) - displayEl;
                if (Math.abs(az) > azHalf + 2) continue;
                if (viewMode == 0 && Math.abs(el) > elHalf + 2) continue;
                int px = azToX(L, az, azHalf);
                int py = viewMode == 1 ? rangeToY(L, m.distance(), rangeM)
                        : (viewMode == 2 ? elToY(L, el, elHalf) : elToY(L, el, elHalf));
                int col = m.friendly() ? own : foe;
                com.yourname.radaraddon.client.display.AirborneScopeMarks.guiTriangle(
                        g, px, py, m.vel().x, -m.vel().y, col);
                if (!m.guided() || m.aim() == null) continue;
                double adx = m.aim().x - origin.x;
                double ady = m.aim().y - origin.y;
                double adz = m.aim().z - origin.z;
                float aaz = Mth.clamp(HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(adx, adz) - displayAz), -azHalf, azHalf);
                float ael = Mth.clamp((float) Math.toDegrees(Math.atan2(ady, Math.hypot(adx, adz))) - displayEl, -elHalf, elHalf);
                int ax = azToX(L, aaz, azHalf);
                int ay = elToY(L, ael, elHalf);
                if (m.seekerActive()) HmdSymbology.line(g, px, py, ax, ay, col);
                else HmdSymbology.dashedLine(g, px, py, ax, ay, col);
            }
        }

        boolean selfWso = com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos != null;
        CrewLookHud.drawOnScope(g, font, L, displayAz, azHalf, elHalf, alpha, selfWso);

        // An active filter and a real budget warning remain visible in combat
        // view. Only the inactive filter description and clutter lamps collapse.
        boolean filterInfo = detailed || doppler != 0;
        boolean overloaded = radarOn && feed.budgetExhausted;
        if (filterInfo || overloaded) {
            String filter = filterInfo ? (!radarOn ? "OFF" : (doppler == 1 ? "HDN" : (doppler == 2 ? "MTI" : "PD"))) : "";
            String src = filter;
            if (detailed && radarOn && feed.lookDown) src += " LD";
            int footerWidth = Math.max(0, L.w - 8);
            if (overloaded) {
                String prefix = src.isEmpty() ? "" : src + " ";
                String warning = AirborneHudText.text("overload");
                if (font.width(prefix + warning) > footerWidth)
                    warning = AirborneHudText.text("overload_short");
                // Keep the active filter and budget warning ahead of the
                // optional look-down annotation when a narrow layout needs it.
                if (font.width(prefix + warning) > footerWidth)
                    prefix = filter.isEmpty() ? "" : filter + " ";
                src = prefix + warning;
            }
            src = font.plainSubstrByWidth(src, footerWidth);
            int srcWidth = font.width(src);
            HmdSymbology.text(g, font, src, L.x + 4, L.y + L.h - 11,
                    HmdSymbology.withAlpha(radarOn ? HmdSymbology.PHOS : HmdSymbology.AMBER, alpha));
            if (filterInfo && srcWidth > 0)
                L.hits.add(new HudRadarHit("DOP", L.x + 2, L.y + L.h - 13, L.x + 4 + srcWidth, L.y + L.h - 1, 0));
            if (detailed && srcWidth + 18 <= footerWidth) {
                int lampN = clutterBars(feed);
                int lampX = L.x + 6 + srcWidth;
                for (int i = 0; i < 4; i++) {
                    int c = i < lampN ? HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha) : HmdSymbology.withAlpha(HmdSymbology.DIM, alpha * 0.4f);
                    HmdSymbology.fillMark(g, lampX + i * 4, L.y + L.h - 9, lampX + i * 4 + 2, L.y + L.h - 4, c);
                }
            }
        }

        if (bars) {
            boolean named = chrome == 1;
            int by = L.y + L.h - 34;
            int bx = L.x + 4;
            String farLabel = AirborneDisplayRange.farLabel(hudRangeM, rangeExtent, true);
            // Keep the same click position throughout a range cycle, including 8 -> 10 -> 20 -> 40.
            int farTextWidth = font.width(AirborneDisplayRange.farLabel(
                    AirborneDisplayRange.maximum(rangeExtent), rangeExtent, true));
            int modeKeys = AirborneHudControls.modeKeyCount(L.w, farTextWidth);
            if (modeKeys == 1) {
                bx = addBtn(g, font, L, bx, by, AirborneHudControls.modeKeyWidthForCount(modeKeys, 0),
                        named ? mode.name() : "", "HDR_MODE", true, mx, my, alpha);
            } else if (modeKeys == 4) {
                AirborneRadarBlockEntity.AirborneMode[] choices = {
                        AirborneRadarBlockEntity.AirborneMode.TWS, AirborneRadarBlockEntity.AirborneMode.SCR,
                        AirborneRadarBlockEntity.AirborneMode.STT, AirborneRadarBlockEntity.AirborneMode.HMS};
                for (int i = 0; i < choices.length; i++) {
                    bx = addBtn(g, font, L, bx, by, AirborneHudControls.modeKeyWidthForCount(modeKeys, i),
                            named ? choices[i].name() : "", "MODE_" + choices[i].name(),
                            mode == choices[i], mx, my, alpha);
                }
            }
            bx = addBtn(g, font, L, bx, by, AirborneHudControls.NEAR_KEY_WIDTH, "2", "RNG2", hudRangeM == 2000, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, AirborneHudControls.NEAR_KEY_WIDTH, "4", "RNG4", hudRangeM == 4000, mx, my, alpha);
            int farWidth = AirborneHudControls.farWidth(farTextWidth);
            bx = addBtn(g, font, L, bx, by, farWidth, farLabel, "RNG8",
                    AirborneDisplayRange.farSelected(hudRangeM, rangeExtent), mx, my, alpha);
            addBtn(g, font, L, L.x + AirborneHudControls.unlockX(L.w), by, 22, named ? "ULK" : "", "ULK", false, mx, my, alpha);
            // VW-1：起落架钮（本机有可收放起落架才画；放在 ULK 左边，放不下就不画，按键 ' 照样能用）
            int gear = HudGearClient.state(radarPos);
            if (gear != com.yourname.radaraddon.vehicle.wheel.LandingGearClientIndex.NONE && L.x + L.w - 50 >= bx) {
                addBtn(g, font, L, L.x + L.w - 50, by, 22, named ? HudGearClient.label(gear) : "", "GEAR",
                        gear == com.yourname.radaraddon.vehicle.wheel.LandingGearClientIndex.DOWN, mx, my, alpha);
                if (L.x + L.w - 74 >= bx) {  // 刹车钮：亮 = 刹车中 / PRK = 停机刹车；点一下切换停机刹车
                    addBtn(g, font, L, L.x + L.w - 74, by, 22, named ? HudGearClient.brakeLabel() : "", "BRAKE",
                            HudGearClient.brakeOn(), mx, my, alpha);
                }
            }
            // AG-1：尾钩钮（本机有尾钩才画；刹车钮左边，放不下就不画，按键 - 照样能用）：亮 = 放下；TRAP = 钩住；BOLT 闪 = 没钩上
            com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity hook = HudGearClient.tailhookOf(radarPos);
            if (hook != null && L.x + L.w - 98 >= bx) {
                addBtn(g, font, L, L.x + L.w - 98, by, 22, named ? HudGearClient.tailhookLabel(hook) : "", "HOOK",
                        hook.lowered() || hook.engaged(), mx, my, alpha);
            }
            // EM-1：本机前轮在弹射器挂钩区里 / 已挂上时，按钮行上方多一行弹射器操作（右对齐）：
            // HOOK（挂钩）/ ALGN（对正、弹射杆落座中）/ LNCH（弹射）主钮 = 按键 \，V60 末速换档，UNH 脱钩
            int[] cat = HudGearClient.catapultState(radarPos);
            if (cat[0] != com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase.CAT_NONE) {
                int catY = by - 16;
                int catX = L.x + L.w - 26;
                boolean hooked = cat[0] == com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase.CAT_HOOKED
                        || cat[0] == com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase.CAT_ALIGN;
                if (hooked) {
                    addBtn(g, font, L, catX, catY, 22, named ? "UNH" : "", "CAT_UNH", false, mx, my, alpha);
                    catX -= 32;
                } else {
                    catX -= 6;
                }
                addBtn(g, font, L, catX, catY, 28, named ? "V" + cat[1] : "", "CAT_SPD", false, mx, my, alpha);
                catX -= 32;
                addBtn(g, font, L, catX, catY, 30, named ? HudGearClient.catapultLabel(cat[0]) : "", "CAT",
                        cat[0] >= com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase.CAT_HOOKED, mx, my, alpha);
            }
            by = L.y + L.h - 18;
            bx = L.x + 4;
            bx = addBtn(g, font, L, bx, by, 28, named ? "FIRE" : "", "FIRE", false, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 24, named ? "ARM" : "", "ARM", false, mx, my, alpha);
            boolean eoOn = feed != null && feed.hasLinkedLaserPod;
            bx = addBtn(g, font, L, bx, by, 20, named ? "EO" : "", "EO", eoOn, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 22, named ? "DL" : "", "DL", false, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 18, named ? "HA" : "", "HEAD_AIM",
                    feed != null && feed.scan != null && feed.scan.eoAim, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 10, "[", "SCN_L", false, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 10, "]", "SCN_R", false, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 10, "^", "SCN_U", false, mx, my, alpha);
            bx = addBtn(g, font, L, bx, by, 10, "v", "SCN_D", false, mx, my, alpha);
            String rejLab = com.yourname.radaraddon.client.HeadTrackRenderer.rejLabel();
            boolean rejOn = com.yourname.radaraddon.client.HeadTrackRenderer.rejLevel != 0;
            bx = addBtn(g, font, L, bx, by, Math.max(28, (named ? rejLab.length() : 0) * 6 + 8), named ? rejLab : "", "REJ", rejOn, mx, my, alpha);
            addBtn(g, font, L, bx, by, 22, "CTL", "CTL", false, mx, my, alpha);
        } else if (showButtons) {
            addBtn(g, font, L, L.x + L.w - 28, L.y + L.h - 16, 22, "CTL", "CTL", false, mx, my, alpha);
        }
        if (dragScan && mx >= L.gx && mx < L.gx + L.gw && my >= L.gy && my < L.gy + L.gh) {
            int cross = HmdSymbology.withAlpha(HmdSymbology.WHITE, alpha);
            HmdSymbology.hLine(g, mx - 6, mx + 6, my, cross);
            HmdSymbology.vLine(g, mx, my - 6, my + 6, cross);
        }
        if (showButtons || isResizing()
                || com.yourname.radaraddon.client.screen.HudScaleScreen.isOpen(mc)) {
            drawResizeGrips(g, L, mx, my, alpha);
        }
        if (bars) {
            for (HudRadarHit hit : L.hits) {
                if (!hit.contains(mx, my)) continue;
                String tip = "RNG8".equals(hit.id()) ? AirborneDisplayRange.farTooltip(rangeExtent)
                        : "HDR_MODE".equals(hit.id())
                        ? "点击循环雷达模式：TWS / SCR / STT / HMS" : null;
                if (tip == null) continue;
                g.renderTooltip(font, font.split(Component.literal(tip), Math.max(80, Math.min(260, sw - 12))), mx, my);
                break;
            }
        }
    }

    private static String compactHardwareStatus(SensorFeedCache.AirborneFeed feed) {
        if (feed == null) return AirborneHudText.text("no_signal");
        if (!feed.fromRadar && AirborneContactView.profileId(feed) == 0)
            return AirborneHudText.text(feed.powered ? "wso_data" : "wso_off");
        if (!feed.powered) return AirborneHudText.text("radar_off");
        if (feed.scan == null || !feed.scan.rfReady)
            return AirborneHudText.text(feed.mode == AirborneRadarBlockEntity.AirborneMode.HMS ? "hms_no_rf" : "no_antenna");
        return HudTargetFilter.domainLabel() + " / " + HudTargetFilter.sizeLabel();
    }

    private static void drawResizeGrips(GuiGraphics g, HudRadarLayout L, int mx, int my, float alpha) {
        int hover = hitCorner(mx, my);
        int[][] pts = {
                {L.x, L.y},
                {L.x + L.w - CORNER, L.y},
                {L.x, L.y + L.h - CORNER},
                {L.x + L.w - CORNER, L.y + L.h - CORNER}
        };
        for (int i = 0; i < 4; i++) {
            boolean on = i == hover || i == dragCorner;
            int col = HmdSymbology.withAlpha(on ? HmdSymbology.WHITE : HmdSymbology.PHOS, alpha * (on ? 1f : 0.75f));
            int x0 = pts[i][0];
            int y0 = pts[i][1];
            g.fill(x0, y0, x0 + CORNER, y0 + CORNER, on ? 0xAA3CFF6A : 0x44020810);
            HmdSymbology.hLine(g, x0, x0 + CORNER - 1, y0, col);
            HmdSymbology.hLine(g, x0, x0 + CORNER - 1, y0 + CORNER - 1, col);
            HmdSymbology.vLine(g, x0, y0, y0 + CORNER - 1, col);
            HmdSymbology.vLine(g, x0 + CORNER - 1, y0, y0 + CORNER - 1, col);
        }
    }

    public static boolean click(Minecraft mc, BlockPos radarPos, int mx, int my, int button) {
        HudRadarLayout L = last;
        if (L == null || radarPos == null) return false;
        if (hitCorner(mx, my) >= 0) return true;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        for (int i = L.hits.size() - 1; i >= 0; i--) {
            HudRadarHit h = L.hits.get(i);
            if (!h.contains(mx, my)) continue;
            if ("FILTER_DOMAIN".equals(h.id()) || "FILTER_SIZE".equals(h.id())) {
                if ("FILTER_DOMAIN".equals(h.id())) HudTargetFilter.cycleDomain(); else HudTargetFilter.cycleSize();
                if (!inFeed(feed, selectedShipId)) selectedShipId = 0L;
                cueIds.removeIf(id -> !inFeed(feed, id));
                return true;
            }
            if ("RESET_SEARCH".equals(h.id())) {
                resetSearch(radarPos);
                return true;
            }
            if (h.id().startsWith("MODE_")) {
                String mode = h.id().substring(5);
                float ang = feed != null ? feed.scrScanAngle : 0f;
                float el = feed != null ? feed.scrScanEl : 0f;
                if (feed != null) {
                    feed.mode = AirborneRadarBlockEntity.AirborneMode.parse(mode);
                }
                RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, mode, ang, el, true));
                return true;
            }
            if (h.id().startsWith("RNG")) {
                int meters = switch (h.id()) {
                    case "RNG2" -> 2000;
                    case "RNG4" -> 4000;
                    default -> AirborneDisplayRange.cycleFar(feed != null ? feed.displayRange : hudRangeM,
                            AirborneContactView.rangeExtent(feed));
                };
                setRange(radarPos, meters);
                return true;
            }
            if ("ULK".equals(h.id())) {
                selectedShipId = 0;
                RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(radarPos, 0L, true));
                return true;
            }
            if ("FIRE".equals(h.id())) {
                fireSelected(radarPos);
                return true;
            }
            if ("ARM".equals(h.id())) {
                markArm(radarPos);
                return true;
            }
            if ("EO".equals(h.id())) {
                enterEo(radarPos);
                return true;
            }
            if ("DL".equals(h.id())) {
                autoDatalink(radarPos);
                return true;
            }
            if ("SCN_L".equals(h.id())) {
                slewScan(radarPos, -10f);
                return true;
            }
            if ("SCN_R".equals(h.id())) {
                slewScan(radarPos, 10f);
                return true;
            }
            if ("SCN_U".equals(h.id())) {
                slewScanEl(radarPos, 5f);
                return true;
            }
            if ("SCN_D".equals(h.id())) {
                slewScanEl(radarPos, -5f);
                return true;
            }
            if ("VOL_AZ".equals(h.id())) {
                cycleVolume(radarPos, true);
                return true;
            }
            if ("VOL_EL".equals(h.id())) {
                cycleVolume(radarPos, false);
                return true;
            }
            if ("GEAR".equals(h.id())) {
                HudGearClient.toggle(radarPos);
                return true;
            }
            if ("BRAKE".equals(h.id())) {
                HudGearClient.togglePark(radarPos);
                return true;
            }
            if ("CAT".equals(h.id())) {
                HudGearClient.catapult(radarPos);
                return true;
            }
            if ("HOOK".equals(h.id())) {
                HudGearClient.tailhook(radarPos);
                return true;
            }
            if ("CAT_SPD".equals(h.id())) {
                HudGearClient.catapultSpeed(radarPos);
                return true;
            }
            if ("CAT_UNH".equals(h.id())) {
                HudGearClient.catapultUnhook(radarPos);
                return true;
            }
            if ("HEAD_AIM".equals(h.id())) {
                EoHeadAimClient.toggle(mc, radarPos);
                return true;
            }
            if ("REJ".equals(h.id())) {
                com.yourname.radaraddon.client.HeadTrackRenderer.cycleRej();
                return true;
            }
            if ("HDR_MODE".equals(h.id())) {
                cycleMode(radarPos);
                return true;
            }
            if ("SLEW".equals(h.id())) {
                toggleScanAuto(radarPos);
                return true;
            }
            if ("HDR_RNG".equals(h.id())) {
                cycleRange(radarPos);
                return true;
            }
            if ("VIEW".equals(h.id())) {
                viewMode = (viewMode + 1) % 3;
                return true;
            }
            if ("DOP".equals(h.id())) {
                doppler = (doppler + 1) % 3;
                return true;
            }
            if ("CTL".equals(h.id())) {
                chrome = (chrome + 1) % 3;
                return true;
            }
            if ("TGT".equals(h.id()) && h.shipId() != 0) {
                if (!inFeed(feed, h.shipId())) return true; // A filter may have changed since this hit was painted.
                boolean friend = false;
                if (feed != null) {
                    for (var t : feed.targets) {
                        if (t.shipId() == h.shipId() && t.iffFriend()) friend = true;
                    }
                }
                selectedShipId = h.shipId();
                if (friend) return true;
                if (com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos != null
                        && com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos.equals(radarPos)) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new CrewHandoffPacket(radarPos, CrewHandoffPacket.CUE, h.shipId()));
                    return true;
                }
                RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(radarPos, h.shipId(), true));
                return true;
            }
        }
        if (mx >= L.gx && mx < L.gx + L.gw && my >= L.gy && my < L.gy + L.gh) {
            if (com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos != null
                    && com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos.equals(radarPos)) {
                return true;
            }
            dragScan = true;
            dragPos = radarPos;
            dragStartX = mx;
            dragStartY = my;
            dragBaseAz = AirbornePpiGeom.scanAzCenter(feed, AirbornePpiGeom.ownHeadingDeg(mc.level, radarPos));
            dragBaseEl = feed != null ? feed.scrScanEl : 0f;
            if (feed != null && feed.scan != null && Float.isFinite(feed.scan.userElWorld))
                dragBaseEl += AirbornePpiGeom.scanElCenter(feed) - feed.scan.userElWorld;
            dragAzHalf = AirbornePpiGeom.scanAzHalf(feed);
            dragElHalf = AirbornePpiGeom.scanElHalf(feed);
            return true;
        }
        return mx >= L.x && mx < L.x + L.w && my >= L.y && my < L.y + L.h;
    }

    public static boolean isDraggingScan() {
        return dragScan;
    }

    public static void endDragScan() {
        dragScan = false;
        dragPos = null;
        dragSentAz = 999f;
        dragSentEl = 999f;
    }

    public static void dragScan(Minecraft mc, int mx, int my) {
        if (!dragScan || dragPos == null || last == null || mc == null) return;
        if (Math.abs(mx - dragStartX) < 4 && Math.abs(my - dragStartY) < 4) return;
        HudRadarLayout L = last;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(dragPos);
        float az = xToAz(L, mx, dragAzHalf);
        float el = viewMode == 0
                ? Mth.clamp(dragBaseEl + yToEl(L, my, dragElHalf), -25f, 25f)
                : (feed != null ? feed.scrScanEl : 0f);
        float world = HmdSymbology.wrap360(dragBaseAz + az);
        long now = System.currentTimeMillis();
        boolean azMoved = Math.abs(HmdSymbology.wrap180(world - dragSentAz)) >= 1.5f;
        boolean elMoved = Math.abs(el - dragSentEl) >= 1f;
        if (!azMoved && !elMoved && now - dragSentMs < 80L) return;
        dragSentAz = world;
        dragSentEl = el;
        dragSentMs = now;
        slewTo(dragPos, world, el, false);
    }

    public static void slewScan(BlockPos radarPos, float deltaDeg) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        float cur = feed != null ? feed.scrScanAngle : 0f;
        slewTo(radarPos, HmdSymbology.wrap360(cur + deltaDeg), feed != null ? feed.scrScanEl : 0f, false);
    }

    /** AR-1：扫描空域中心俯仰（相对天线法向/机头，±25°）。 */
    public static void slewScanEl(BlockPos radarPos, float deltaDeg) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        float cur = feed != null ? feed.scrScanEl : 0f;
        float az = feed != null ? feed.scrScanAngle : 0f;
        slewTo(radarPos, az, AirborneScanRaster.clampCenterEl(cur + deltaDeg), false);
    }

    /** AR-1：循环方位宽度（azimuth=true）或俯仰高度。 */
    public static void cycleVolume(BlockPos radarPos, boolean azimuth) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        float az = feed != null && feed.scan != null ? feed.scan.userAzHalf : AirborneScanRaster.DEFAULT_AZ_HALF;
        float el = feed != null && feed.scan != null ? feed.scan.userElHalf : AirborneScanRaster.DEFAULT_EL_HALF;
        AirborneRadarProfile profile = AirborneRadarProfile.fromId(feed != null && feed.scan != null ? feed.scan.profileId : 0);
        if (azimuth) az = AirborneContactStyle.cycleWithinProfile(az, AirborneScanRaster.stepAzHalf(az, 0),
                AirborneScanRaster.AZ_HALF_MIN, profile.maxAzHalf);
        else el = AirborneContactStyle.cycleWithinProfile(el, AirborneScanRaster.stepElHalf(el, 0),
                AirborneScanRaster.EL_HALF_MIN, profile.maxElHalf);
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, "VOL", az, el, true));
    }

    /**
     * AR-1：扫描框（方位×俯仰空域）+ 当前波束。客户端用同一份光栅表按本地游戏 tick 画，不必每 tick 收包。
     * C 显示（方位×俯仰）画整框和波束格；B / V 显示只有方位，画两条边线和扫描线。
     */
    private static void drawRaster(GuiGraphics g, Font font, Minecraft mc, HudRadarLayout L,
                                   SensorFeedCache.AirborneFeed feed, float centerAz, float centerEl, int azHalf, int elHalf,
                                   float alpha, boolean detailed) {
        var w = feed.scan;
        float cAz = HmdSymbology.wrap180(w.volAzWorld - centerAz);
        // Use the same fit-specific dwell and interleaved search clock as the server.
        double tick = (mc.level != null ? mc.level.getGameTime() : 0L) + mc.getFrameTime();
        float[] beam = AirborneBeam.sample(w, tick);
        int bars = AirborneScanRaster.bars(w.volElHalf);
        int boxCol = HmdSymbology.withAlpha(w.following ? HmdSymbology.CUE : HmdSymbology.AMBER, alpha * 0.7f);
        int beamCol = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.85f);
        int x0 = azToX(L, cAz - w.volAzHalf, azHalf);
        int x1 = azToX(L, cAz + w.volAzHalf, azHalf);
        int bx = azToX(L, cAz + beam[0], azHalf);
        if (viewMode == 0) {
            int y0 = elToY(L, w.volElWorld - centerEl + w.volElHalf, elHalf);
            int y1 = elToY(L, w.volElWorld - centerEl - w.volElHalf, elHalf);
            dashedH(g, x0, x1, y0, boxCol);
            dashedH(g, x0, x1, y1, boxCol);
            dashedV(g, x0, y0, y1, boxCol);
            dashedV(g, x1, y0, y1, boxCol);
            float barHalf = AirborneScanRaster.clampElHalf(w.volElHalf) / bars;
            int by0 = elToY(L, w.volElWorld - centerEl + beam[1] + barHalf, elHalf);
            int by1 = elToY(L, w.volElWorld - centerEl + beam[1] - barHalf, elHalf);
            HmdSymbology.fillMark(g, bx - 1, Math.min(by0, by1), bx + 2, Math.max(by0, by1) + 1, beamCol);
        } else {
            dashedV(g, x0, L.gy, L.gy + L.gh - 1, boxCol);
            dashedV(g, x1, L.gy, L.gy + L.gh - 1, boxCol);
            HmdSymbology.fillMark(g, bx, L.gy, bx + 1, L.gy + L.gh, beamCol);
        }
        if (!detailed) return;
        String vol = String.format("AZ±%.0f", w.userAzHalf);
        String vel = String.format("EL±%.0f", w.userElHalf);
        String bar = String.format("B%d/%d%s", (int) beam[2] + 1, bars, w.following ? " TRK" : "");
        int muted = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.6f);
        int tx = L.gx + 2;
        int ty = L.gy + 2;
        HmdSymbology.text(g, font, vol, tx, ty, muted);
        L.hits.add(new HudRadarHit("VOL_AZ", tx - 1, ty - 1, tx + font.width(vol) + 1, ty + 9, 0));
        int ex = tx + font.width(vol) + 4;
        HmdSymbology.text(g, font, vel, ex, ty, muted);
        L.hits.add(new HudRadarHit("VOL_EL", ex - 1, ty - 1, ex + font.width(vel) + 1, ty + 9, 0));
        HmdSymbology.text(g, font, bar, ex + font.width(vel) + 4, ty, muted);
    }

    private static void toggleScanAuto(BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        boolean next = feed == null || !feed.scanAuto;
        if (feed != null) feed.scanAuto = next;
        float az = feed != null ? feed.scrScanAngle : 0f;
        float el = feed != null ? feed.scrScanEl : 0f;
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(
                radarPos, next ? "SCAN_AUTO" : "SCAN_MAN", az, el, true));
    }

    public static void slewTo(BlockPos radarPos, float worldHdg, boolean forceScr) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        slewTo(radarPos, worldHdg, feed != null ? feed.scrScanEl : 0f, forceScr);
    }

    public static void slewTo(BlockPos radarPos, float worldHdg, float scanEl, boolean forceScr) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        String mode;
        if (forceScr) {
            mode = "SCR";
            if (feed != null) feed.mode = AirborneRadarBlockEntity.AirborneMode.SCR;
        } else {
            mode = feed != null ? feed.mode.name() : "TWS";
        }
        if (feed != null) {
            feed.scrScanAngle = worldHdg;
            feed.scrScanEl = scanEl;
        }
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, mode, worldHdg, scanEl, true));
    }

    public static boolean lockSelected(BlockPos radarPos) {
        return cueOrLock(Minecraft.getInstance(), radarPos);
    }

    /**
     * TWS：自动 3 黄，准星对准黄框 F 上锁（一绿钉死）。<br>
     * SCR：F 进表（一黄）再 F 上锁（一绿）；换目标对准新回波再按两次 F。<br>
     * STT：自动 1 黄，F 上锁。绿框直到 ULK / 再 F 脱锁。<br>
     * HMS：不走雷达探测，500 格内目标进准星四角框即可 F 上锁，无黄框。
     */
    public static boolean cueOrLock(Minecraft mc, BlockPos radarPos) {
        if (mc == null || mc.player == null || radarPos == null) return false;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed == null) return false;
        AirborneRadarBlockEntity.AirborneMode mode = feed.mode;
        long locked = lockedId(feed);
        if (mode == AirborneRadarBlockEntity.AirborneMode.HMS) {
            int sw = mc.getWindow().getGuiScaledWidth();
            int sh = mc.getWindow().getGuiScaledHeight();
            long aim = AirborneHmdHud.pickHmsShip(mc, radarPos, sw / 2, sh / 2, AirborneHmdHud.hmsGateHalf());
            if (aim == 0) {
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§7HMS：方框内没有可锁定目标"), true);
                return false;
            }
            RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(radarPos, aim, false,
                    LockAirborneTargetPacket.SOURCE_HMS_SCAN));
            return true;
        }
        boolean scr = mode == AirborneRadarBlockEntity.AirborneMode.SCR;
        long aim = AirborneHmdHud.pickTdBox(mc, feed, !scr);
        if (aim == 0 && scr) aim = AirborneHmdHud.pickTdBox(mc, feed, false);
        if (aim == 0) {
            Vec3 cam = com.yourname.radaraddon.client.ControlCraftCameraCompat.eyePos(mc);
            Vec3 look = com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
            aim = pickAimed(mc, feed, cam, look, AIM_COS, !scr);
            if (aim == 0 && scr) aim = pickAimed(mc, feed, cam, look, AIM_COS, false);
        }
        if (aim == 0) {
            // Fallbacks only for a ship the radar still shows (user 10-21: a stale selection re-locked at any range).
            long sel = selectedShipId;
            if (sel != 0 && inFeed(feed, sel) && !feedFriend(feed, sel)) return sendLock(radarPos, sel);
            if (cueIds.size() == 1) {
                long only = cueIds.get(0);
                if (only != 0 && inFeed(feed, only) && !feedFriend(feed, only)) return sendLock(radarPos, only);
            }
            return false;
        }

        if (aim == locked) {
            return sendLock(radarPos, aim);
        }
        if (isCue(aim) || (feed.candidates != null && feed.candidates.contains(aim)) || !scr) {
            selectedShipId = aim;
            if (!isCue(aim) && !scr) {
                if (cueIds.size() >= twsCueMax(feed)) cueIds.remove(0);
                if (!cueIds.contains(aim)) cueIds.add(aim);
            }
            return sendLock(radarPos, aim);
        }
        if (scr) {
            cueIds.clear();
            cueIds.add(aim);
            selectedShipId = aim;
            RadarAddonNetwork.INSTANCE.sendToServer(new SetHudCuesPacket(radarPos, List.copyOf(cueIds)));
            lastSentCues.clear();
            lastSentCues.addAll(cueIds);
            return true;
        }
        return false;
    }

    private static boolean sendLock(BlockPos radarPos, long aim) {
        if (aim == 0) return false;
        long now = System.currentTimeMillis();
        if (aim == lastLockSentId && now - lastLockSentMs < 280L) {
            return true;
        }
        lastLockSentId = aim;
        lastLockSentMs = now;
        RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(radarPos, aim, true));
        return true;
    }

    public static void tickCues(Minecraft mc, BlockPos radarPos) {
        tickCues(mc, radarPos, true);
    }

    public static void tickCues(Minecraft mc, BlockPos radarPos, boolean sync) {
        if (mc == null || mc.player == null || radarPos == null) return;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed == null) return;
        AirborneRadarBlockEntity.AirborneMode mode = feed.mode;
        if (mode == AirborneRadarBlockEntity.AirborneMode.HMS) {
            cueIds.clear();
            return;
        }
        if (mode == AirborneRadarBlockEntity.AirborneMode.SCR) {
            cueIds.clear();
            if (feed.candidates != null) {
                for (long id : feed.candidates) {
                    if (id != 0 && id != lockedId(feed) && inFeed(feed, id) && !cueIds.contains(id)) cueIds.add(id);
                }
            }
            return;
        }
        int max = mode == AirborneRadarBlockEntity.AirborneMode.STT ? 1 : twsCueMax(feed);
        Vec3 cam = com.yourname.radaraddon.client.ControlCraftCameraCompat.eyePos(mc);
        Vec3 look = com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
        final Vec3 camPos = cam;
        final Vec3 lookDir = look;
        long locked = lockedId(feed);
        List<AirborneRadarTarget> eligible = new ArrayList<>();
        if (feed.targets != null) {
            for (AirborneRadarTarget t : feed.targets) {
                if (t.iffFriend() || t.shipId() == 0 || t.shipId() == locked || (!HudTargetFilter.matches(t) || !AirborneContactView.selectable(t, feed))) continue;
                eligible.add(t);
            }
        }
        boolean lone = eligible.size() == 1;
        List<AirborneRadarTarget> ranked = new ArrayList<>();
        for (AirborneRadarTarget t : eligible) {
            double dot = lookDot(mc, t, feed, camPos, lookDir);
            boolean held = cueIds.contains(t.shipId());
            float need = lone ? 0.0f : (held ? VIEW_KEEP_COS : VIEW_ENTER_COS);
            if (dot < need) continue;
            ranked.add(t);
        }
        ranked.sort(Comparator
                .comparingDouble((AirborneRadarTarget t) -> -lookDot(mc, t, feed, camPos, lookDir))
                .thenComparingDouble(AirborneRadarTarget::distance));
        List<Long> next = new ArrayList<>();
        for (long id : cueIds) {
            if (next.size() >= max) break;
            for (AirborneRadarTarget t : ranked) {
                if (t.shipId() == id) {
                    next.add(id);
                    break;
                }
            }
        }
        for (AirborneRadarTarget t : ranked) {
            if (next.size() >= max) break;
            if (!next.contains(t.shipId())) next.add(t.shipId());
        }
        cueIds.clear();
        cueIds.addAll(next);
        long wso = com.yourname.radaraddon.client.CrewBusClient.fresh()
                ? com.yourname.radaraddon.client.CrewBusClient.wsoCue : 0L;
        long priorityCue = wso != 0L && wso != locked && inFeed(feed, wso) ? wso : 0L;
        AirborneContactStyle.prioritizeCue(cueIds, priorityCue, max);
        if (selectedShipId != 0 && selectedShipId != locked && !inFeed(feed, selectedShipId)) selectedShipId = 0;
        if (!sync) return;
        if (cueSyncCooldown > 0) {
            cueSyncCooldown--;
            return;
        }
        if (cueIds.equals(lastSentCues)) return;
        cueSyncCooldown = 4;
        lastSentCues.clear();
        lastSentCues.addAll(cueIds);
        RadarAddonNetwork.INSTANCE.sendToServer(new SetHudCuesPacket(radarPos, List.copyOf(cueIds)));
    }

    /** The hardware profile owns the cue limit independently of the PPI mounting/layout flag. */
    private static int twsCueMax(SensorFeedCache.AirborneFeed feed) {
        return AirborneRadarProfile.fromId(feed != null && feed.scan != null ? feed.scan.profileId : 0).candidates;
    }

    private static double lookDot(Minecraft mc, AirborneRadarTarget t, SensorFeedCache.AirborneFeed feed, Vec3 cam, Vec3 look) {
        Vec3 pin = AirborneHmdHud.radarPin(mc, t, feed);
        if (pin == null) return -1.0;
        Vec3 d = pin.subtract(cam);
        double len = d.length();
        if (len < 1e-6) return -1.0;
        return d.scale(1.0 / len).dot(look);
    }

    private static long lockedId(SensorFeedCache.AirborneFeed feed) {
        if (feed.primaryLockedId != 0) return feed.primaryLockedId;
        if (feed.lockedShipIds != null && !feed.lockedShipIds.isEmpty()) return feed.lockedShipIds.get(0);
        return 0;
    }

    private static long pickAimed(Minecraft mc, SensorFeedCache.AirborneFeed feed, Vec3 cam, Vec3 look,
                                  float minCos, boolean cuesOnly) {
        long best = 0;
        double bestAng = minCos;
        double bestDist = Double.MAX_VALUE;
        if (feed.targets == null) return 0;
        long locked = lockedId(feed);
        for (AirborneRadarTarget t : feed.targets) {
            if (t.iffFriend() || t.shipId() == 0) continue;
            if (cuesOnly && t.shipId() != locked && !isCue(t.shipId())) continue;
            if (!HudTargetFilter.matches(t) || !AirborneContactView.selectable(t, feed)) continue;
            Vec3 pin = AirborneHmdHud.radarPin(mc, t, feed);
            if (pin == null) continue;
            Vec3 d = pin.subtract(cam);
            double len = d.length();
            if (len < 1e-3) continue;
            double dot = d.scale(1.0 / len).dot(look);
            if (dot < minCos) continue;
            if (dot > bestAng || (Math.abs(dot - bestAng) < 1e-4 && t.distance() < bestDist)) {
                bestAng = dot;
                bestDist = t.distance();
                best = t.shipId();
            }
        }
        return best;
    }

    public static boolean selectedStoreIsRocket(BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = pylonFeed(radarPos);
        if (feed == null || feed.pylons == null || feed.pylons.isEmpty()) return false;
        int i = HudStoresBar.indexIn(feed.pylons);
        if (i >= 0 && i < feed.pylons.size()) {
            AirbornePylonSnap p = feed.pylons.get(i);
            if (p != null && LaserPodRackScan.isRocketKind(p.kind())) return true;
        }
        return false;
    }

    public static boolean selectedStoreIsAam(BlockPos radarPos) {
        AirbornePylonSnap p = selectedAam(radarPos);
        return p != null && p.loaded();
    }

    public static boolean selectedStoreIsOrdinance(BlockPos radarPos) {
        AirbornePylonSnap p = selectedPylon(radarPos);
        return p != null && p.loaded() && LaserPodRackScan.isOrdinanceKind(p.kind());
    }

    @Nullable
    public static AirbornePylonSnap selectedAam(BlockPos radarPos) {
        AirbornePylonSnap p = selectedPylon(radarPos);
        if (p != null && p.aamFamily()) return p;
        return null;
    }

    @Nullable
    public static AirbornePylonSnap firstLoadedAam(BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = pylonFeed(radarPos);
        if (feed == null || feed.pylons == null) return null;
        for (AirbornePylonSnap p : feed.pylons) {
            if (p != null && p.loaded() && p.aamFamily()) return p;
        }
        return null;
    }

    @Nullable
    public static AirbornePylonSnap selectedPylon(BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = pylonFeed(radarPos);
        if (feed == null || feed.pylons == null || feed.pylons.isEmpty()) return null;
        int i = HudStoresBar.indexIn(feed.pylons);
        if (i >= 0 && i < feed.pylons.size()) {
            AirbornePylonSnap p = feed.pylons.get(i);
            if (p != null) return p;
        }
        return null;
    }

    @Nullable
    static SensorFeedCache.AirborneFeed pylonFeed(BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed != null && feed.pylons != null && !feed.pylons.isEmpty()) return feed;
        BlockPos crewR = com.yourname.radaraddon.client.CrewBusClient.radarPos;
        BlockPos crewF = com.yourname.radaraddon.client.CrewBusClient.fcrPos;
        // The crew snapshot can still belong to the seat we just left.
        if (!SensorFeedCache.sameAirframe(radarPos, crewR) && !SensorFeedCache.sameAirframe(radarPos, crewF)) {
            return feed;
        }
        if (crewR != null) {
            SensorFeedCache.AirborneFeed alt = SensorFeedCache.getAirborne(crewR);
            if (alt != null && alt.pylons != null && !alt.pylons.isEmpty()) return alt;
        }
        if (crewF != null) {
            SensorFeedCache.AirborneFeed alt = SensorFeedCache.getAirborne(crewF);
            if (alt != null && alt.pylons != null && !alt.pylons.isEmpty()) return alt;
        }
        return feed;
    }

    public static void fireSelected(BlockPos radarPos) {
        long now = System.currentTimeMillis();
        long gap = selectedStoreIsRocket(radarPos) ? ROCKET_GAP_MS : FIRE_GAP_MS;
        if (now - lastFireMs < gap) return;
        net.minecraft.core.BlockPos missionRack = com.yourname.radaraddon.client.AirborneMissionClient.nextDropRack();
        AirbornePylonSnap selected = selectedPylon(radarPos);
        if (!HudStoresBar.hasRailSelection() && (selected == null || selected.rail == 0) && missionRack != null && !selectedStoreIsRocket(radarPos) && !selectedStoreIsOrdinance(radarPos)) {
            lastFireMs = now;
            sendRackRequest(new AirborneRackFirePacket(radarPos, missionRack, AamWarmupClient.fireShipId()), now);
            return;
        }
        SensorFeedCache.AirborneFeed feed = pylonFeed(radarPos);
        Minecraft mc = Minecraft.getInstance();
        if (feed == null || feed.pylons == null || feed.pylons.isEmpty()) {
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("§c没有可用挂架"), true);
            }
            return;
        }
        boolean wantRocket = selectedStoreIsRocket(radarPos);
        int i = firePylonIndex(feed, wantRocket);
        if (i >= 0 && i != HudStoresBar.selectedIndex()) HudStoresBar.select(i);
        if (i < 0) {
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("§c挂架已空"), true);
            }
            return;
        }
        AirbornePylonSnap p = feed.pylons.get(i);
        if (p == null || p.pos() == null || !p.loaded()) return;
        if (LaserPodRackScan.isDecoyKind(p.kind())) {
            dumpDecoys(radarPos);
            return;
        }
        if (LaserPodRackScan.isRocketKind(p.kind())) {
            p = pickRocketRipple(feed, p.kind());
            if (p == null || p.pos() == null || !p.loaded()) {
                if (mc.player != null) {
                    mc.player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§c挂架已空"), true);
                }
                return;
            }
        }
        lastFireMs = now;
        long seeker = p.aamFamily() ? AamWarmupClient.fireShipId() : 0L;
        if (seeker == 0L && LaserPodRackScan.isOrdinanceKind(p.kind())) {
            seeker = com.yourname.radaraddon.client.HeadTrackRenderer.cachedPrimaryLockedId;
        }
        sendRackRequest(new AirborneRackFirePacket(radarPos, p.pos(), seeker, p.rail, p.kind()), now);
    }

    private static void sendRackRequest(AirborneRackFirePacket request, long now) {
        RadarAddonNetwork.INSTANCE.sendToServer(request);
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer() || mc.player == null || mc.getConnection() == null
                || now - lastFireFeedbackMs < 750L) return;
        var playerInfo = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (playerInfo != null && playerInfo.getLatency() >= 100) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("hud.radaraddon.rack_request_sent"), true);
            lastFireFeedbackMs = now;
        }
    }

    /**
     * The pylon the fire key takes now: the selected one if loaded, else the first loaded one (rockets only when a rocket is
     * selected); -1 when none. No side effects; {@link #fireSelected} and the CCIP (CcipHud) both use it.
     */
    static int firePylonIndex(SensorFeedCache.AirborneFeed feed, boolean wantRocket) {
        if (feed == null || feed.pylons == null) return -1;
        int i = HudStoresBar.indexIn(feed.pylons);
        if (i >= 0 && i < feed.pylons.size() && feed.pylons.get(i) != null && feed.pylons.get(i).loaded()) return i;
        if (HudStoresBar.hasRailSelection() || (i >= 0 && i < feed.pylons.size() && feed.pylons.get(i) != null && feed.pylons.get(i).rail != 0)) return -1;
        for (int k = 0; k < feed.pylons.size(); k++) {
            AirbornePylonSnap cand = feed.pylons.get(k);
            if (cand == null || !cand.loaded() || cand.pos() == null) continue;
            if (wantRocket && !LaserPodRackScan.isRocketKind(cand.kind())) continue;
            return k;
        }
        return -1;
    }

    /** Preview exactly the pylon fireSelected will use, without advancing the ripple or changing selection. */
    @Nullable
    static AirbornePylonSnap ccipPylon(BlockPos radarPos) {
        var feed = pylonFeed(radarPos);
        int i = firePylonIndex(feed, selectedStoreIsRocket(radarPos));
        if (i < 0) return null;
        var p = feed.pylons.get(i);
        if (p == null || !p.loaded() || p.pos() == null) return null;
        if (!LaserPodRackScan.isRocketKind(p.kind())) return p;
        int next = rippleIndex(feed, p.kind());
        return next < 0 ? null : feed.pylons.get(next);
    }

    @Nullable
    static BlockPos ccipRack(BlockPos radarPos, @Nullable AirbornePylonSnap p) {
        if (selectedStoreIsOrdinance(radarPos)) return null;
        var selected = selectedPylon(radarPos);
        if (!HudStoresBar.hasRailSelection() && (selected == null || selected.rail == 0)
                && !selectedStoreIsRocket(radarPos)) {
            BlockPos mission = com.yourname.radaraddon.client.AirborneMissionClient.nextDropRack();
            if (mission != null) return mission;
        }
        return p != null && (LaserPodRackScan.isRocketKind(p.kind())
                || com.yourname.radaraddon.bombsight.NordenRackGeometry.freeFall(p.kind())) ? p.pos() : null;
    }

    private static boolean rippleCandidate(AirbornePylonSnap p, byte kind, boolean any) {
        return p != null && p.pos() != null && p.loaded()
                && (any ? LaserPodRackScan.isRocketKind(p.kind()) : p.kind() == kind);
    }

    private static int rippleIndex(SensorFeedCache.AirborneFeed feed, byte kind) {
        for (int pass = 0; pass < 2; pass++) {
            int count = 0;
            for (var p : feed.pylons) if (rippleCandidate(p, kind, pass != 0)) count++;
            if (count == 0) continue;
            int n = Math.floorMod(rocketRipple, count);
            for (int i = 0; i < feed.pylons.size(); i++)
                if (rippleCandidate(feed.pylons.get(i), kind, pass != 0) && n-- == 0) return i;
        }
        return -1;
    }

    private static AirbornePylonSnap pickRocketRipple(SensorFeedCache.AirborneFeed feed, byte kind) {
        int pick = rippleIndex(feed, kind);
        if (pick < 0) return null;
        rocketRipple++;
        HudStoresBar.select(pick);
        return feed.pylons.get(pick);
    }

    /** 喷洒本舰全部有弹热诱弹发射器，不必切 STORES。 */
    public static void dumpDecoys(BlockPos radarPos) {
        long now = System.currentTimeMillis();
        if (now - lastDecoyMs < 500L) return;
        Minecraft mc = Minecraft.getInstance();
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed == null || feed.pylons == null || feed.pylons.isEmpty()) {
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("§c没有热诱弹发射器"), true);
            }
            return;
        }
        int sent = 0;
        for (AirbornePylonSnap cand : feed.pylons) {
            if (cand == null || cand.pos() == null || !cand.loaded()) continue;
            if (!LaserPodRackScan.isDecoyKind(cand.kind())) continue;
            RadarAddonNetwork.INSTANCE.sendToServer(new AirborneRackFirePacket(radarPos, cand.pos(), 0L));
            sent++;
        }
        if (sent <= 0) {
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("§c热诱弹已空"), true);
            }
            return;
        }
        lastDecoyMs = now;
    }

    public static void markArm(BlockPos radarPos) {
        RadarAddonNetwork.INSTANCE.sendToServer(new AirborneMarkSourcePacket(radarPos));
    }

    public static void enterEo(BlockPos radarPos) {
        if (radarPos == null) return;
        com.yourname.radaraddon.client.LaserPodClientController.armEnterFromGui();
        RadarAddonNetwork.INSTANCE.sendToServer(
                new com.yourname.radaraddon.network.RequestEnterLaserPodPacket(radarPos));
    }

    public static void autoDatalink(BlockPos radarPos) {
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneChannelPacket(radarPos, "__AUTO__"));
    }

    public static void cycleMode(BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        AirborneRadarBlockEntity.AirborneMode cur = feed != null ? feed.mode : AirborneRadarBlockEntity.AirborneMode.TWS;
        AirborneRadarBlockEntity.AirborneMode next = cur.next();
        float ang = feed != null ? feed.scrScanAngle : 0f;
        float el = feed != null ? feed.scrScanEl : 0f;
        if (feed != null) feed.mode = next;
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, next.name(), ang, el, true));
    }

    /** A visible escape from narrow/filtered views; the server resets its own scan settings. */
    public static void resetSearch(BlockPos radarPos) {
        if (radarPos == null) return;
        setRange(radarPos, AirborneDisplayRange.DEFAULT_METERS);
        viewMode = 1;
        doppler = 0;
        HudTargetFilter.reset();
        selectedShipId = 0L;
        cueIds.clear();
        lastSentCues.clear();
        endDragScan();
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed != null) {
            feed.mode = AirborneRadarBlockEntity.AirborneMode.TWS;
            feed.scanAuto = true;
        }
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, "RESET_SEARCH", 0f, 0f, true));
    }

    /** Client-only diagnostics for developer commands; reports observations and display gates, never live target coordinates. */
    public static String contactDiagnostic(BlockPos radarPos, long targetId) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed == null) return "airborne feed=missing";
        Minecraft mc = Minecraft.getInstance();
        float heading = AirbornePpiGeom.ownHeadingDeg(mc.level, radarPos);
        float centerAz = AirbornePpiGeom.scanAzCenter(feed, heading);
        float centerEl = AirbornePpiGeom.scanElCenter(feed);
        String header = String.format(java.util.Locale.ROOT,
                "airborne mode=%s rfReady=%s range=%.0f view=%d doppler=%d center=%.1f/%.1f half=%d/%d packetAge=%dms query=%.0fm",
                feed.mode, feed.scan != null && feed.scan.rfReady, AirbornePpiGeom.rangeMeters(feed),
                viewMode, doppler, centerAz, centerEl, AirbornePpiGeom.scanAzHalf(feed),
                AirbornePpiGeom.scanElHalf(feed), AirborneContactView.elapsed(feed, System.currentTimeMillis()),
                feed.scan != null ? feed.scan.queryEnvelopeMeters : 0f);
        if (feed.targets != null) for (AirborneRadarTarget target : feed.targets) {
            if (target.shipId() != targetId) continue;
            Vec3 p = target.pos();
            Vec3 origin = feed.radarPos != null ? feed.radarPos : AirborneHmdHud.radarWorldPos(mc.level, radarPos);
            if (p == null) return header + " target=" + targetId + " observation=invalid";
            Vec3 d = p.subtract(origin);
            float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(d.x, d.z) - centerAz);
            float el = (float) Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))) - centerEl;
            double vc = AirborneHmdHud.closingMs(origin,
                    com.yourname.radaraddon.client.display.AirborneScopeMarks.ownVel(mc.level, radarPos), p, target.vel());
            boolean direct = AirborneContactView.eo(target, feed) || AirborneContactView.hms(target, feed);
            String gate = !feed.powered ? "power" : target.shipId() == 0L && !target.iffFriend() ? "snow"
                    : AirborneContactView.opacity(target, feed, System.currentTimeMillis()) <= 0.01f ? "expired"
                    : target.distance() > AirbornePpiGeom.rangeMeters(feed) + 50 ? "range"
                    : feed.mode == AirborneRadarBlockEntity.AirborneMode.STT && feed.primaryLockedId != 0L
                            && target.shipId() != feed.primaryLockedId ? "stt-secondary"
                    : !direct && doppler == 1 && vc <= 0 ? "receding"
                    : !direct && doppler == 2 && Math.abs(vc) <= AamSeekerLogic.NOTCH_CLOSING_MAX * 20.0 ? "velocity"
                    : Math.abs(az) > AirbornePpiGeom.scanAzHalf(feed) + 2 ? "azimuth"
                    : !direct && viewMode == 0 && Math.abs(el) > AirbornePpiGeom.scanElHalf(feed) + 2 ? "elevation" : "shown";
            return header + String.format(java.util.Locale.ROOT,
                    " target=%d feed=yes state=%d age=%d q=%.3f capture=%d progress=%.3f error=%.1fm/%.1fmps jam=%s rel=%.1f/%.1f vc=%.1f gate=%s",
                    targetId, target.trackState(), target.memoryAge(), target.quality(), target.captureState(),
                    target.captureProgress(), target.positionErrorMeters(), target.velocityErrorMps(),
                    target.jammed(), az, el, vc, gate);
        }
        return header + " target=" + targetId + " feed=no";
    }

    public static void cycleRange(BlockPos radarPos) {
        cycleRange(radarPos, 1);
    }

    public static void cycleRange(BlockPos radarPos, int direction) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        int next = AirborneDisplayRange.cycle(feed != null ? feed.displayRange : hudRangeM,
                AirborneContactView.rangeExtent(feed), direction);
        setRange(radarPos, next);
    }

    public static boolean contains(int mx, int my) {
        HudRadarLayout L = last;
        return L != null && mx >= L.x && mx < L.x + L.w && my >= L.y && my < L.y + L.h;
    }

    public static int hudRangeMeters() {
        return hudRangeM;
    }

    public static void setRange(BlockPos radarPos, int meters) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        hudRangeM = AirborneDisplayRange.snap(meters, AirborneContactView.rangeExtent(feed));
        viewMode = 1;
        if (feed != null) feed.displayRange = hudRangeM;
    }

    private static int addBtn(GuiGraphics g, Font font, HudRadarLayout L, int x, int y, int w, String lab,
                              String id, boolean on, int mx, int my, float alpha) {
        int x1 = x + w;
        int y1 = y + 14;
        boolean hover = mx >= x && mx < x1 && my >= y && my < y1;
        int fill = on ? 0xAA3CFF6A : (hover ? 0x663CFF6A : 0x44020810);
        g.fill(x, y, x1, y1, fill);
        int col = HmdSymbology.withAlpha(on ? 0xFF041208 : HmdSymbology.PHOS, alpha);
        HmdSymbology.text(g, font, lab, x + Math.max(1, (w - font.width(lab)) / 2), y + 3, col);
        L.hits.add(new HudRadarHit(id, x, y, x1, y1, 0));
        return x1 + AirborneHudControls.GAP;
    }

    private static int rangeToY(HudRadarLayout L, double dist, double rangeM) {
        double u = Mth.clamp(dist / Math.max(1.0, rangeM), 0.0, 1.0);
        return L.gy + (int) ((1.0 - u) * (L.gh - 1));
    }

    private static int vcToY(HudRadarLayout L, double vc) {
        double u = Mth.clamp((vc + 50.0) / 200.0, 0.0, 1.0);
        return L.gy + (int) ((1.0 - u) * (L.gh - 1));
    }

    private static int clutterBars(SensorFeedCache.AirborneFeed feed) {
        if (feed == null || feed.clutter == null || feed.clutter.isEmpty()) return 0;
        int peak = 0;
        for (ClutterSample s : feed.clutter) peak = Math.max(peak, s.pwr());
        return 1 + peak * 3 / 255;
    }

    private static void paintClutter(GuiGraphics g, HudRadarLayout L, SensorFeedCache.AirborneFeed feed,
                                     float ownHdg, int azHalf, float beam, float scanRel,
                                     AirborneRadarBlockEntity.AirborneMode mode, double rangeM) {
        if (feed == null || feed.clutter == null) return;
        if(feed.clutter.isEmpty())return;
        g.drawManaged(() -> drawClutterBatch(g,L,feed,ownHdg,azHalf,beam,scanRel,mode,rangeM));
    }

    private static void drawClutterBatch(GuiGraphics g,HudRadarLayout L,SensorFeedCache.AirborneFeed feed,
            float ownHdg,int azHalf,float beam,float scanRel,AirborneRadarBlockEntity.AirborneMode mode,double rangeM){
        boolean narrow = mode == AirborneRadarBlockEntity.AirborneMode.SCR
                || mode == AirborneRadarBlockEntity.AirborneMode.STT;
        for (ClutterSample s : feed.clutter) {
            float worldAz = (s.az() + 0.5f) * (360f / ClutterSample.AZ_BINS);
            float rel = HmdSymbology.wrap180(worldAz - ownHdg);
            if (Math.abs(rel) > azHalf) continue;
            if (narrow && Math.abs(HmdSymbology.wrap180(rel - scanRel)) > beam) continue;
            int px = azToX(L, rel, azHalf);
            int a = 0x18 + s.pwr() / 8;
            int rgb = feed.lookDown ? 0xAA8866 : 0x00AA88;
            int col = (a << 24) | rgb;
            if (viewMode == 1) {
                double rng = (s.rng() + 0.5) / ClutterSample.RNG_BINS * rangeM;
                int py = rangeToY(L, rng, rangeM);
                g.fill(px, py, px + 2, py + 2, col);
            } else {
                g.fill(px, L.gy + L.gh / 3, px + 1, L.gy + L.gh * 2 / 3, col);
            }
        }
    }

    private static double selectedFly(@Nullable AirbornePylonSnap p) {
        if (p == null) return 0;
        if (p.kind() == com.yourname.radaraddon.fleet.FleetRackKinds.MEDIUM_RADAR_A) return CombatRangeConfig.MEDIUM_RADAR_A_FLY;
        if (p.kind() == com.yourname.radaraddon.fleet.FleetRackKinds.MEDIUM_RADAR_D) return CombatRangeConfig.MEDIUM_RADAR_D_FLY;
        // Fleet AAMs (AIM-54 / AIM-260 / R-37M) have their own range, not the bread far AAM's.
        if (com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(p.kind())) {
            return com.yourname.radaraddon.fleet.FleetRackKinds.maxRange(p.kind());
        }
        byte kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(p.kind());
        return switch (kind) {
            case 13, 16, 88 -> CombatRangeConfig.closeAamFly(kind);
            case 20 -> CombatRangeConfig.MEDIUM_AAM_FLY;
            case 14, 17 -> CombatRangeConfig.FAR_AAM_FLY;
            case 21 -> CombatRangeConfig.VLS_SAM_FLY;
            default -> {
                AamProfile ap = AamProfile.of(p.aamKind());
                yield ap.seekerRange();
            }
        };
    }

    private static void dashedV(GuiGraphics g, int x, int y0, int y1, int color) {
        if (!LEGACY_DASHES) {
            HudRadarDashBatch.vertical(g, x, y0, y1, color);
            return;
        }
        for (int y = y0; y < y1; y += 4) {
            g.fill(x, y, x + 1, Math.min(y1, y + 2), color);
        }
    }

    private static void dashedH(GuiGraphics g, int x0, int x1, int y, int color) {
        if (!LEGACY_DASHES) {
            HudRadarDashBatch.horizontal(g, x0, x1, y, color);
            return;
        }
        for (int x = x0; x < x1; x += 4) {
            g.fill(x, y, Math.min(x1, x + 2), y + 1, color);
        }
    }

    private static int azHalf(AirborneRadarBlockEntity.AirborneMode mode, SensorFeedCache.AirborneFeed feed) {
        return AirbornePpiGeom.scanAzHalf(feed);
    }

    private static float sweepAzimuth(SensorFeedCache.AirborneFeed feed, float ownHdg, int azHalf) {
        if (feed != null && feed.primaryLockedId != 0) {
            return HmdSymbology.wrap180((float) feed.antennaAngle - ownHdg);
        }
        double t = System.currentTimeMillis() / 700.0;
        return (float) (Math.sin(t) * azHalf * 0.92);
    }

    private static float xToAz(HudRadarLayout L, int mx, int azHalf) {
        float t = L.gw <= 1 ? 0f : (mx - L.gx) / (float) (L.gw - 1) * 2f - 1f;
        return Mth.clamp(t, -1f, 1f) * Math.max(1, azHalf);
    }

    private static int azToX(HudRadarLayout L, float az, int azHalf) {
        float t = Mth.clamp(az / Math.max(1, azHalf), -1f, 1f);
        return L.gx + (int) ((t * 0.5f + 0.5f) * (L.gw - 1));
    }

    private static float yToEl(HudRadarLayout L, int my, int elHalf) {
        float t = L.gh <= 1 ? 0.5f : (my - L.gy) / (float) (L.gh - 1);
        return Mth.clamp(0.5f - t, -0.5f, 0.5f) * 2f * Math.max(1, elHalf);
    }

    private static int elToY(HudRadarLayout L, float el, int elHalf) {
        float t = Mth.clamp(el / Math.max(1, elHalf), -1f, 1f);
        return L.gy + (int) ((0.5f - t * 0.5f) * (L.gh - 1));
    }

}
