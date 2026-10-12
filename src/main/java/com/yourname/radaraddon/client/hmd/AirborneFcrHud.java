package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.network.AirborneFcrDataPacket;
import com.yourname.radaraddon.network.AirborneFcrArmSnap;
import com.yourname.radaraddon.network.AirborneMissionActionPacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.CrewHandoffPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.ordnance.OrdinanceFirePlan;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** 武器官面罩：DCS F-15E A/G HUD（CCRP 落线 + 投弹环 + AR B-scope），琥珀符号，不画飞控梯。 */
public final class AirborneFcrHud {

    private static byte cachedOrdPf = OrdinanceFirePlan.PROF_ALBM;

    private AirborneFcrHud() {}

    public static void render(GuiGraphics g, Minecraft mc, BlockPos fcrPos, int flash, boolean altUi, int mx, int my) {
        if (mc == null || mc.player == null || fcrPos == null) return;
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        float alpha = 0.92f;
        HmdSymbology.applyWsoHudPalette();
        HudLayoutEditor.clearBoxes();

        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        drawEmployment(g, font, mc, fcrPos, cx, cy, sw, sh, flash, alpha, feed);

        int gate = AirborneHmdHud.hmsGateHalf();
        int gcol = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.7f);
        HmdSymbology.drawBox(g, cx, cy, gate, gcol, true);
        HudLayoutEditor.record(HudLayoutPrefs.Piece.HMSGATE, cx - gate, cy - gate, gate * 2, gate * 2);

        WsoArScope.paintHud(g, font, mc, fcrPos, feed, alpha, altUi, mx, my);
        HudRadarLayout rl = HudRadarScope.lastLayout();
        if (rl != null) {
            HudLayoutEditor.record(HudLayoutPrefs.Piece.WSOSLAVE, rl.x, rl.y, rl.w, rl.h);
            HudLayoutEditor.record(HudLayoutPrefs.Piece.RADAR, rl.x, rl.y, rl.w, rl.h);
        }
        AirborneHmdHud.drawIffFriendOverlay(g, font, mc, feed, alpha);

        BlockPos mapFcr = AirborneHmdHud.mapFcrPos();
        if (mapFcr == null) mapFcr = fcrPos;
        HudFcrMapPanel.render(g, font, mc, mapFcr, alpha, altUi, true, mx, my);
        HudFcrMapLayout ml = HudFcrMapPanel.lastLayout();
        if (ml != null) {
            HudLayoutEditor.record(HudLayoutPrefs.Piece.WSOMAP, ml.x, ml.y, ml.w, ml.h);
        }

        HudStoresBar.render(g, font, mc, fcrPos, feed, alpha, altUi, mx, my);
        HudStoresLayout sl = HudStoresBar.lastLayout();
        if (sl != null) {
            HudLayoutEditor.record(HudLayoutPrefs.Piece.STORES, sl.x, sl.y, sl.w, sl.h);
        }
        if (feed != null && feed.ew != null) {
            int ex = sl != null ? sl.x : 8;
            int ey = sl != null ? sl.y - 26 : 8;
            EwHudStrip.draw(g, font, feed.ew, ex, ey, alpha);
        }
        AamWarmupClient.tickAndDraw(g, font, mc, fcrPos, feed, alpha, true);

        drawSmsMini(g, font, sw, sh, feed, alpha);
        drawArm(g, font, sw, sh, alpha);
        drawCcrpReadout(g, font, fcrPos, cx, cy, sw, sh, alpha);
        drawStatus(g, font, fcrPos, cx, sh, flash, alpha);
        AirborneHmdHud.drawHudToggle(g, font, sw, sh, alpha,
                HeadTrackRenderer.rejLevel, altUi, mx, my);
        CrewLookHud.drawVisor(g, font, mc, cx, cy, sw, sh, alpha, true);

        if (com.yourname.radaraddon.client.screen.HudScaleScreen.isOpen(mc)) {
            HudLayoutEditor.drawOverlay(g, font, mx, my);
        }
        HmdSymbology.restoreHudPalette();
    }

    public static void drawPilotOverlay(GuiGraphics g, Minecraft mc, int sw, int sh, float alpha) {
        if (!CrewBusClient.fresh()) return;
        Font font = mc.font;
        String line = CrewBusClient.cueText != null ? CrewBusClient.cueText : "";
        String pg = pgLine();
        if (!pg.isEmpty()) line = pg + (line.isEmpty() ? "" : "  " + line);
        int y = 10;
        int col = CrewBusClient.inBasket
                ? HmdSymbology.withAlpha(HmdSymbology.PHOS, blink(alpha))
                : HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
        if (!line.isEmpty()) {
            int w = font.width(line);
            int x = Math.max(8, (sw - w) / 2);
            HmdSymbology.text(g, font, line, x, y, col);
            if (CrewBusClient.eoWso) {
                HmdSymbology.text(g, font, "EO WSO", x, y + 10, HmdSymbology.withAlpha(HmdSymbology.CUE, alpha * 0.85f));
            }
        }
        if (CrewBusClient.cueBoosted()) {
            String boost = CrewBusClient.wsoCue != 0L ? ("WSO CUE #" + CrewBusClient.wsoCue) : "WSO CUE";
            HmdSymbology.textCentered(g, font, boost, sw / 2, y + (line.isEmpty() ? 0 : 20),
                    HmdSymbology.withAlpha(HmdSymbology.WHITE, blink(alpha)));
        }
        float needle = CrewBusClient.hdgErr;
        int nx = sw / 2 + Mth.clamp(Math.round(needle * 2.2f), -80, 80);
        g.fill(sw / 2 - 1, 22, sw / 2 + 1, 30, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.5f));
        g.fill(nx - 2, 20, nx + 3, 26, col);
    }

    private static void drawEmployment(GuiGraphics g, Font font, Minecraft mc, BlockPos fcrPos,
                                       int cx, int cy, int sw, int sh,
                                       int flash, float alpha, SensorFeedCache.AirborneFeed feed) {
        boolean basket = HeadTrackRenderer.cachedFcrBasket || CrewBusClient.inBasket;
        boolean paired = HeadTrackRenderer.cachedFcrPaired;
        float hdgErr = CrewBusClient.fresh() ? CrewBusClient.hdgErr : 0f;
        float tRel = CrewBusClient.fresh() ? CrewBusClient.tRel : 0f;
        int lineCol = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.75f);
        int waterY = cy - 36;
        HmdSymbology.drawWaterlineW(g, cx, waterY, lineCol);
        int arm = Math.max(6, Math.round(10 * HudLayoutPrefs.cross()));
        HmdSymbology.drawLosCross(g, cx, cy, arm, flash > 0, basket, alpha);
        HudLayoutEditor.record(HudLayoutPrefs.Piece.CROSS, cx - arm - 4, cy - arm - 4, arm * 2 + 8, arm * 2 + 8);
        HmdSymbology.drawSteerBar(g, font, cx, waterY - 14, 54, hdgErr,
                HmdSymbology.withAlpha(basket ? HmdSymbology.PHOS : HmdSymbology.CUE, alpha * 0.9f));

        Vec3 aim = resolveAim();
        int pipX = cx;
        int pipY = cy + 28;
        boolean pipOn = false;
        if (aim != null) {
            Vec3 impact = predictedImpact(mc, fcrPos, aim);
            int[] tgt = HudWorldProjector.project(mc, aim, cx, cy, sw, sh);
            int[] pip = impact != null ? HudWorldProjector.project(mc, impact, cx, cy, sw, sh) : null;
            int fpmX = cx;
            int fpmY = waterY + 8;
            Vec3 fpmWorld = flightPathMarker(mc, fcrPos);
            if (fpmWorld != null) {
                int[] fpm = HudWorldProjector.project(mc, fpmWorld, cx, cy, sw, sh);
                if (fpm != null && fpm.length >= 3 && fpm[2] != 0) {
                    fpmX = fpm[0];
                    fpmY = fpm[1];
                    HmdSymbology.drawAircraft(g, fpmX, fpmY, lineCol);
                }
            }
            if (pip != null && pip.length >= 2) {
                pipX = pip[0];
                pipY = pip[1];
                pipOn = pip.length < 3 || pip[2] != 0;
            }
            int col = HmdSymbology.withAlpha(basket ? HmdSymbology.PHOS : HmdSymbology.CUE,
                    basket ? blink(alpha) : alpha);
            if (pip != null) {
                HmdSymbology.dashedLine(g, fpmX, fpmY, pipX, pipY, lineCol);
                if (pipOn) {
                    HmdSymbology.drawPipper(g, pipX, pipY, basket ? 13 : 11, col);
                    HmdSymbology.textCentered(g, font, basket ? "REL" : "DROP", pipX, pipY + 16, col);
                } else {
                    HmdSymbology.drawCaret(g, pipX, pipY, Integer.compare(pipX, cx), Integer.compare(pipY, cy), col);
                    HmdSymbology.textCentered(g, font, "DROP", pipX, pipY + 8, col);
                }
            }
            if (tgt != null && tgt.length >= 2) {
                int tx = tgt[0];
                int ty = tgt[1];
                boolean tgtOn = tgt.length < 3 || tgt[2] != 0;
                int tcol = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
                if (pip != null) {
                    HmdSymbology.dashedLine(g, pipX, pipY, tx, ty,
                            HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.7f));
                }
                if (tgtOn) {
                    HmdSymbology.drawDiamond(g, tx, ty, 7, tcol);
                    HmdSymbology.text(g, font, "TGT", tx + 9, ty - 5, tcol);
                } else {
                    HmdSymbology.drawCaret(g, tx, ty, Integer.compare(tx, cx), Integer.compare(ty, cy), tcol);
                    HmdSymbology.textCentered(g, font, "TGT", tx, ty + 8, tcol);
                }
            }
        } else {
            HmdSymbology.textCentered(g, font, "NO AIM", cx, cy + 18,
                    HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha * 0.75f));
        }

        String cue = !paired ? "NO RADAR" : (basket ? "REL" : "CCRP");
        int cueY = Math.min(sh - 40, Math.max(cy + 8, pipOn ? pipY + 28 : cy + 28));
        HmdSymbology.textCentered(g, font, cue, cx, cueY,
                HmdSymbology.withAlpha(!paired ? HmdSymbology.AMBER
                        : (basket ? HmdSymbology.PHOS : HmdSymbology.CUE), alpha));
        if (CrewBusClient.fresh() && tRel > 0.05f) {
            HmdSymbology.textCentered(g, font, String.format("TREL %.1f", (double) tRel), cx, cueY + 10,
                    HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.85f));
        }

        List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        if (!groups.isEmpty()) {
            int gi = StoresVisuals.groupIndexOf(groups, HudStoresBar.selectedIndex());
            StoresVisuals.Group gp = groups.get(Mth.clamp(gi, 0, groups.size() - 1));
            String wpn = StoresVisuals.groupName(gp);
            if (gp.ammo() > 1) wpn = wpn + " x" + gp.ammo();
            String rdy = !gp.loaded() ? "EMPTY" : (gp.armingPct() < 100 ? "LOAD" : "RDY");
            int wx = cx - 118;
            int wy = waterY - 2;
            int colW = HmdSymbology.withAlpha(gp.loaded() && gp.armingPct() >= 100
                    ? HmdSymbology.PHOS : HmdSymbology.AMBER, alpha);
            HmdSymbology.text(g, font, "MASTER", wx, wy, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.65f));
            HmdSymbology.text(g, font, wpn, wx, wy + 10, HmdSymbology.withAlpha(HmdSymbology.CUE, alpha));
            HmdSymbology.text(g, font, rdy, wx, wy + 20, colW);
        }
    }

    private static Vec3 resolveAim() {
        if (com.yourname.radaraddon.client.AirborneMissionClient.fresh(null)) {
            var m = com.yourname.radaraddon.client.AirborneMissionClient.primaryLive();
            if (m != null) {
                var next = m.nextInRing();
                if (next == null) next = m.nextPlanned();
                if (next != null && next.aim != null && next.aim.lengthSqr() > 1) return next.aim;
            }
        }
        if (CrewBusClient.fresh() && CrewBusClient.hasGps && CrewBusClient.gps != null
                && CrewBusClient.gps.lengthSqr() > 1) {
            return CrewBusClient.gps;
        }
        if (CrewBusClient.fresh() && CrewBusClient.wsoCue != 0L && CrewBusClient.wsoCuePos != null
                && CrewBusClient.wsoCuePos.lengthSqr() > 1) {
            return CrewBusClient.wsoCuePos;
        }
        return null;
    }

    private static Vec3 predictedImpact(Minecraft mc, BlockPos fcrPos, Vec3 aim) {
        if (mc == null || mc.player == null || aim == null) return null;
        Vec3 pos = mc.player.position();
        Vec3 vel = mc.player.getDeltaMovement().scale(20.0);
        if (mc.level != null && fcrPos != null
                && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(mc.level, fcrPos);
            if (ship != null) {
                Vec3 sp = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipPos(ship);
                Vec3 sv = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipVelocity(ship);
                if (sp != null) pos = sp;
                if (sv != null && sv.lengthSqr() > 1e-6) vel = sv;
            }
        }
        double vg = Math.hypot(vel.x, vel.z);
        if (vg < 8.0) {
            Vec3 look = com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
            double len = Math.hypot(look.x, look.z);
            if (len > 1e-4) {
                vel = new Vec3(look.x / len * 8.0, vel.y, look.z / len * 8.0);
            } else if (vg > 1e-4) {
                vel = new Vec3(vel.x / vg * 8.0, vel.y, vel.z / vg * 8.0);
            }
        }
        double alt = Math.max(8.0, pos.y - aim.y);
        double fallT = Math.sqrt(2.0 * alt / 20.0);
        return new Vec3(pos.x + vel.x * fallT, aim.y, pos.z + vel.z * fallT);
    }

    private static Vec3 flightPathMarker(Minecraft mc, BlockPos fcrPos) {
        if (mc == null || mc.player == null) return null;
        Vec3 pos = mc.player.position();
        Vec3 vel = mc.player.getDeltaMovement().scale(20.0);
        if (mc.level != null && fcrPos != null
                && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(mc.level, fcrPos);
            if (ship != null) {
                Vec3 sp = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipPos(ship);
                Vec3 sv = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipVelocity(ship);
                if (sp != null) pos = sp;
                if (sv != null && sv.lengthSqr() > 1e-6) vel = sv;
            }
        }
        double vg = Math.hypot(vel.x, vel.z);
        if (vg < 1.0) return pos.add(0, 0, 24);
        return pos.add(vel.x / vg * 32.0, 0, vel.z / vg * 32.0);
    }

    private static void drawSmsMini(GuiGraphics g, Font font, int sw, int sh,
                                    SensorFeedCache.AirborneFeed feed, float alpha) {
        int w = 72;
        int h = 48;
        int x = 8;
        int y = 46;
        HudFcrMapLayout map = HudFcrMapPanel.lastLayout();
        if (map != null) {
            x = map.x;
            y = map.y - h - 4;
            if (y < 8) {
                x = map.x + map.w + 4;
                y = map.y;
            }
        }
        HudStoresLayout sl = HudStoresBar.lastLayout();
        if (sl != null && y + h > sl.y && x < sl.x + sl.w && x + w > sl.x) {
            y = Math.max(8, sl.y - h - 4);
        }
        if (y + h > sh - 8) y = Math.max(8, sh - h - 8);
        if (x + w > sw - 8) x = Math.max(8, sw - w - 8);
        List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
        WsoSmsPainter.paintHud(g, font, x, y, w, h, pylons, HudStoresBar.selectedIndex(), alpha);
    }

    private static void drawArm(GuiGraphics g, Font font, int sw, int sh, float alpha) {
        List<AirborneFcrArmSnap> arms = HeadTrackRenderer.cachedFcrArms;
        int n = arms != null ? arms.size() : 0;
        int w = 88;
        int h = Math.max(28, 12 + n * 10);
        int x = sw - w - 8;
        int y = 28;
        HudRadarLayout radar = HudRadarScope.lastLayout();
        if (radar != null) {
            x = radar.x + Math.max(0, radar.w - w);
            y = radar.y - h - 4;
            if (y < 8) y = radar.y + 14;
        }
        if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.WSOARM)) {
            x = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.WSOARM), 0, Math.max(0, sw - w));
            y = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.WSOARM), 0, Math.max(0, sh - h));
        }
        HudLayoutEditor.record(HudLayoutPrefs.Piece.WSOARM, x, y, w, h);
        HmdSymbology.text(g, font, "TEWS", x, y, HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha));
        if (n == 0) {
            HmdSymbology.text(g, font, "--", x, y + 10, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.6f));
        } else {
            int sel = HeadTrackRenderer.cachedFcrArmSel;
            for (int i = 0; i < n; i++) {
                AirborneFcrArmSnap a = arms.get(i);
                String k = switch (a.kind()) {
                    case 0 -> "S";
                    case 1 -> "T";
                    default -> "A";
                };
                String line = String.format("%s%s %+03.0f  %.0f", i == sel ? ">" : " ", k, a.bearing(), a.dist());
                int col = i == sel ? HmdSymbology.AMBER : HmdSymbology.PHOS;
                HmdSymbology.text(g, font, line, x, y + 10 + i * 10, HmdSymbology.withAlpha(col, alpha));
            }
        }
    }

    private static void drawCcrpReadout(GuiGraphics g, Font font, BlockPos fcrPos, int cx, int cy, int sw, int sh, float alpha) {
        String text = HeadTrackRenderer.cachedFcrCueText;
        if (text == null) text = "";
        boolean basket = HeadTrackRenderer.cachedFcrBasket;
        boolean paired = HeadTrackRenderer.cachedFcrPaired;
        int w = 168;
        int h = 36;
        int x = cx - w / 2;
        int y = cy + 56;
        HudFcrMapLayout map = HudFcrMapPanel.lastLayout();
        if (map != null && y + h > map.y && x < map.x + map.w && x + w > map.x) {
            y = Math.max(8, map.y - h - 6);
        }
        HudRadarLayout radar = HudRadarScope.lastLayout();
        if (radar != null && x + w > radar.x && y + h > radar.y) {
            x = Math.max(8, radar.x - w - 8);
        }
        if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.WSOCCRP)) {
            x = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.WSOCCRP), 0, Math.max(0, sw - w));
            y = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.WSOCCRP), 0, Math.max(0, sh - h));
        }
        HudLayoutEditor.record(HudLayoutPrefs.Piece.WSOCCRP, x, y, w, h);
        g.fill(x, y, x + w, y + h, HmdSymbology.withAlpha(0xFF0A0806, alpha * 0.35f));
        String pg = pgLine();
        String head = paired ? (basket ? "IN BSKT" : "A/G") : "NO PILOT RADAR";
        if (HudRadarScope.selectedStoreIsOrdinance(fcrPos)) {
            byte pf = readOrdnanceProfile(fcrPos);
            head = OrdinanceFirePlan.airborneHud(pf) + " " + OrdinanceFirePlan.airborneZh(pf);
        }
        if (!pg.isEmpty()) head = pg;
        int hcol = !paired ? HmdSymbology.AMBER : (basket ? HmdSymbology.PHOS : HmdSymbology.CUE);
        HmdSymbology.text(g, font, head, x + 4, y + 2, HmdSymbology.withAlpha(hcol, basket ? blink(alpha) : alpha));
        if (!text.isEmpty()) {
            String a = text.length() > 26 ? text.substring(0, 26) : text;
            HmdSymbology.text(g, font, a, x + 4, y + 13, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.85f));
            if (text.length() > 26) {
                String b = text.substring(26, Math.min(text.length(), 52));
                HmdSymbology.text(g, font, b, x + 4, y + 24, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.75f));
            }
        }
    }

    private static void drawStatus(GuiGraphics g, Font font, BlockPos fcrPos, int cx, int sh, int flash, float alpha) {
        String f = flash > 0 || CrewBusClient.cueBoosted()
                ? (CrewBusClient.cueBoosted() ? "CUE!" : "CUE")
                : "F=DES  M=HO  T=EO  G=ARM  Y=" + OrdinanceFirePlan.airborneHud(readOrdnanceProfile(fcrPos));
        HmdSymbology.textCentered(g, font, "WSO  " + f, cx, sh - 26,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.8f));
    }

    private static String pgLine() {
        if (!com.yourname.radaraddon.client.AirborneMissionClient.fresh(null)) return "";
        var m = com.yourname.radaraddon.client.AirborneMissionClient.primaryLive();
        if (m == null) return "";
        var next = m.nextPlanned();
        boolean ring = next != null && next.inRing;
        String st = switch (m.status) {
            case com.yourname.radaraddon.airborne.AirbornePgMission.ACTIVE -> (ring ? "REL" : "PG");
            case com.yourname.radaraddon.airborne.AirbornePgMission.PAUSED -> "PAU";
            default -> "PG";
        };
        return String.format("%s#%d %s %d/%d", st, m.id, m.autoDrop ? "AUTO" : "SEMI",
                m.releasedCount(), m.legs.size());
    }

    private static float blink(float alpha) {
        long t = System.currentTimeMillis() % 600L;
        return t < 300L ? alpha : alpha * 0.35f;
    }

    public static void designate(Minecraft mc, BlockPos fcrPos) {
        if (mc == null || fcrPos == null) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        long id = AirborneHmdHud.pickHmsShip(mc, fcrPos, sw / 2, sh / 2, AirborneHmdHud.hmsGateHalf());
        RadarAddonNetwork.INSTANCE.sendToServer(new CrewHandoffPacket(fcrPos, CrewHandoffPacket.CUE, id));
    }

    public static void handoff(BlockPos fcrPos) {
        RadarAddonNetwork.INSTANCE.sendToServer(new CrewHandoffPacket(fcrPos, CrewHandoffPacket.HANDOFF, 0L));
    }

    public static void markArm(BlockPos fcrPos) {
        RadarAddonNetwork.INSTANCE.sendToServer(new CrewHandoffPacket(fcrPos, CrewHandoffPacket.MARK_ARM, 0L));
    }

    public static void cycleOrdnance(BlockPos fcrPos) {
        if (fcrPos == null) return;
        cachedOrdPf = OrdinanceFirePlan.cycleAirborne(readOrdnanceProfile(fcrPos));
        RadarAddonNetwork.INSTANCE.sendToServer(
                AirborneMissionActionPacket.op(fcrPos, AirbornePgBoard.CYCLE_ORD_PF, (byte) 0));
    }

    public static byte readOrdnanceProfile(BlockPos fcrPos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && fcrPos != null) {
            BlockEntity be = ExistingBlockEntities.get(mc.level, fcrPos);
            if (be instanceof AirborneFcrBlockEntity fcr) {
                cachedOrdPf = fcr.ordnanceProfile();
                return cachedOrdPf;
            }
        }
        return cachedOrdPf;
    }

    public static void cycleArm(BlockPos fcrPos, int dir) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new CrewHandoffPacket(fcrPos, CrewHandoffPacket.CYCLE_ARM, dir >= 0 ? 1L : -1L));
    }
}
