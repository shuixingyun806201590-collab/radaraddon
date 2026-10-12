package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.AircraftBayBlockEntity;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.menu.AircraftBayMenu;
import com.yourname.radaraddon.network.AircraftBayActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class AircraftBayScreen extends AbstractContainerScreen<AircraftBayMenu> {

    private static final int PREVIEW_X = 214;
    private static final int PREVIEW_Y = 38;
    private static final int PREVIEW_W = 152;
    private static final int PREVIEW_H = 132;

    private static final int NEARBY_X = 100;
    private static final int NEARBY_Y0 = 78;
    private static final int NEARBY_ROW_H = 14;
    private static final int NEARBY_MAX = 4;

    private EditBox queryBox;
    private Button storeBtn;
    private Button deployBtn;
    private Button deleteBtn;
    private final Button[] slotBtns = new Button[AircraftBayBlockEntity.SLOTS];
    private int hoverNearby = -1;

    public AircraftBayScreen(AircraftBayMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 380;
        this.imageHeight = 266;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;

        for (int i = 0; i < AircraftBayBlockEntity.SLOTS; i++) {
            final int slot = i;
            slotBtns[i] = addRenderableWidget(new RadarGuiTheme.SelectableButton(
                    x + 12, y + 48 + i * 26, 80, 22,
                    Component.literal(slotLabel(i)),
                    b -> RadarAddonNetwork.INSTANCE.sendToServer(
                            new AircraftBayActionPacket(menu.getBlockPos(),
                                    AircraftBayActionPacket.Action.SELECT, slot)),
                    () -> menu.selectedSlot == slot
            ));
        }

        queryBox = new EditBox(this.font, x + NEARBY_X, y + 48, 102, 16, Component.literal("query"));
        queryBox.setMaxLength(48);
        queryBox.setHint(Component.literal("ID / 名称"));
        queryBox.setValue("");
        queryBox.setTextColor(0xB8E8FF);
        queryBox.setTextColorUneditable(0x6A7A88);
        queryBox.setBordered(true);
        addRenderableWidget(queryBox);

        storeBtn = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                x + 12, y + 158, 80, 20, Component.literal("收纳"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new AircraftBayActionPacket(menu.getBlockPos(),
                                AircraftBayActionPacket.Action.STORE, menu.selectedSlot,
                                queryBox.getValue()))));

        deployBtn = addRenderableWidget(new RadarGuiTheme.StyledButton(
                x + 98, y + 158, 80, 20, Component.literal("放出"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new AircraftBayActionPacket(menu.getBlockPos(),
                                AircraftBayActionPacket.Action.DEPLOY, menu.selectedSlot))));

        deleteBtn = addRenderableWidget(new RadarGuiTheme.StyledButton(
                x + 12, y + 182, 80, 18, Component.literal("删除蓝图"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new AircraftBayActionPacket(menu.getBlockPos(),
                                AircraftBayActionPacket.Action.DELETE, menu.selectedSlot))));

        addRenderableWidget(new RadarGuiTheme.StyledButton(
                x + 98, y + 182, 80, 18, Component.literal("显示范围"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new AircraftBayActionPacket(menu.getBlockPos(),
                                AircraftBayActionPacket.Action.SHOW_VOLUME, 0))));

        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                x + 12, y + 204, 166, 18, Component.literal("附近船 · 48h防回收"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new AircraftBayActionPacket(menu.getBlockPos(),
                                AircraftBayActionPacket.Action.PROTECT_NEARBY, 0))));
    }

    private String slotLabel(int i) {
        AircraftBlueprint bp = menu.clientSlots[i];
        if (bp == null) return "SLOT " + (i + 1);
        return "SLOT " + (i + 1) + " ●";
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtons();
        for (int i = 0; i < slotBtns.length; i++) {
            if (slotBtns[i] != null) {
                AircraftBlueprint bp = menu.clientSlots[i];
                String label = bp == null
                        ? "SLOT " + (i + 1) + "  —"
                        : "SLOT " + (i + 1) + "  " + trim(bp.name, 6);
                slotBtns[i].setMessage(Component.literal(label));
            }
        }
    }

    private void updateButtons() {
        AircraftBlueprint bp = menu.selected();
        boolean hasBp = bp != null;
        boolean hasEmpty = false;
        for (AircraftBlueprint s : menu.clientSlots) {
            if (s == null) { hasEmpty = true; break; }
        }
        if (storeBtn != null) storeBtn.active = hasEmpty;
        if (deployBtn != null) deployBtn.active = hasBp && menu.spaceClear;
        if (deleteBtn != null) deleteBtn.active = hasBp;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (queryBox != null && queryBox.isFocused()) {
            if (key == 256) {
                queryBox.setFocused(false);
                return true;
            }
            return queryBox.keyPressed(key, scan, modifiers) || super.keyPressed(key, scan, modifiers);
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        RadarGuiTheme.drawWindow(g, leftPos, topPos, imageWidth, imageHeight);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        updateButtons();
        hoverNearby = nearbyIndexAt(mx, my);
        renderBackground(g);
        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);

        int x = leftPos;
        int y = topPos;
        RadarGuiTheme.drawTitle(g, font, "飞机库坞  /  AIRCRAFT BAY", x, y, imageWidth);

        // 顶栏状态 chip
        RadarGuiTheme.drawChip(g, font,
                menu.spaceClear ? "放出区 CLEAR" : "放出区 BLOCKED",
                x + 12, y + 20,
                menu.spaceClear ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN);
        RadarGuiTheme.drawChip(g, font,
                "近距 " + menu.nearbyShips.size() + " / 10m",
                x + 118, y + 20,
                menu.nearbyShips.isEmpty() ? RadarGuiTheme.C_MUTED : RadarGuiTheme.C_ACCENT);

        // 左：槽位
        RadarGuiTheme.drawSectionLabel(g, font, "BAY SLOTS", x + 12, y + 34, 80);

        // 中：收纳目标面板
        RadarGuiTheme.drawSectionLabel(g, font, "RECOVER", x + 96, y + 34, 110);
        RadarGuiTheme.drawInsetPanel(g, x + 96, y + 46, 110, 104);
        g.drawString(font, "空=最近 · 点行填入", x + NEARBY_X, y + 66, 0xFF4A5A68, false);

        int ly = y + NEARBY_Y0;
        if (menu.nearbyShips.isEmpty()) {
            g.drawString(font, "附近无 VS 载具", x + NEARBY_X + 2, ly + 8, RadarGuiTheme.C_MUTED, false);
            g.drawString(font, "把飞机开到 10m 内", x + NEARBY_X + 2, ly + 20, 0xFF3A5060, false);
        } else {
            int shown = 0;
            for (BlueprintIO.NearbyShip n : menu.nearbyShips) {
                if (shown >= NEARBY_MAX) break;
                boolean hover = hoverNearby == shown;
                int rowY = ly + shown * NEARBY_ROW_H;
                if (hover) {
                    g.fill(x + NEARBY_X - 2, rowY - 1, x + NEARBY_X + 102, rowY + 12, RadarGuiTheme.C_ROW_HOVER);
                }
                RadarGuiTheme.drawRowAccent(g, x + NEARBY_X - 2, rowY - 1, 12,
                        hover ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM);
                g.drawString(font, "#" + n.id(), x + NEARBY_X + 2, rowY + 1, RadarGuiTheme.C_ACCENT, false);
                g.drawString(font, trim(n.name(), 8), x + NEARBY_X + 36, rowY + 1, RadarGuiTheme.C_TEXT, false);
                g.drawString(font, String.format("%.0fm", n.dist()),
                        x + NEARBY_X + 84, rowY + 1, RadarGuiTheme.C_MUTED, false);
                shown++;
            }
        }

        // 右：俯视预览
        AircraftBlueprint bp = menu.selected();
        RadarGuiTheme.drawSectionLabel(g, font, "TOP VIEW", x + PREVIEW_X - 2, y + PREVIEW_Y - 14, PREVIEW_W + 4);
        paintPreview(g, x + PREVIEW_X, y + PREVIEW_Y, PREVIEW_W, PREVIEW_H, bp);

        // 底栏蓝图信息
        RadarGuiTheme.drawInsetPanel(g, x + 12, y + 226, 186, 28);
        if (bp != null) {
            g.drawString(font, bp.name, x + 18, y + 232, RadarGuiTheme.C_TEXT, false);
            g.drawString(font, String.format("%d×%d×%d  ·  %d blocks",
                            bp.sizeX, bp.sizeY, bp.sizeZ, bp.blockCount),
                    x + 18, y + 242, RadarGuiTheme.C_MUTED, false);
        } else {
            g.drawString(font, "选择空槽 → 输入目标 → 收纳", x + 18, y + 236, RadarGuiTheme.C_MUTED, false);
        }
        g.drawString(font, "本舰不会被收", x + 210, y + 236, 0xFF3A5060, false);
    }

    private int nearbyIndexAt(double mx, double my) {
        int x = leftPos + NEARBY_X;
        int y0 = topPos + NEARBY_Y0;
        int shown = Math.min(NEARBY_MAX, menu.nearbyShips.size());
        for (int i = 0; i < shown; i++) {
            int rowY = y0 + i * NEARBY_ROW_H;
            if (mx >= x - 2 && mx <= x + 102 && my >= rowY - 1 && my <= rowY + 12) return i;
        }
        return -1;
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int idx = nearbyIndexAt(mx, my);
        if (idx >= 0 && idx < menu.nearbyShips.size()) {
            BlueprintIO.NearbyShip n = menu.nearbyShips.get(idx);
            if (queryBox != null) {
                queryBox.setValue(Long.toString(n.id()));
                queryBox.setFocused(true);
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private void paintPreview(GuiGraphics g, int px, int py, int pw, int ph, AircraftBlueprint bp) {
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, RadarGuiTheme.C_SCOPE_FRAME);
        g.fill(px, py, px + pw, py + ph, 0xE0061018);
        RadarGuiTheme.drawBorder(g, px - 2, py - 2, pw + 4, ph + 4, RadarGuiTheme.C_BORDER);
        g.fill(px - 2, py - 2, px + 8, py - 1, RadarGuiTheme.C_ACCENT);

        if (bp == null) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, px, py, pw, ph, "EMPTY SLOT");
            return;
        }
        byte[] bits = bp.previewTop;
        int gw = AircraftBlueprint.PREVIEW_W;
        int gh = AircraftBlueprint.PREVIEW_H;
        if (bits == null || bits.length < AircraftBlueprint.PREVIEW_BYTES) {
            g.drawCenteredString(font, "NO PREVIEW", px + pw / 2, py + ph / 2 - 4, RadarGuiTheme.C_MUTED);
            g.drawCenteredString(font, "重新收纳生成", px + pw / 2, py + ph / 2 + 8, 0xFF3A5060);
            return;
        }

        float mapAspect = (float) gw / (float) gh;
        float panelAspect = (float) pw / (float) ph;
        int drawW, drawH;
        if (mapAspect >= panelAspect) {
            drawW = pw - 10;
            drawH = Math.max(8, Math.round(drawW / mapAspect));
        } else {
            drawH = ph - 10;
            drawW = Math.max(8, Math.round(drawH * mapAspect));
        }
        int ox = px + (pw - drawW) / 2;
        int oy = py + (ph - drawH) / 2;

        for (int gx = 0; gx <= 4; gx++) {
            int lx = ox + gx * drawW / 4;
            g.fill(lx, oy, lx + 1, oy + drawH, RadarGuiTheme.C_GRID);
        }
        for (int gy = 0; gy <= 4; gy++) {
            int ly = oy + gy * drawH / 4;
            g.fill(ox, ly, ox + drawW, ly + 1, RadarGuiTheme.C_GRID);
        }

        for (int c = 0; c < gw; c++) {
            for (int r = 0; r < gh; r++) {
                if (!AircraftBlueprint.getBit(bits, c, r, gw)) continue;
                int x0 = ox + c * drawW / gw;
                int x1 = ox + (c + 1) * drawW / gw;
                int y0 = oy + r * drawH / gh;
                int y1 = oy + (r + 1) * drawH / gh;
                if (x1 <= x0) x1 = x0 + 1;
                if (y1 <= y0) y1 = y0 + 1;

                boolean edge = !AircraftBlueprint.getBit(bits, c - 1, r, gw)
                        || !AircraftBlueprint.getBit(bits, c + 1, r, gw)
                        || !AircraftBlueprint.getBit(bits, c, r - 1, gw)
                        || !AircraftBlueprint.getBit(bits, c, r + 1, gw);

                g.fill(x0, y0, x1, y1, edge ? 0xFFB8FF66 : 0xFF4CB820);
                if (edge) {
                    g.fill(x0, y0, x1, y0 + 1, 0xFFE8FFAA);
                    g.fill(x0, y1 - 1, x1, y1, 0xFFE8FFAA);
                }
            }
        }

        // 角标
        g.drawString(font, "TOP", px + 4, py + ph - 10, 0x6600E5FF, false);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}
}
