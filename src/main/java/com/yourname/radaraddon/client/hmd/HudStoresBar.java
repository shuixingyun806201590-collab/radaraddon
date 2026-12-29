package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * 战争雷霆式挂架条：物品栏图标 + 简写在下 + 同类聚合。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class HudStoresBar {

    private static final StoresGroupSnapshotCache GROUPS = new StoresGroupSnapshotCache();
    private static HudStoresLayout last;
    private static int selected = 0;
    private static List<AirbornePylonSnap> lastPylons = List.of();
    private static BlockPos selectedRack;
    private static BlockPos lastRadar;
    private static int selectedRail;

    static int indexIn(List<AirbornePylonSnap> pylons) {
        AirbornePylonSnap previous = selected >= 0 && selected < lastPylons.size() ? lastPylons.get(selected) : null;
        if (selectedRack != null && pylons != lastPylons) {
            selected = -1;
            for (int i = 0; i < pylons.size(); i++) {
                AirbornePylonSnap p = pylons.get(i);
                if (p != null && p.rail == selectedRail && selectedRack.equals(p.pos())) {
                    selected = i;
                    break;
                }
            }
        }
        if (pylons != lastPylons && previous != null) {
            AirbornePylonSnap current = selected >= 0 && selected < pylons.size() ? pylons.get(selected) : null;
            if (current == null || !current.loaded() || current.kind() != previous.kind()
                    || !java.util.Objects.equals(current.call(), previous.call())) {
                // Keep the selected weapon group after one rail empties; the next shot still carries its exact rail.
                for (int i = 0; i < pylons.size(); i++) {
                    AirbornePylonSnap next = pylons.get(i);
                    if (next != null && next.loaded() && next.kind() == previous.kind()
                            && java.util.Objects.equals(next.call(), previous.call())) {
                        selected = i;
                        selectedRail = next.rail;
                        selectedRack = next.rail == 0 ? null : next.pos();
                        break;
                    }
                }
            }
        }
        lastPylons = pylons;
        return selected;
    }

    static boolean hasRailSelection() { return selectedRack != null; }

    private HudStoresBar() {}

    public static int selectedIndex() {
        return selected;
    }

    public static void select(int index) {
        selected = Math.max(0, index);
        var p = selected < lastPylons.size() ? lastPylons.get(selected) : null;
        selectedRail = p == null ? 0 : p.rail;
        selectedRack = selectedRail == 0 ? null : p.pos();
    }

    public static HudStoresLayout lastLayout() {
        return last;
    }

    public static void render(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos,
                              SensorFeedCache.AirborneFeed feed, float alpha, boolean showButtons,
                              int mx, int my) {
        long measured=com.yourname.radaraddon.debug.CombatPerfProbe.start();
        try {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
        if (!java.util.Objects.equals(lastRadar, radarPos)) {
            lastRadar = radarPos;
            selectedRack = null;
            selected = 0;
        }
        // SensorFeedCache always replaces the pylon list on a new packet.
        // Reuse its immutable snapshot's grouping across render frames.
        List<StoresVisuals.Group> groups = GROUPS.get(pylons);
        HudRadarLayout radar = HudRadarScope.lastLayout();
        HudFcrMapLayout map = HudFcrMapPanel.lastLayout();
        int right = radar != null ? radar.x - 8 : sw - 12;
        HudStoresLayout L = new HudStoresLayout();
        int current = -1;
        if (!groups.isEmpty()) {
            indexIn(pylons);
            snapSelection(pylons, groups);
            if (selectedRack == null) select(selected);
            current = StoresVisuals.groupIndexOf(groups, selected);
        }
        boolean single = current >= 0 && !showButtons && !HudLayoutPrefs.placed(HudLayoutPrefs.Piece.STORES);
        final List<StoresVisuals.Group> visible = single ? List.of(groups.get(current)) : groups;
        int n = Math.max(1, visible.size());
        float ss = HudLayoutPrefs.stores();
        int icon = Math.max(18, Math.round(22 * ss));
        int tagH = 9;
        int pipH = 7;
        int pad = 3;
        boolean onlyLmur = n == 1 && !visible.isEmpty()
                && com.yourname.radaraddon.LaserPodRackScan.isLmurKind(visible.get(0).kind());
        int tileW = Math.max(single ? 90 : onlyLmur ? font.width("LOBL EO") + 4 : 38, icon + 14);
        int tileH = pad + icon + 1 + tagH + pipH + 2;
        int gap = Math.max(3, Math.round(4 * ss));
        int plate = 5;
        int footH = 13;
        int maxW = Math.max(64, right - 8);
        int cols = Math.min(n, Math.max(1, (maxW - plate * 2) / (tileW + gap)));
        int rows = Math.max(1, (n + cols - 1) / cols);
        L.w = Math.min(maxW, cols * (tileW + gap) - gap + plate * 2);
        L.h = rows * (tileH + gap) - gap + plate + footH + 4;
        L.x = 8;
        L.y = sh - L.h - (sh >= 350 ? 54 : 26);
        if (radar != null) {
            L.y = Math.min(L.y, radar.y + radar.h - L.h - 2);
        }
        if (map != null && !HudLayoutPrefs.placed(HudLayoutPrefs.Piece.STORES)) {
            int nx = map.x + map.w + 6;
            int ny = map.y + map.h - L.h;
            if (ny < 4) ny = map.y;
            if (nx + L.w <= right) {
                L.x = nx;
                L.y = Mth.clamp(ny, 4, Math.max(4, sh - L.h - 4));
            } else {
                L.x = map.x;
                L.y = Math.max(4, map.y - L.h - 4);
            }
        }
        if (HudLayoutPrefs.placed(HudLayoutPrefs.Piece.STORES)) {
            L.x = Mth.clamp(HudLayoutPrefs.posX(HudLayoutPrefs.Piece.STORES), 0, Math.max(0, sw - L.w));
            L.y = Mth.clamp(HudLayoutPrefs.posY(HudLayoutPrefs.Piece.STORES), 0, Math.max(0, sh - L.h));
        }
        last = L;

        if (groups.isEmpty()) {
            return;
        }


        int plateCol = HmdSymbology.withAlpha(0xFF03161A, alpha * 0.62f);
        int pressure = showButtons ? 0 : com.yourname.radaraddon.world.FlightFramePressure.local();
        // Batch separate layers, preserving vanilla lighting and clipping for each live icon.
        g.drawManaged(() -> {
            g.fill(L.x, L.y, L.x + L.w, L.y + L.h, plateCol);
            HmdSymbology.corners(g, L.x, L.y, L.w, L.h, 7,
                    HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.45f));

            for (int i = 0; i < visible.size(); i++) {
                StoresVisuals.Group gp = visible.get(i);
                int col = i % cols;
                int row = i / cols;
                int x = L.x + plate + col * (tileW + gap);
                int y = L.y + 3 + row * (tileH + gap);
                int x1 = x + tileW;
                int y1 = y + tileH;
                boolean on = gp.contains(selected);
                boolean hover = showButtons && mx >= x && mx < x1 && my >= y && my < y1;
                if (on) {
                    g.fill(x, y, x1, y1, HmdSymbology.withAlpha(0xFF1A4A28, alpha * 0.18f));
                } else if (hover) {
                    g.fill(x, y, x1, y1, HmdSymbology.withAlpha(0xFF143820, alpha * 0.12f));
                }
                if (on) {
                    HmdSymbology.corners(g, x, y, tileW, tileH, 6,
                            HmdSymbology.withAlpha(HmdSymbology.WHITE, alpha));
                    int mid = x + tileW / 2;
                    g.fill(mid - 3, y - 3, mid + 4, y + 1, HmdSymbology.withAlpha(HmdSymbology.WHITE, alpha));
                } else if (!gp.loaded()) {
                    HmdSymbology.corners(g, x, y, tileW, tileH, 4,
                            HmdSymbology.withAlpha(HmdSymbology.DIM, alpha * 0.9f));
                } else {
                    g.fill(x, y, x1, y + 1, HmdSymbology.withAlpha(HmdSymbology.DIM, alpha * 0.6f));
                    g.fill(x, y1 - 1, x1, y1, HmdSymbology.withAlpha(HmdSymbology.DIM, alpha * 0.6f));
                }
                L.hits.add(new HudStoresHit(gp.selectIndex(), x, y, x1, y1));
            }
        });
        for (int i = 0; i < visible.size(); i++) {
            StoresVisuals.Group gp = visible.get(i);
            int col = i % cols;
            int row = i / cols;
            int x = L.x + plate + col * (tileW + gap);
            int y = L.y + 3 + row * (tileH + gap);
            int ix = x + (tileW - icon) / 2;
            int iy = y + pad;
            if (pressure == 0 || (pressure == 1 && gp.contains(selected))) {
                StoresVisuals.blitIcon(g, gp.kind(), ix, iy, icon, !gp.loaded());
            } else {
                com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.COMPACT_ICONS);
            }
        }
        g.drawManaged(() -> {
            for (int i = 0; i < visible.size(); i++) {
                StoresVisuals.Group gp = visible.get(i);
                int col = i % cols;
                int row = i / cols;
                int x = L.x + plate + col * (tileW + gap);
                int y = L.y + 3 + row * (tileH + gap);
                int x1 = x + tileW;
                int y1 = y + tileH;
                int colc = colorOf(gp, alpha);
                int iy = y + pad;
                boolean lmur = com.yourname.radaraddon.LaserPodRackScan.isLmurKind(gp.kind());
                if (gp.ammo() > 1 || lmur && gp.loaded()) {
                    String cnt = (lmur ? "×" : "x") + gp.ammo();
                    int cw = Math.round(font.width(cnt) * 0.7f);
                    int bx = x1 - cw - 3;
                    int by = y + 2;
                    HmdSymbology.textScaled(g, font, cnt, bx, by, colc, 0.7f);
                }
                AirbornePylonSnap sample = pylons.get(gp.selectIndex());
                String tag = gp.call() != null && !gp.call().isEmpty() ? gp.call() : sample.hudTag();
                boolean compact = pressure == 2 || (pressure == 1 && !gp.contains(selected));
                StoresVisuals.blitTag(g, font, tag, x + tileW / 2, compact ? iy + icon / 2 : iy + icon + 1, colc);
                StoresLoadGlyphs.draw(g, font, x + 3, y1 - pipH - 1, tileW - 6, pipH, gp.kind(),
                        gp.armingPct(), gp.ready(), gp.tubes(), gp.fuelPct(), gp.fuelTgt(), alpha, false);
            }
        });


        StoresVisuals.Group curG = groups.get(StoresVisuals.groupIndexOf(groups, selected));
        int fy = L.y + L.h - footH - 1;
        g.fill(L.x + 3, fy, L.x + L.w - 3, fy + 1, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.22f));
        String cap = StoresVisuals.caption(curG);
        if (curG.loaded() && curG.armingPct() >= 100
                && com.yourname.radaraddon.LaserPodRackScan.isLmurKind(curG.kind())) {
            cap = "光电弹 ×" + curG.ammo() + "  " + EoHeadAimClient.lmurStatus(feed);
            if (font.width(cap) > L.w - 10) cap = EoHeadAimClient.lmurStatus(feed);
        }
        int capMax = L.w - 10;
        if (font.width(cap) > capMax) {
            while (cap.length() > 1 && font.width(cap + "…") > capMax) {
                cap = cap.substring(0, cap.length() - 1);
            }
            cap = cap + "…";
        }
        HmdSymbology.text(g, font, cap, L.x + 6, fy + 3,
                HmdSymbology.withAlpha(curG.loaded() ? HmdSymbology.PHOS : HmdSymbology.DIM, alpha * 0.95f));
        } finally { com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.STORES_NS,measured); }
    }

    public static boolean contains(int mx, int my) {
        HudStoresLayout L = last;
        return L != null && mx >= L.x && mx < L.x + L.w && my >= L.y && my < L.y + L.h;
    }

    public static boolean click(int mx, int my) {
        HudStoresLayout L = last;
        if (L == null) return false;
        for (HudStoresHit h : L.hits) {
            if (h.contains(mx, my)) {
                select(h.index());
                return true;
            }
        }
        return mx >= L.x && mx < L.x + L.w && my >= L.y && my < L.y + L.h;
    }

    public static void cycle(int dir, int count) {
        if (count <= 0) return;
        select(Math.floorMod(selected + dir, count));
    }

    public static void cycle(int dir, List<AirbornePylonSnap> pylons) {
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        if (groups.isEmpty()) return;
        int gi = StoresVisuals.groupIndexOf(groups, indexIn(pylons));
        gi = Math.floorMod(gi + dir, groups.size());
        select(groups.get(gi).selectIndex());
    }

    private static void snapSelection(List<AirbornePylonSnap> pylons, List<StoresVisuals.Group> groups) {
        if (groups.isEmpty()) return;
        if (selectedRack != null) return;
        if (selected < 0 || selected >= pylons.size() || !groupsContain(groups, selected)) {
            selected = groups.get(0).selectIndex();
        }
    }

    private static boolean groupsContain(List<StoresVisuals.Group> groups, int pylonIndex) {
        for (StoresVisuals.Group g : groups) {
            if (g.contains(pylonIndex)) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        GROUPS.clear();
        lastPylons = List.of();
        lastRadar = null;
        selectedRack = null;
        selected = selectedRail = 0;
        last = null;
    }

    private static int colorOf(StoresVisuals.Group g, float alpha) {
        if (!g.loaded()) return HmdSymbology.withAlpha(HmdSymbology.DIM, alpha);
        byte k = com.yourname.radaraddon.fleet.FleetRackKinds.base(g.kind());
        if (com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(k) || k == 14 || k == 17 || k == 20) {
            return HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
        }
        if (k == 15) return HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
        return HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.85f);
    }
}
