package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.display.AirborneContactView;
import com.yourname.radaraddon.client.display.AirbornePpiGeom;
import com.yourname.radaraddon.client.display.TacShipInstruments;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;

/**
 * F-35 密度虚拟 HUD：分层画在面罩上。仅客户端。
 */
public final class AirborneHmdHud {

    public static final long BIT_MS = 1200L;
    private static final float FORWARD_COS = 0.8192f; // 35°
    private static final float FADE_MS = 150f;

    public static final int REJ_NORM = 0;
    public static final int REJ_1 = 1;
    public static final int REJ_2 = 2;
    private static int hudToggleX, hudToggleY, hudToggleW, hudToggleH;
    private static final int MAX_IFF_VISOR = 12;
    private static final ArrayList<AirborneRadarTarget> IFF_BUF = new ArrayList<>(32);
    private static final HashSet<Long> IFF_SEEN = new HashSet<>();

    private static float vHudAlpha;
    private static long lastNs;
    private static long ladderNs;
    private static final float[] ladderFade = new float[19];

    private AirborneHmdHud() {}

    public static void render(GuiGraphics g, Minecraft mc, BlockPos radarPos,
                              int flashTicks, int rej, long bitUntilMs,
                              boolean altUi, int mx, int my) {
        if (mc.player == null || mc.level == null || radarPos == null) return;
        long hmdStart = com.yourname.radaraddon.debug.CombatPerfProbe.start();
        try { renderMeasured(g,mc,radarPos,flashTicks,rej,bitUntilMs,altUi,mx,my); }
        finally { com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.HMD_NS,hmdStart); }
    }

    private static void renderMeasured(GuiGraphics g, Minecraft mc, BlockPos radarPos,
                              int flashTicks, int rej, long bitUntilMs, boolean altUi, int mx, int my) {
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        boolean editLayout = com.yourname.radaraddon.client.screen.HudScaleScreen.isOpen(mc);
        boolean detailed = altUi || editLayout;
        boolean photo = !detailed && FlightPhotoView.hmdOpacity() < 1f;
        float alpha = ambientAlpha(mc);
        HmdSymbology.applyHudPalette();
        HudLayoutEditor.clearBoxes();
        try {
        boolean flashWhite = flashTicks > 0 && (flashTicks / 2) % 2 == 0;

        SensorFeedCache.bindSoleRecent(radarPos, 5000L);
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        HudRadarScope.tickCues(mc, radarPos, false);
        boolean live = feed != null && feed.powered;
        boolean stt = modeOf(feed) == AirborneRadarBlockEntity.AirborneMode.STT;
        AirborneRadarTarget primaryContact = AirborneContactView.primary(feed);
        boolean locked = AirborneContactView.stable(primaryContact, feed)
                || AirborneContactView.hms(primaryContact, feed);

        int arm = Math.max(6, Math.round(14 * HudLayoutPrefs.cross()));
        // AR-1: EO head-aim replaces the cross with a four-corner box (and owns F); the HMS gate is not drawn then.
        boolean eoAim = EoHeadAimClient.active(feed);
        if (eoAim && !photo) {
            EoHeadAimClient.draw(g, font, mc, feed, cx, cy, sw, sh, alpha);
        }

        if (rej < REJ_2 && !photo) {
            AamWarmupClient.tickAndDraw(g, font, mc, radarPos, feed, alpha, true);
        } else {
            AamWarmupClient.tickAndDraw(g, font, mc, radarPos, feed, alpha, false);
        }
        ArmSeekerClient.tickAndDraw(g, font, mc, radarPos, feed, alpha, rej < REJ_2 && !photo);

        boolean hms = modeOf(feed) == AirborneRadarBlockEntity.AirborneMode.HMS;
        int gate = hmsGateHalf();
        if (!eoAim && !photo && (hms || editLayout)) {
            int gcol = HmdSymbology.withAlpha(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.HMSGATE),
                    alpha * (locked ? 1f : 0.72f));
            HmdSymbology.drawBox(g, cx, cy, gate, gcol, true);
            HudLayoutEditor.record(HudLayoutPrefs.Piece.HMSGATE, cx - gate, cy - gate, gate * 2, gate * 2);
        }

        HudRadarScope.place(sw, sh, altUi, !detailed);
        if (!photo) g.drawManaged(() -> drawOwnshipTapes(g, font, mc, radarPos, cx, sw, sh, alpha, rej));

        tickForwardFade(mc, radarPos);
        if (!photo && rej == REJ_NORM && vHudAlpha > 0.02f) {
            float ls = HudLayoutPrefs.ladder();
            int ladderCol = HmdSymbology.withAlpha(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.LADDER), alpha * vHudAlpha);
            if (Math.abs(ls - 1f) > 0.01f) {
                var pose = g.pose();
                pose.pushPose();
                pose.translate(cx, cy, 0);
                pose.scale(ls, ls, 1f);
                pose.translate(-cx, -cy, 0);
                drawVirtualHud(g, font, mc, radarPos, cx, cy, ladderCol);
                pose.popPose();
            } else {
                drawVirtualHud(g, font, mc, radarPos, cx, cy, ladderCol);
            }
            int lw = Math.max(48, Math.round(90 * ls));
            int lh = Math.max(56, Math.round(110 * ls));
            HudLayoutEditor.record(HudLayoutPrefs.Piece.LADDER, cx - lw / 2, cy - lh / 2, lw, lh);
        }

        if (rej < REJ_2 && !photo) {
            // CCIP-1: on by itself while the fire key's next store is a free-fall bomb
            CcipHud.draw(g, font, mc, radarPos, cx, cy, sw, sh, alpha);
        }

        if (live && !photo) {
            AirborneHmdTdResult td = drawTargets(g, font, mc, feed, cx, cy, sw, sh, alpha, rej, flashWhite, detailed);
            if (rej < REJ_2 && detailed) {
                drawCaptureCue(g, font, feed, cx, cy, td, alpha);
            }
        }
        if (detailed) {
            drawTargetInfo(g, font, mc, feed, alpha);
        }
        if (rej < REJ_2 && photo) {
            // The compact scope normally owns this update. Keep its cadence even with its panel hidden.
            HudWeaponClassSync.tick(radarPos);
        } else if (rej < REJ_2) {
            int prevR = HmdSymbology.pushPhos(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.RADAR));
            HudRadarScope.render(g, font, mc, radarPos, feed, alpha, altUi, mx, my, detailed);
            HmdSymbology.PHOS = prevR;
            HudRadarLayout rl = HudRadarScope.lastLayout();
            if (rl != null) {
                HudLayoutEditor.record(HudLayoutPrefs.Piece.RADAR, rl.x, rl.y, rl.w, rl.h);
            }
            BlockPos mapFcr = mapFcrPos();
            if (mapFcr != null) {
                int prevM = HmdSymbology.pushPhos(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.WSOMAP));
                HudFcrMapPanel.render(g, font, mc, mapFcr, alpha, altUi, false, mx, my);
                HmdSymbology.PHOS = prevM;
                HudFcrMapLayout ml = HudFcrMapPanel.lastLayout();
                if (ml != null) {
                    HudLayoutEditor.record(HudLayoutPrefs.Piece.WSOMAP, ml.x, ml.y, ml.w, ml.h);
                }
            }
            int prevS = HmdSymbology.pushPhos(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.STORES));
            HudStoresBar.render(g, font, mc, radarPos, feed, alpha, altUi, mx, my);
            HmdSymbology.PHOS = prevS;
            HudStoresLayout sl = HudStoresBar.lastLayout();
            if (sl != null) {
                HudLayoutEditor.record(HudLayoutPrefs.Piece.STORES, sl.x, sl.y, sl.w, sl.h);
            }
            if (feed != null && feed.ew != null) {
                int ex = sl != null ? sl.x : 8;
                int ey = sl != null ? sl.y - 26 : 8;
                EwHudStrip.draw(g, font, feed.ew, ex, ey, alpha);
            }
        }
        drawRwrRing(g, font, mc, feed, radarPos, cx, cy, sw, sh, alpha, live, editLayout, photo);
        if (rej == REJ_NORM && !photo) {
            if (detailed) drawFooter(g, font, mc, feed, cx, sh, alpha, rej, altUi, detailed);
            AirborneFcrHud.drawPilotOverlay(g, mc, sw, sh, alpha);
            CrewLookHud.drawVisor(g, font, mc, cx, cy, sw, sh, alpha, false);
        }

        long now = System.currentTimeMillis();
        if (!photo && now < bitUntilMs) {
            float p = 1f - (bitUntilMs - now) / (float) BIT_MS;
            p = Mth.clamp(p, 0f, 1f);
            int maxR = (int) (Math.min(sw, sh) * 0.38);
            int rr = Math.max(8, (int) (maxR * p));
            int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * (1f - p * 0.25f));
            HmdSymbology.drawCircle(g, cx, cy, rr, col, 8);
            HmdSymbology.textScaled(g, font, "HMD GO", cx - 28, cy - 40, col, 1.5f);
        }
        if (editLayout) {
            HudLayoutEditor.drawOverlay(g, font, mx, my);
        }
        if (detailed || !photo && rej == REJ_2) drawHudToggle(g, font, sw, sh, alpha, rej, altUi, mx, my);
        } finally {
            HmdSymbology.restoreHudPalette();
        }
    }

    /** REJ2 也会留下这一颗，才能把 HUD 再打开。 */
    public static boolean hitHudToggle(int mx, int my) {
        return hudToggleW > 0 && mx >= hudToggleX && mx < hudToggleX + hudToggleW
                && my >= hudToggleY && my < hudToggleY + hudToggleH;
    }

    public static void drawHudToggle(GuiGraphics g, Font font, int sw, int sh, float alpha, int rej,
                                      boolean altUi, int mx, int my) {
        String lab = font.plainSubstrByWidth(AirborneHudText.view(rej), Math.max(0, sw - 24));
        int labWidth = font.width(lab);
        int w = Math.max(28, labWidth + 8);
        int h = 12;
        int x = 8;
        int y = sh - 14;
        HudRadarLayout radar = HudRadarScope.lastLayout();
        if (radar != null && rej < REJ_2) {
            x = radar.x;
            y = Math.max(2, radar.y - 14);
        }
        hudToggleX = x;
        hudToggleY = y;
        hudToggleW = w;
        hudToggleH = h;
        boolean hover = altUi && mx >= x && mx < x + w && my >= y && my < y + h;
        int fill = hover ? 0xAA3CFF6A : (rej != REJ_NORM ? 0x88301808 : 0x44020810);
        g.fill(x, y, x + w, y + h, fill);
        int col = HmdSymbology.withAlpha(hover ? 0xFF041208 : HmdSymbology.PHOS, alpha);
        HmdSymbology.text(g, font, lab, x + Math.max(2, (w - labWidth) / 2), y + 2, col);
    }

    private static float ambientAlpha(Minecraft mc) {
        int sky = 15;
        if (mc.player != null && mc.level != null) {
            sky = mc.level.getBrightness(LightLayer.SKY, mc.player.blockPosition());
        }
        float day = Mth.clamp(sky / 15f, 0f, 1f);
        return Math.max(0.78f, 0.95f - 0.17f * day);
    }

    private static void drawOwnshipTapes(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos,
                                         int cx, int sw, int sh, float alpha, int rej) {
        LocalPlayer p = mc.player;
        float ias = ownIas(mc, radarPos);
        float alt = ownAlt(mc, radarPos);
        float ts = HudLayoutPrefs.tape();
        boolean custom = HudLayoutPrefs.placed(HudLayoutPrefs.Piece.IAS)
                || HudLayoutPrefs.placed(HudLayoutPrefs.Piece.ALT)
                || com.yourname.radaraddon.client.screen.HudScaleScreen.isOpen(mc);
        if (!custom) {
            int y = Math.max(44, sh / 2 - 48);
            HudRadarLayout scope = HudRadarScope.lastLayout();
            if (scope != null && rej == REJ_NORM) y = Math.max(33, Math.min(y, scope.y - 75));
            int w = Mth.clamp(Math.round(68 * ts), 63, Math.min(100, sw/4));
            if(!com.yourname.radaraddon.testflight.craft.client.CraftFlightHud.rotary()){
                readout(g, font, 9, y, w, "IAS", Math.round(ias), HudLayoutPrefs.Piece.IAS);
                readout(g, font, sw-9-w, y, w, "AGL", Math.round(alt), HudLayoutPrefs.Piece.ALT);
            }
            com.yourname.radaraddon.testflight.craft.client.CraftFlightHud.helmet(y + 18, w);
        } else {
            int tapeH = Math.max(48, Math.round(90 * ts));
            int tapeW = Math.max(28, Math.round(42 * ts));
            int tapeY = sh / 2 - tapeH / 2;
            int iasX = 8;
            int iasY = tapeY;
            if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.IAS)) {
                iasX = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.IAS), 0, Math.max(0, sw - tapeW));
                iasY = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.IAS), 0, Math.max(0, sh - tapeH));
            }
            int iasCol = HmdSymbology.withAlpha(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.IAS), alpha);
            HmdSymbology.drawVerticalTape(g, font, iasX, iasY, tapeW, tapeH, ias, 40f, 5f,
                    "IAS", String.format("%03.0f", ias), iasCol, true);
            HudLayoutEditor.record(HudLayoutPrefs.Piece.IAS, iasX, iasY, tapeW, tapeH);

            HudRadarLayout radar = HudRadarScope.lastLayout();
            int altX;
            int altY;
            if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.ALT)) {
                altX = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.ALT), 0, Math.max(0, sw - tapeW));
                altY = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.ALT), 0, Math.max(0, sh - tapeH));
            } else if (radar != null && radar.y > tapeH + 36) {
                altX = radar.x + Math.max(0, (radar.w - tapeW) / 2);
                altY = radar.y - tapeH - 2;
            } else {
                altX = radar != null ? Math.max(sw / 2 + 36, radar.x - tapeW - 6) : sw - tapeW - 8;
                altY = tapeY;
            }
            int altCol = HmdSymbology.withAlpha(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.ALT), alpha);
            HmdSymbology.drawVerticalTape(g, font, altX, altY, tapeW, tapeH, alt, 80f, 10f,
                    "AGL", String.format("%04.0f", alt), altCol, false);
            HudLayoutEditor.record(HudLayoutPrefs.Piece.ALT, altX, altY, tapeW, tapeH);
        }
        if (rej == REJ_2) return;
        float helm = heading000(p.getYRot());
        float ac = acHeading(mc, radarPos);
        float hs = HudLayoutPrefs.heading();
        int hTapeW = Math.max(80, Math.round(Math.min(200, (int) (sw * 0.36f)) * hs));
        int hTapeH = 24;
        int hx;
        int hy;
        if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.HEADING)) {
            hx = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.HEADING), 0, Math.max(0, sw - hTapeW));
            hy = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.HEADING), 0, Math.max(0, sh - hTapeH));
        } else {
            hx = cx - hTapeW / 2;
            hy = 32;
        }
        int hdgCol = HmdSymbology.withAlpha(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.HEADING), alpha);
        HmdSymbology.drawHeadingTape(g, font, hx + hTapeW / 2, hy, hTapeW, helm, ac, hdgCol);
        HudLayoutEditor.record(HudLayoutPrefs.Piece.HEADING, hx, hy, hTapeW, hTapeH);
    }

    private static void readout(GuiGraphics g, Font f, int x, int y, int w, String label, int value,
                                HudLayoutPrefs.Piece piece) {
        int accent = HudLayoutPrefs.colorOf(piece);
        String digits = Integer.toString(value);
        g.fill(x, y, x+w, y+15, 0x98031920);
        int edge = piece == HudLayoutPrefs.Piece.IAS ? x+w-2 : x;
        g.fill(edge, y+2, edge+2, y+13, accent);
        g.drawString(f, label, x+5, y+4, accent);
        g.drawString(f, digits, x+w-5-f.width(digits), y+4, 0xfff3fffd);
    }

    private static void tickForwardFade(Minecraft mc, BlockPos radarPos) {
        long ns = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Mth.clamp((ns - lastNs) / 1_000_000_000f, 0.001f, 0.05f);
        lastNs = ns;
        boolean fwd = lookingForward(mc, radarPos);
        float k = dt / (FADE_MS / 1000f);
        if (fwd) vHudAlpha = Math.min(1f, vHudAlpha + k);
        else vHudAlpha = Math.max(0f, vHudAlpha - k);
    }

    private static boolean lookingForward(Minecraft mc, BlockPos radarPos) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return false;
        Vec3 look = com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
        Vec3 nose = look;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
            Vec3 f = null;
            if (ship != null) {
                f = VS2ReflectionHelper.getShipNose(ship);
            }
            if (f != null) nose = f;
        }
        double dot = look.x * nose.x + look.y * nose.y + look.z * nose.z;
        return dot >= FORWARD_COS;
    }

    private static void drawVirtualHud(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos, int cx, int cy, int color) {
        var v = com.yourname.radaraddon.client.ControlCraftCameraCompat.resolve(mc);
        Vector3f look;
        Vector3f up;
        if (v != null && v.look() != null) {
            look = v.look();
            up = v.up() != null ? v.up() : new Vector3f(0f, 1f, 0f);
        } else {
            var cam = mc.gameRenderer.getMainCamera();
            look = cam.getLookVector();
            up = cam.getUpVector();
        }
        float lookY = look.y();
        float upY = up.y();
        Vector3f right = look.cross(up, new Vector3f());
        if (right.lengthSquared() < 1e-8f) right.set(1f, 0f, 0f);
        else right.normalize();
        float rightY = right.y;
        float rollDen = Math.abs(upY) < 1e-4f && Math.abs(rightY) < 1e-4f ? 1f : upY;
        float camRoll = (float) Math.toDegrees(Math.atan2(rightY, rollDen));
        float camPitch = (float) Math.toDegrees(Math.asin(Mth.clamp(lookY, -1f, 1f)));

        TacShipInstruments.Attitude att = TacShipInstruments.resolve(radarPos);
        float rollDeg;
        float pitchDeg;
        if (att.onShip) {
            rollDeg = Math.abs(camRoll) > 8f ? camRoll : att.roll;
            pitchDeg = Math.abs(camRoll) > 8f ? camPitch : att.pitch;
        } else {
            rollDeg = camRoll;
            pitchDeg = camPitch;
        }
        float drawRoll = -rollDeg;
        float px = 3.4f;
        int gap = 16;
        long ns = System.nanoTime();
        float dt = ladderNs == 0 ? 0.016f : Mth.clamp((ns - ladderNs) / 1_000_000_000f, 0.001f, 0.05f);
        ladderNs = ns;
        float fadeK = 1f - (float) Math.exp(-dt / 0.12);

        for (int i = 0; i < 19; i++) {
            int deg = -90 + i * 10;
            float rel = deg - pitchDeg;
            float abs = Math.abs(rel);
            float want = 0f;
            if (abs <= 20f) want = 1f;
            else if (abs < 28f) want = 1f - (abs - 20f) / 8f;
            ladderFade[i] += (want - ladderFade[i]) * fadeK;
            if (ladderFade[i] < 0.03f) {
                ladderFade[i] = 0f;
                continue;
            }
            int ty = cy - Math.round(rel * px);
            int col = HmdSymbology.withAlpha(color, ladderFade[i]);
            if ((col >>> 24) < 4) continue; // Minecraft makes almost-transparent text opaque.
            int half = deg == 0 ? 58 : (Math.abs(deg) % 30 == 0 ? 36 : 28);
            if (deg > 0) {
                HmdSymbology.lineRot(g, cx, cy, drawRoll, cx - half, ty, cx - gap, ty, col);
                HmdSymbology.lineRot(g, cx, cy, drawRoll, cx + gap, ty, cx + half, ty, col);
            } else if (deg < 0) {
                HmdSymbology.dashedRot(g, cx, cy, drawRoll, cx - half, ty, cx - gap, ty, col);
                HmdSymbology.dashedRot(g, cx, cy, drawRoll, cx + gap, ty, cx + half, ty, col);
            } else {
                HmdSymbology.lineRot(g, cx, cy, drawRoll, cx - half, ty, cx - gap, ty, col);
                HmdSymbology.lineRot(g, cx, cy, drawRoll, cx + gap, ty, cx + half, ty, col);
            }
            String lab = deg == 0 ? "00" : String.valueOf(deg);
            int[] np = HmdSymbology.rot(cx, cy, drawRoll, cx + half + 4, ty - 4);
            HmdSymbology.text(g, font, lab, np[0], np[1], col);
        }
        if (!com.yourname.radaraddon.testflight.craft.client.CraftClient.ownsView())
            HmdSymbology.drawWaterlineW(g, cx, cy, color);
    }

    /** 武器官面罩也画蓝色 IFF 友军圈。合并全部机载馈源，避免 FCR 截断漏友。 */
    public static void drawIffFriendOverlay(GuiGraphics g, Font font, Minecraft mc,
                                           SensorFeedCache.AirborneFeed feed, float alpha) {
        if (g == null || font == null || mc == null) return;
        boolean powered = feed != null && feed.powered;
        if (!powered) {
            for (SensorFeedCache.AirborneFeed f : SensorFeedCache.airborneFeeds()) {
                if (f != null && f.powered) {
                    powered = true;
                    break;
                }
            }
        }
        if (!powered) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        IFF_SEEN.clear();
        IFF_BUF.clear();
        SensorFeedCache.collectAirborneIffFriends(IFF_BUF, IFF_SEEN);
        IFF_BUF.removeIf(t -> !HudTargetFilter.matches(t));
        if (IFF_BUF.size() > MAX_IFF_VISOR) {
            IFF_BUF.sort(Comparator.comparingDouble(AirborneRadarTarget::distance));
        }
        long updatedAt = feed != null ? feed.updatedAtMs : System.currentTimeMillis();
        int n = Math.min(MAX_IFF_VISOR, IFF_BUF.size());
        for (int i = 0; i < n; i++) {
            AirborneRadarTarget t = IFF_BUF.get(i);
            Vec3 pin = visorPin(mc, 0L, t.pos(), t.vel(), updatedAt);
            if (pin == null) continue;
            AirborneHmdHudPos hp = projectHud(mc, pin, cx, cy, sw, sh);
            paintIffFriend(g, font, hp.x, hp.y, cx, cy, t.distance(), hp.onScreen, alpha);
        }
    }

    private static void paintIffFriend(GuiGraphics g, Font font, int guiX, int guiY,
                                       int cx, int cy, double dist, boolean onScreen, float alpha) {
        int col = HmdSymbology.withAlpha(HmdSymbology.FRIEND, Math.max(0.82f, alpha));
        int half = Math.max(12, Math.round(16 * HudLayoutPrefs.tdBox()));
        if (dist < 2500) half += 4;
        else if (dist < 5000) half += 2;
        if (onScreen) {
            HmdSymbology.drawIffFriend(g, guiX, guiY, half, col);
            HmdSymbology.text(g, font, "FND", guiX + half + 6, guiY - 10, col);
            HmdSymbology.text(g, font, String.format("R %.1f", dist / 1000.0),
                    guiX + half + 6, guiY, col);
        } else {
            HmdSymbology.drawIffFriend(g, guiX, guiY, 8, col);
            HmdSymbology.drawCaret(g, guiX, guiY, guiX - cx, guiY - cy, col);
            HmdSymbology.text(g, font, "FND", guiX + 10, guiY - 6, col);
        }
    }

    private static AirborneHmdTdResult drawTargets(GuiGraphics g, Font font, Minecraft mc,
                                        SensorFeedCache.AirborneFeed feed,
                                        int cx, int cy, int sw, int sh, float alpha, int rej, boolean cueFlash,
                                        boolean detailed) {
        AirborneHmdTdResult primary = new AirborneHmdTdResult();
        if (feed == null) return primary;
        boolean hms = modeOf(feed) == AirborneRadarBlockEntity.AirborneMode.HMS;
        boolean eoSeen = false;
        Vec3 camPos = com.yourname.radaraddon.client.ControlCraftCameraCompat.eyePos(mc);
        Vec3 look = com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
        Vec3 ownPos = feed.radarPos != null && feed.radarPos.lengthSqr() > 1 ? feed.radarPos : camPos;
        Vec3 nose = shipForward(mc, feed.pos);
        long coneClosest = closestInCone(feed, camPos, look);
        float ownHeading = Float.NaN;
        int iffDrawn = 0;

        long eoLock = feed.scan != null ? feed.scan.eoLockId : 0L;
        if (feed.targets != null) {
        for (AirborneRadarTarget t : feed.targets) {
            if (t.shipId() == 0L && !t.iffFriend()) continue;
            if (!HudTargetFilter.matches(t)) continue;
            float confidenceAlpha = AirborneContactView.opacity(t, feed, System.currentTimeMillis());
            if (confidenceAlpha <= 0.01f) continue;
            boolean degraded = AirborneContactView.degraded(t, feed);
            boolean requested = feed.lockedShipIds.contains(t.shipId()) || t.shipId() == feed.primaryLockedId;
            boolean isLocked = requested && (AirborneContactView.stable(t, feed) || AirborneContactView.hms(t, feed));
            if (eoLock != 0L && t.shipId() == eoLock) {
                // The EO lock box is EoHeadAimClient's (green, "EO LCK"); keep it out of the radar TD boxes.
                Vec3 pin = visorPin(mc, t.shipId(), t.pos(), t.vel(), feed.updatedAtMs);
                if (pin != null) {
                    AirborneHmdHudPos hp = projectHud(mc, pin, cx, cy, sw, sh);
                    primary.x = hp.x;
                    primary.y = hp.y;
                    primary.onScreen = hp.onScreen;
                    primary.locked = true;
                    primary.dist = t.distance();
                    primary.inAse = hp.onScreen && Math.hypot(hp.x - cx, hp.y - cy) <= aseRadius(t.distance(), feed);
                }
                eoSeen = true;
                continue;
            }
            boolean isCue = HudRadarScope.isCue(t.shipId());
            boolean isSel = t.shipId() == HudRadarScope.selectedShipId;
            boolean current = isSel || t.shipId() == feed.primaryLockedId;
            boolean friend = t.iffFriend();
            boolean wso = t.shipId() == com.yourname.radaraddon.client.CrewBusClient.wsoCue;
            boolean searchContact = !requested && !friend && !isCue && !isSel && !wso;
            if (hms) {
                if (!friend && !requested && !wso) continue;
            } else {
                if (rej == REJ_1 && !requested && !isSel && !friend && !isCue && !wso) continue;
                if (rej == REJ_2 && !requested && !isSel && !friend && !wso) continue;
            }

            Vec3 pin = radarPin(mc, t, feed);
            if (pin == null) continue;
            AirborneHmdHudPos hp = projectHud(mc, pin, cx, cy, sw, sh);
            boolean onScreen = hp.onScreen;
            int guiX = hp.x;
            int guiY = hp.y;

            if (friend) {
                if (iffDrawn >= MAX_IFF_VISOR) continue;
                iffDrawn++;
                paintIffFriend(g, font, guiX, guiY, cx, cy, t.distance(), onScreen, alpha);
                continue;
            }

            int baseColor = degraded ? HmdSymbology.AMBER
                    : cueFlash && t.shipId() == coneClosest ? HmdSymbology.WHITE
                    : isLocked ? HmdSymbology.PHOS
                    : wso ? HmdSymbology.AMBER : HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.TDBOX);
            int col = HmdSymbology.withAlpha(baseColor, alpha * confidenceAlpha);
            int half = t.shipId() == coneClosest || isCue || requested || wso ? 14 : 10;
            if (searchContact) half = 4;
            if (isLocked) half += 2;
            if (wso && com.yourname.radaraddon.client.CrewBusClient.cueBoosted()) half += 4;
            half = Math.max(6, Math.round(half * HudLayoutPrefs.tdBox()));

            if (onScreen) {
                if (degraded) {
                    HmdSymbology.drawBox(g, guiX, guiY, half, col, true);
                } else if (searchContact) {
                    HmdSymbology.hLine(g, guiX - 3, guiX + 3, guiY, col);
                    HmdSymbology.vLine(g, guiX, guiY - 2, guiY + 2, col);
                } else if (isLocked) {
                    HmdSymbology.drawTdBox(g, guiX, guiY, half, col, true, friend);
                    if (t.distance() <= com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.HMS_RANGE) {
                        HmdSymbology.drawHudRing(g, guiX, guiY, half + 10, col);
                    }
                } else {
                    HmdSymbology.drawTdBox(g, guiX, guiY, half, col, false, friend);
                }
                if (degraded) {
                    drawTargetLabel(g, font, AirborneHudText.contact(AirborneContactView.label(t, feed)),
                            guiX + half + 2, guiY - 4, sw, col);
                }
                if ((rej < REJ_2 || current) && !searchContact) {
                    // Default readouts belong to the current world target. Alt details
                    // own R/VC/HDG/ASP/ALT/ID in one panel instead of duplicating them.
                    if (!detailed && current) {
                        String range = AirborneHudText.text("target_range",
                                String.format(Locale.ROOT, "%.1f", t.distance() / 1000.0));
                        range = font.plainSubstrByWidth(range, Math.max(0, sw - 4));
                        int halfText = (font.width(range) + 1) / 2;
                        int rangeX = Mth.clamp(guiX, halfText + 2, Math.max(halfText + 2, sw - halfText - 2));
                        HmdSymbology.textCentered(g, font, range, rangeX, guiY + half + 2, col);
                    }
                    if (degraded) {
                        // The observation state above replaces a false steady lock/cue label.
                    } else if (current || detailed) {
                        drawTargetLabel(g, font, AirborneHudText.contact(AirborneContactView.label(t, feed)),
                                guiX + half + 2, guiY - 4, sw, col);
                    }
                    float tgtHdg = velHeading(t.vel());
                    if (!Float.isNaN(tgtHdg) && (isCue || isLocked)) {
                        if (Float.isNaN(ownHeading)) ownHeading = acHeading(mc, feed.pos);
                        float rel = HmdSymbology.wrap180(tgtHdg - ownHeading);
                        HmdSymbology.lineRot(g, guiX, guiY, rel,
                                guiX, guiY - half - 2, guiX, guiY - half - 10, col);
                    }
                    if (nose != null && t.pos().subtract(ownPos).dot(nose) < 0) {
                        HmdSymbology.text(g, font, "MASK", guiX + half + 2, guiY + 16,
                                HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.8f));
                    }
                    if (t.distance() <= 80) {
                        if (nlos(mc, camPos, t.pos())) {
                            HmdSymbology.text(g, font, "NLOS", guiX + half + 2, guiY - 12,
                                    HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.75f));
                        }
                    }
                }
            } else if ((rej < REJ_2 || current) && !searchContact) {
                int dx = guiX - cx, dy = guiY - cy;
                HmdSymbology.drawCaret(g, guiX, guiY, dx, dy, col);
                float rel = relBearing(lookYaw(look), t.pos().subtract(camPos));
                String lab = rel < 0 ? String.format("L%.0f", (double) -rel) : String.format("R%.0f", (double) rel);
                HmdSymbology.text(g, font, lab, guiX + 6, guiY - 4, col);
            }

            if (t.shipId() == feed.primaryLockedId
                    || t.shipId() == HudRadarScope.selectedShipId
                    || (primary.x == Integer.MIN_VALUE && isLocked)) {
                primary.x = guiX;
                primary.y = guiY;
                primary.onScreen = onScreen;
                primary.locked = isLocked && !degraded;
                primary.dist = t.distance();
                primary.inAse = onScreen && Math.hypot(guiX - cx, guiY - cy) <= aseRadius(t.distance(), feed);
            }
        }
        }
        long lid = feed.primaryLockedId;
        // An absent RF observation is not permission to recover a live client ship position.
        if (lid != 0 && lid == eoLock && !eoSeen && !HudTargetFilter.active()) {
            Vec3 pin = visorPin(mc, lid, feed.targetPos, feed.targetVel, feed.updatedAtMs);
            if (pin != null) {
                AirborneHmdHudPos hp = projectHud(mc, pin, cx, cy, sw, sh);
                int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
                int half = Math.max(6, Math.round(16 * HudLayoutPrefs.tdBox()));
                if (hp.onScreen) {
                    HmdSymbology.drawTdBox(g, hp.x, hp.y, half, col, true, false);
                    HmdSymbology.text(g, font, "LOK", hp.x + half + 2, hp.y - 4, col);
                } else {
                    HmdSymbology.drawCaret(g, hp.x, hp.y, hp.x - cx, hp.y - cy, col);
                }
                primary.x = hp.x;
                primary.y = hp.y;
                primary.onScreen = hp.onScreen;
                primary.locked = true;
                primary.dist = pin.distanceTo(ownPos);
                primary.inAse = hp.onScreen && Math.hypot(hp.x - cx, hp.y - cy) <= aseRadius(primary.dist, feed);
            }
        }
        return primary;
    }

    private static void drawTargetLabel(GuiGraphics g, Font font, String label,
                                        int x, int y, int screenWidth, int color) {
        String shown = font.plainSubstrByWidth(label, Math.max(0, screenWidth - 4));
        int tx = Mth.clamp(x, 2, Math.max(2, screenWidth - font.width(shown) - 2));
        HmdSymbology.text(g, font, shown, tx, y, color);
    }

    private static void drawTargetInfo(GuiGraphics g, Font font, Minecraft mc,
                                       SensorFeedCache.AirborneFeed feed, float alpha) {
        AirborneRadarTarget target = null;
        AirborneRadarTarget primary = null;
        long id = feed != null ? (HudRadarScope.selectedShipId != 0
                ? HudRadarScope.selectedShipId : feed.primaryLockedId) : 0;
        if (id != 0 && feed.targets != null) {
            for (AirborneRadarTarget cand : feed.targets) {
                if (!HudTargetFilter.matches(cand)) continue;
                if (cand.shipId() == feed.primaryLockedId) primary = cand;
                if (cand.shipId() == id) {
                    target = cand;
                    break;
                }
            }
        }
        if (target == null && primary != null) {
            target = primary;
            id = primary.shipId();
        }
        String[] lines = target != null ? targetInfoLines(mc, feed, target, id) : new String[0];
        int textWidth = 44;
        for (String line : lines) textWidth = Math.max(textWidth, font.width(line));
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        float is = Math.max(0.1f, HudLayoutPrefs.info());
        int bw = Math.min(Math.max(48, (int) Math.ceil((textWidth + 4) * is)), Math.max(1, sw - 4));
        int bh = Math.min(Math.max(40, (int) Math.ceil(70 * is)), Math.max(1, sh - 4));
        HudRadarLayout radar = HudRadarScope.lastLayout();
        int x = 8;
        int y = 40;
        if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.INFO)) {
            x = HudLayoutPrefs.posX(HudLayoutPrefs.Piece.INFO);
            y = HudLayoutPrefs.posY(HudLayoutPrefs.Piece.INFO);
        } else if (radar != null) {
            int left = Math.max(0, radar.x - 8);
            int right = Math.max(0, sw - radar.x - radar.w - 8);
            int above = Math.max(0, radar.y - 8);
            int below = Math.max(0, sh - radar.y - radar.h - 8);
            // Prefer a side panel. A narrow or user-moved scope can instead
            // leave room above/below; truncate to the actual free rectangle.
            if (left >= Math.min(bw, 48) || (left >= right && above < 40 && below < 40)) {
                bw = Math.min(bw, Math.max(1, left));
                x = radar.x - bw - 6;
                y = radar.y + 4;
            } else if (right >= Math.min(bw, 48) || (right > left && above < 40 && below < 40)) {
                bw = Math.min(bw, Math.max(1, right));
                x = radar.x + radar.w + 6;
                y = radar.y + 4;
            } else if (above >= below) {
                bh = Math.min(bh, Math.max(1, above));
                x = radar.x;
                y = radar.y - bh - 6;
            } else {
                bh = Math.min(bh, Math.max(1, below));
                x = radar.x;
                y = radar.y + radar.h + 6;
            }
        }
        x = Mth.clamp(x, 2, Math.max(2, sw - bw - 2));
        y = Mth.clamp(y, 2, Math.max(2, sh - bh - 2));
        HudLayoutEditor.record(HudLayoutPrefs.Piece.INFO, x, y, bw, bh);
        if (target == null) return;
        int maxWidth = Math.max(0, (int) Math.floor(bw / is) - 2);
        int maxHeight = Math.max(0, (int) Math.floor(bh / is));
        int prev = HmdSymbology.pushPhos(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.INFO));
        if (Math.abs(is - 1f) > 0.01f) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x, y, 0);
            pose.scale(is, is, 1f);
            drawTargetInfoLines(g, font, feed, target, lines, 0, 0, maxWidth, maxHeight, alpha);
            pose.popPose();
        } else {
            drawTargetInfoLines(g, font, feed, target, lines, x, y, maxWidth, maxHeight, alpha);
        }
        HmdSymbology.PHOS = prev;
    }

    private static String[] targetInfoLines(Minecraft mc, SensorFeedCache.AirborneFeed feed,
                                            AirborneRadarTarget t, long id) {
        Vec3 ownPos = feed.radarPos != null && feed.radarPos.lengthSqr() > 1
                ? feed.radarPos : (mc.player != null ? mc.player.position() : t.pos());
        Vec3 ownVel = ownVelocity(mc, feed.pos);
        float hdg = velHeading(t.vel());
        float asp = aspectDeg(ownPos, t.pos(), t.vel());
        int vc = (int) Math.round(closingMs(ownPos, ownVel, t.pos(), t.vel()));
        String aspLab = Float.isNaN(asp) ? "---"
                : (asp < 60 ? "HOT" : (asp > 120 ? "TAIL" : "BEAM"));
        return new String[] {
                AirborneHudText.contact(AirborneContactView.label(t, feed)),
                String.format(Locale.ROOT, "R  %.1fkm", t.distance() / 1000.0),
                Float.isNaN(hdg) ? "HDG ---" : String.format(Locale.ROOT, "HDG %03.0f", (double) Math.round(hdg)),
                Float.isNaN(asp) ? "ASP ---" : String.format(Locale.ROOT, "ASP %03.0f %s", (double) Math.round(asp), aspLab),
                String.format(Locale.ROOT, "ALT %04.0f", t.pos().y),
                String.format(Locale.ROOT, "VC  %+d", vc),
                String.format(Locale.ROOT, "#%d", id % 10000)
        };
    }

    private static void drawTargetInfoLines(GuiGraphics g, Font font,
                                            SensorFeedCache.AirborneFeed feed, AirborneRadarTarget target,
                                            String[] lines, int x, int y, int maxWidth, int maxHeight, float alpha) {
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.7f);
        int state = AirborneContactView.stable(target, feed) || AirborneContactView.hms(target, feed)
                ? col : HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
        for (int i = 0; i < lines.length && i * 10 + font.lineHeight <= maxHeight; i++) {
            HmdSymbology.text(g, font, font.plainSubstrByWidth(lines[i], maxWidth),
                    x, y + i * 10, i == 0 ? state : dim);
        }
    }

    private static void drawCaptureCue(GuiGraphics g, Font font, SensorFeedCache.AirborneFeed feed,
                                     int cx, int cy, AirborneHmdTdResult td, float alpha) {
        if (feed == null || !td.locked || td.dist <= 1) return;
        int r = aseRadius(td.dist, feed);
        boolean hot = td.inAse;
        int col = HmdSymbology.withAlpha(hot ? HmdSymbology.PHOS : HmdSymbology.DIM, alpha * (hot ? 1f : 0.55f));
        HmdSymbology.drawCircle(g, cx, cy, r, col, 12);
        // The radar can report a stable observation; missile launch qualification belongs to fire control.
        String source = feed.scan != null && feed.scan.eoLockId != 0L ? "EO "
                : AirborneContactView.hms(AirborneContactView.primary(feed), feed) ? "HMS " : "";
        String label = source + AirborneHudText.text("tracking_reference");
        drawTargetLabel(g, font, label, cx + r + 4, cy - 4, Math.max(1, cx * 2),
                HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
    }

    private static int aseRadius(double dist, SensorFeedCache.AirborneFeed feed) {
        float t = (float) Mth.clamp(dist / Math.max(1.0, AirbornePpiGeom.rangeMeters(feed)), 0.0, 1.0);
        return Math.max(8, Math.round((14 + t * 34) * HudLayoutPrefs.tdBox()));
    }

    private static void drawRwrRing(GuiGraphics g, Font font, Minecraft mc,
                                    SensorFeedCache.AirborneFeed feed, BlockPos radarPos,
                                    int cx, int cy, int sw, int sh, float alpha, boolean live, boolean editLayout,
                                    boolean photo) {
        boolean powered = feed != null && live;
        // On TV the only RWR marks are real illumination or inbound missile warnings.
        boolean search = powered && !photo && !feed.missileThreatActive && feed.threatDirection >= 0;
        boolean bearing = powered && (feed.illuminated && feed.threatDirection >= 0 || search
                || feed.missileThreatActive && feed.missileThreatDir >= 0);
        boolean missiles = powered && feed.missiles != null && !feed.missiles.isEmpty();
        // No ambient ring without an actual drawable indication. The editor
        // may still preview its placement, but must not fabricate an alert.
        if (!editLayout && !bearing && !missiles) return;
        int r = Math.max(24, Math.round(Math.min(sw, sh) * 0.30f * HudLayoutPrefs.rwr()));
        int rcx = cx;
        int rcy = cy;
        if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.RWR)) {
            rcx = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.RWR), 24, sw - 24);
            rcy = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.RWR), 24, sh - 24);
        }
        HudLayoutEditor.recordCenter(HudLayoutPrefs.Piece.RWR, rcx, rcy, r);
        int prev = HmdSymbology.pushPhos(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.RWR));
        int tickCol = HmdSymbology.withAlpha(HmdSymbology.PHOS, Math.max(0.45f, alpha * 0.55f));
        for (int i = 0; !photo && i < 16; i++) {
            float a = i * 22.5f;
            int x0 = rcx + (int) (r * Math.sin(Math.toRadians(a)));
            int y0 = rcy - (int) (r * Math.cos(Math.toRadians(a)));
            int x1 = rcx + (int) ((r - 6) * Math.sin(Math.toRadians(a)));
            int y1 = rcy - (int) ((r - 6) * Math.cos(Math.toRadians(a)));
            HmdSymbology.line(g, x0, y0, x1, y1, tickCol);
        }
        if (!powered) {
            HmdSymbology.PHOS = prev;
            return;
        }
        float own = bearing ? acHeadingPpi(mc, radarPos) : 0f;
        if (feed.illuminated && feed.threatDirection >= 0) {
            float rel = relSector(feed.threatDirection, own);
            int col = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
            HmdSymbology.drawArc(g, rcx, rcy, r - 2, rel - 22.5f, 45f, col);
            HmdSymbology.drawArc(g, rcx, rcy, r - 3, rel - 22.5f, 45f, col);
            int tx = rcx + (int) ((r - 14) * Math.sin(Math.toRadians(rel)));
            int ty = rcy - (int) ((r - 14) * Math.cos(Math.toRadians(rel)));
            HmdSymbology.textCentered(g, font, "AI", tx, ty - 4, col);
        } else if (search) {
            float rel = relSector(feed.threatDirection, own);
            int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.85f);
            HmdSymbology.drawArc(g, rcx, rcy, r - 2, rel - 22.5f, 45f, col);
            int tx = rcx + (int) ((r - 14) * Math.sin(Math.toRadians(rel)));
            int ty = rcy - (int) ((r - 14) * Math.cos(Math.toRadians(rel)));
            HmdSymbology.textCentered(g, font, "SRCH", tx, ty - 4, col);
        }
        if (feed.missileThreatActive && feed.missileThreatDir >= 0) {
            float rel = relSector(feed.missileThreatDir, own);
            boolean blink = ((System.currentTimeMillis() / 80) % 2) == 0;
            int col = HmdSymbology.withAlpha(HmdSymbology.MISSILE, blink ? alpha : alpha * 0.35f);
            HmdSymbology.drawArc(g, rcx, rcy, r + 4, rel - 22.5f, 45f, col);
            int tx = rcx + (int) ((r + 8) * Math.sin(Math.toRadians(rel)));
            int ty = rcy - (int) ((r + 8) * Math.cos(Math.toRadians(rel)));
            HmdSymbology.textCentered(g, font, "MSL", tx, ty - 4, col);
        }
        if (feed.missiles != null) {
            int msl = HmdSymbology.withAlpha(HmdSymbology.MISSILE, alpha);
            for (AirborneMissileTrack m : feed.missiles) {
                AirborneHmdHudPos hp = projectHud(mc, m.pos(), cx, cy, sw, sh);
                if (hp.onScreen) {
                    HmdSymbology.drawTriangle(g, hp.x, hp.y, 5, msl);
                } else {
                    HmdSymbology.drawCaret(g, hp.x, hp.y, hp.x - cx, hp.y - cy, msl);
                }
            }
        }
        HmdSymbology.PHOS = prev;
    }

    private static void drawFooter(GuiGraphics g, Font font, Minecraft mc,
                                   SensorFeedCache.AirborneFeed feed, int cx, int sh, float alpha, int rej,
                                   boolean altUi, boolean detailed) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int x = 8;
        HudRadarLayout radar = HudRadarScope.lastLayout();
        HudStoresLayout stores = HudStoresBar.lastLayout();
        int fy = sh - 12;
        if (stores != null) fy = Math.min(fy, stores.y - 10);
        boolean placed = HudLayoutPrefs.placed(HudLayoutPrefs.Piece.FOOTER);
        if (placed) {
            x = HudLayoutPrefs.posX(HudLayoutPrefs.Piece.FOOTER);
            fy = HudLayoutPrefs.posY(HudLayoutPrefs.Piece.FOOTER);
        }
        x = Mth.clamp(x, 2, Math.max(2, sw - 4));
        fy = Mth.clamp(fy, 2, Math.max(2, sh - 12));
        int maxW = Math.max(0, sw - x - 2);
        if (!placed && radar != null) maxW = Math.min(maxW, Math.max(0, radar.x - x - 4));
        String line = AirborneHudText.text("details_hint");
        if (detailed) {
            String mode = feed != null ? feed.mode.name() : "---";
            String key = "F=LCK";
            try {
                key = com.yourname.radaraddon.client.KeyBindings.HUD_CUE_LOCK.getTranslatedKeyMessage().getString() + "=LCK";
            } catch (Exception ignored) {}
            AirborneRadarTarget primary = AirborneContactView.primary(feed);
            boolean slv = AirborneContactView.stable(primary, feed);
            String guid = feed != null ? GuidanceMode.fromString(feed.guidanceMode).shortLabel() : "PN";
            String aam = AirborneContactView.hms(primary, feed) ? "AAM HMS" : slv ? "AAM SLV" : "AAM";
            String rejS = AirborneHudText.view(rej);
            String ptr = altUi ? "拖角" : "Alt";
            String eo = "T=EO";
            try {
                eo = com.yourname.radaraddon.client.KeyBindings.HUD_EO.getTranslatedKeyMessage().getString() + "=EO";
            } catch (Exception ignored) {}
            String sto = ",.=STO";
            try {
                sto = com.yourname.radaraddon.client.KeyBindings.HUD_STORE_PREV.getTranslatedKeyMessage().getString()
                        + "/" + com.yourname.radaraddon.client.KeyBindings.HUD_STORE_NEXT.getTranslatedKeyMessage().getString()
                        + "=STO";
            } catch (Exception ignored) {}
            String fireHint = "X";
            try {
                if (HudRadarScope.selectedStoreIsAam(feed != null ? feed.pos : null)
                        || AamWarmupClient.isWarm()) {
                    fireHint = AamWarmupClient.isLocked() ? "SPC=FIRE" : "X/SPC=WRM";
                }
            } catch (Exception ignored) {}
            line = String.format("%s  %s  %s  []SCN  %s  %s  Z  K  G/Y  %s  %s  %s  %s",
                    mode, key, eo, sto, fireHint, ptr, aam, guid, rejS);
            if (font.width(line) > maxW) {
                line = String.format("%s  %s  X/%s", mode, key, rejS);
            }
        }
        line = font.plainSubstrByWidth(line, maxW);
        int fw = Math.min(Math.max(4, font.width(line) + 4), Math.max(1, sw - x));
        int fh = 12;
        HudLayoutEditor.record(HudLayoutPrefs.Piece.FOOTER, x, fy, fw, fh);
        int prev = HmdSymbology.pushPhos(HudLayoutPrefs.colorOf(HudLayoutPrefs.Piece.FOOTER));
        HmdSymbology.text(g, font, line, x, fy,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, Math.max(0.72f, alpha * 0.85f)));
        HmdSymbology.PHOS = prev;
    }

    private static AirborneRadarBlockEntity.AirborneMode modeOf(SensorFeedCache.AirborneFeed f) {
        return f != null ? f.mode : AirborneRadarBlockEntity.AirborneMode.TWS;
    }

    private static float ownIas(Minecraft mc, BlockPos radarPos) {
        float ship = 0f;
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object s = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
            if (s != null) {
                Vec3 v = VS2ReflectionHelper.getShipVelocity(s);
                ship = (float) Math.hypot(v.x, v.z);
            }
        }
        float player = 0f;
        if (mc.player != null) {
            Vec3 v = mc.player.getDeltaMovement();
            player = (float) (Math.hypot(v.x, v.z) * 20.0);
        }
        return Math.max(ship, player);
    }

    /** ALT-1: the same function the airborne radar's altitude bonus uses (RadarAltitude / RadarAltitudeGain). */
    private static float ownAlt(Minecraft mc, BlockPos radarPos) {
        if (mc.player == null) return 0f;
        return (float) com.yourname.radaraddon.radar.RadarAltitude.shipAltM(mc.level, radarPos, mc.player.position());
    }

    static float heading000(float yRot) {
        return HmdSymbology.wrap360(yRot + 180f);
    }

    private static float acHeading(Minecraft mc, BlockPos radarPos) {
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
            if (ship != null) {
                double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
                if (!Double.isNaN(yaw)) return heading000((float) Math.toDegrees(yaw));
            }
        }
        return mc.player != null ? heading000(mc.player.getYRot()) : 0f;
    }

    private static float acHeadingPpi(Minecraft mc, BlockPos radarPos) {
        return com.yourname.radaraddon.client.display.AirbornePpiGeom.ownHeadingDeg(mc.level, radarPos);
    }

    private static float relSector(int sector8, float ownPpiHdg) {
        float world = sector8 * 45f;
        return HmdSymbology.wrap360(world - ownPpiHdg);
    }

    private static Vec3 ownVelocity(Minecraft mc, BlockPos radarPos) {
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
            if (ship != null) return VS2ReflectionHelper.getShipVelocity(ship);
        }
        if (mc.player != null) {
            Vec3 v = mc.player.getDeltaMovement();
            return new Vec3(v.x * 20, v.y * 20, v.z * 20);
        }
        return Vec3.ZERO;
    }

    private static Vec3 shipForward(Minecraft mc, BlockPos radarPos) {
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
            if (ship != null) return VS2ReflectionHelper.getShipForward(ship);
        }
        return com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
    }

    public static double closingMs(Vec3 ownPos, Vec3 ownVel, Vec3 tgtPos, Vec3 tgtVel) {
        Vec3 los = tgtPos.subtract(ownPos);
        double len = los.length();
        if (len < 1e-4) return 0;
        Vec3 n = los.scale(1.0 / len);
        double rangeRate = tgtVel.subtract(ownVel).dot(n);
        return -rangeRate;
    }

    static float velHeading(Vec3 vel) {
        if (vel == null || vel.lengthSqr() < 1e-6) return Float.NaN;
        return heading000((float) Math.toDegrees(Math.atan2(-vel.x, vel.z)));
    }

    static float aspectDeg(Vec3 ownPos, Vec3 tgtPos, Vec3 tgtVel) {
        if (ownPos == null || tgtPos == null || tgtVel == null || tgtVel.lengthSqr() < 1e-6) return Float.NaN;
        Vec3 toUs = ownPos.subtract(tgtPos);
        if (toUs.lengthSqr() < 1e-6) return Float.NaN;
        double c = tgtVel.normalize().dot(toUs.normalize());
        return (float) Math.toDegrees(Math.acos(Mth.clamp(c, -1.0, 1.0)));
    }

    private static long closestInCone(SensorFeedCache.AirborneFeed feed, Vec3 cam, Vec3 look) {
        if (feed == null || feed.targets == null) return 0;
        long best = 0;
        double bestD = Double.MAX_VALUE;
        for (AirborneRadarTarget t : feed.targets) {
            if (!HudTargetFilter.matches(t)) continue;
            Vec3 d = t.pos().subtract(cam);
            double len = d.length();
            if (len < 1e-3) continue;
            double dot = d.scale(1.0 / len).dot(look);
            if (dot < 0.5) continue;
            if (t.distance() < bestD) {
                bestD = t.distance();
                best = t.shipId();
            }
        }
        return best;
    }

    private static boolean nlos(Minecraft mc, Vec3 from, Vec3 to) {
        if (mc.level == null || mc.player == null) return false;
        long skip = 0L;
        Object own = VS2ReflectionHelper.getShipManagingPos(mc.level, BlockPos.containing(from));
        if (own != null) skip = VS2ReflectionHelper.getShipId(own);
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from, to, skip);
        return !hit.miss() && hit.location().distanceTo(from) + 1.0 < from.distanceTo(to);
    }

    private static float lookYaw(Vec3 look) {
        if (look == null || look.lengthSqr() < 1e-8) return 0f;
        return heading000((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
    }

    private static float relBearing(float yRot, Vec3 toTarget) {
        float tgt = heading000((float) Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z)));
        return HmdSymbology.wrap180(tgt - heading000(yRot));
    }

    /** RF presentation and picking share the measured position; only EO may resolve a live ship. */
    static Vec3 radarPin(Minecraft mc, AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        if (target == null) return null;
        if (AirborneContactView.eo(target, feed))
            return visorPin(mc, target.shipId(), target.pos(), target.vel(), feed.updatedAtMs);
        if (target.iffFriend())
            return visorPin(mc, 0L, target.pos(), target.vel(), feed != null ? feed.updatedAtMs : 0L);
        return AirborneContactView.position(target, feed);
    }

    /** 排序/进表用船体中心，不跟视线打近面。客户端优先 renderTransform，跟画面同步。 */
    static Vec3 visorCenter(Minecraft mc, long shipId, Vec3 fallback) {
        if (shipId != 0 && mc != null && mc.level != null) {
            Vec3 via = com.yourname.radaraddon.radar.RadarContactResolve.pos(mc.level, shipId);
            if (via != null) return via;
            Vec3 cached = com.yourname.radaraddon.client.worldmap.WorldMapWingmen.cachedPos(shipId);
            if (cached != null) return cached;
            if (com.yourname.radaraddon.wingman.WingmanContactRegistry.isWingmanId(shipId)) {
                for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof com.yourname.radaraddon.wingman.LoyalWingmanEntity wm && wm.isAlive()
                            && com.yourname.radaraddon.wingman.WingmanContactRegistry.idOf(wm.getUUID()) == shipId) {
                        return wm.position();
                    }
                }
            }
            if (VS2ReflectionHelper.isVS2Present()) {
                Object ship = VS2ReflectionHelper.getShipById(mc.level, shipId);
                if (ship != null) {
                    Vec3 live = VS2ReflectionHelper.getShipPosFromShipyard(ship);
                    if (live == null) live = VS2ReflectionHelper.getShipPos(ship);
                    if (live != null) return live;
                }
            }
        }
        return fallback;
    }

    static Vec3 visorPin(Minecraft mc, long shipId, Vec3 fallback, Vec3 vel, long updatedAtMs) {
        Vec3 live = visorCenter(mc, shipId, null);
        if (live != null) return live;
        if (fallback == null) return null;
        if (vel == null || vel.lengthSqr() < 1e-8 || updatedAtMs <= 0) return fallback;
        double sec = Mth.clamp((System.currentTimeMillis() - updatedAtMs) / 1000.0, 0.0, 0.35);
        return fallback.add(vel.scale(sec));
    }

    /**
     * 面罩钉点：一律船体中心。视线打壳会随转头跳到近面/出画面，黄绿框就没。
     */
    static Vec3 visorPoint(Minecraft mc, long shipId, Vec3 fallback) {
        return visorCenter(mc, shipId, fallback);
    }

    public static int hmsGateHalf() {
        return Math.max(16, Math.round(36 * HudLayoutPrefs.hmsGate()));
    }

    /**
     * 准星落在面罩 TD 框内（与黄框同投影）。TWS 对着黄框按 F 用这个，不走世界空间 10° 锥。
     */
    public static long pickTdBox(Minecraft mc, SensorFeedCache.AirborneFeed feed, boolean cuesOnly) {
        if (mc == null || mc.level == null || feed == null || feed.targets == null) return 0;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        int half = Math.max(hmsGateHalf(), Math.round(22 * HudLayoutPrefs.tdBox()));
        long locked = feed.primaryLockedId != 0 ? feed.primaryLockedId
                : (feed.lockedShipIds != null && !feed.lockedShipIds.isEmpty() ? feed.lockedShipIds.get(0) : 0L);
        long best = 0;
        double bestD = Double.MAX_VALUE;
        for (AirborneRadarTarget t : feed.targets) {
            if (t.iffFriend() || t.shipId() == 0) continue;
            boolean cue = HudRadarScope.isCue(t.shipId());
            boolean sel = t.shipId() == HudRadarScope.selectedShipId;
            if (cuesOnly && t.shipId() != locked && !cue && !sel) continue;
            if (!HudTargetFilter.matches(t) || !AirborneContactView.selectable(t, feed)) continue;
            Vec3 pin = radarPin(mc, t, feed);
            if (pin == null) continue;
            AirborneHmdHudPos hp = projectHud(mc, pin, cx, cy, sw, sh);
            if (!hp.onScreen) continue;
            if (Math.abs(hp.x - cx) > half || Math.abs(hp.y - cy) > half) continue;
            double d = Math.hypot(hp.x - cx, hp.y - cy);
            if (d < bestD) {
                bestD = d;
                best = t.shipId();
            }
        }
        return best;
    }

    @Nullable
    private static AirborneRadarTarget feedContact(@Nullable SensorFeedCache.AirborneFeed feed, long id) {
        if (feed != null && feed.targets != null) {
            for (AirborneRadarTarget target : feed.targets) {
                if (target != null && target.shipId() == id) return target;
            }
        }
        return null;
    }

    public static long pickHmsShip(Minecraft mc, BlockPos radarPos, int cx, int cy, int half) {
        if (mc == null || mc.level == null || radarPos == null || !VS2ReflectionHelper.isVS2Present()) return 0;
        long own = 0;
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
        if (ownShip != null) own = VS2ReflectionHelper.getShipId(ownShip);
        Vec3 cam = radarWorldPos(mc.level, radarPos);
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        long best = 0;
        double bestD = Double.MAX_VALUE;
        // Nearby hulls may be another aircraft or a control surface. Prefer a clear target;
        // if only overlapping hulls are in sight, the server checks its actual attachment graph.
        long overlapping = 0;
        double bestOverlapping = Double.MAX_VALUE;
        net.minecraft.world.phys.AABB ownBox = ownShip != null ? VS2ReflectionHelper.getShipAABB(ownShip) : null;
        if (ownBox != null) ownBox = ownBox.inflate(2.0);
        var feed = SensorFeedCache.getAirborne(radarPos);
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id == 0 || id == own) continue;

            Vec3 pin = visorCenter(mc, id, null);
            if (pin == null) continue;
            double dist = pin.distanceTo(cam);
            if (!(dist > 0 && dist <= AirborneRadarBlockEntity.HMS_RANGE)) continue;
            AirborneHmdHudPos hp = projectHud(mc, pin, cx, cy, sw, sh);
            if (!hp.onScreen) continue;
            if (Math.abs(hp.x - cx) > half || Math.abs(hp.y - cy) > half) continue;
            double d = dist;
            var contact = feedContact(feed, id);
            if (contact != null && contact.iffFriend()) continue;
            if (contact != null && HudTargetFilter.active() && !HudTargetFilter.matches(contact)) continue;
            var box = ownBox != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
            if (box != null && ownBox.intersects(box) && !AirborneContactView.selectable(contact, feed)) {
                if (d < bestOverlapping) {
                    bestOverlapping = d;
                    overlapping = id;
                }
            } else if (d < bestD) {
                bestD = d;
                best = id;
            }
        }
        return best != 0 ? best : overlapping;
    }

    /**
     * 世界点钉在面罩上：用本帧关卡 view/proj（动态 FOV、画布像素、guiScale）。
     */
    private static AirborneHmdHudPos projectHud(Minecraft mc, Vec3 world, int cx, int cy, int sw, int sh) {
        int[] p = HudWorldProjector.project(mc, world, cx, cy, sw, sh);
        return new AirborneHmdHudPos(p[0], p[1], p[2] != 0);
    }

    @Nullable
    public static BlockPos mapFcrPos() {
        if (com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos != null) {
            return com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos;
        }
        if (com.yourname.radaraddon.client.CrewBusClient.fresh()
                && com.yourname.radaraddon.client.CrewBusClient.fcrPos != null
                && com.yourname.radaraddon.client.CrewBusClient.fcrPos.asLong() != 0L) {
            return com.yourname.radaraddon.client.CrewBusClient.fcrPos;
        }
        return null;
    }

    public static Vec3 radarWorldPos(Level level, BlockPos pos) {
        if (level != null && pos != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship,
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(pos);
    }
}
