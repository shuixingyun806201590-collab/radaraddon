package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineFeedTime;
import com.yourname.radaraddon.magazine.MagazineMountBind;
import com.yourname.radaraddon.magazine.MagazineZone;
import com.yourname.radaraddon.menu.MagazineMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;

/** 弹药库控制室。命中和按钮在这里，画面在 {@link MagazineConsolePainter}。 */
public class MagazineScreen extends AbstractContainerScreen<MagazineMenu> {

    private final MagazineConsoleAnim anim = new MagazineConsoleAnim();

    public MagazineScreen(MagazineMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        int slots = Math.max(1, menu.magSlotCount());
        this.imageWidth = MagazineMenu.WIDTH;
        this.imageHeight = MagazineMenu.windowHeight(slots, menu.layoutMounts);
        this.inventoryLabelX = MagazineMenu.inventoryX();
        this.inventoryLabelY = MagazineMenu.inventoryY(slots, menu.layoutMounts) - 12;
    }

    @Override
    protected void init() {
        int slots = Math.max(1, menu.magSlotCount());
        int consoleH = MagazineMenu.windowHeight(slots, menu.layoutMounts);
        this.imageWidth = Math.max(MagazineMenu.WIDTH, this.width);
        this.imageHeight = Math.max(consoleH, this.height);
        this.inventoryLabelX = MagazineMenu.inventoryX();
        this.inventoryLabelY = MagazineMenu.inventoryY(slots, menu.layoutMounts) - 12;
        super.init();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        RadarGuiTheme.drawWindow(g, x, y, imageWidth, imageHeight);
        RadarGuiTheme.drawScanlines(g, x + 3, y + 28, imageWidth - 6, imageHeight - 32);
        int slots = menu.magSlotCount();
        for (int i = 0; i < slots; i++) {
            paintSlot(g, x + MagazineMenu.slotX(i), y + MagazineMenu.slotY(i));
        }
        int invX = x + MagazineMenu.inventoryX();
        int invY = y + MagazineMenu.inventoryY(slots, menu.layoutMounts);
        RadarGuiTheme.drawInsetPanel(g, invX - 6, invY - 14, 174, 90);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                paintSlot(g, invX + col * 18, invY + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            paintSlot(g, invX + col * 18, invY + 58);
        }
    }

    private static void paintSlot(GuiGraphics g, int sx, int sy) {
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF101820);
        g.fill(sx, sy, sx + 16, sy + 16, 0xFF070C10);
        g.fill(sx, sy, sx + 16, sy + 1, 0x332A4A68);
    }

    private Slot rackSlotAt(double mx, double my) {
        int mag = menu.magSlotCount();
        int racks = menu.rackSlotCount();
        for (int i = 0; i < racks; i++) {
            int x = leftPos + MagazineMenu.rackCellX(i);
            int y = topPos + MagazineMenu.RACK_Y;
            if (mx >= x && mx < x + MagazineMenu.CELL_W && my >= y && my < y + MagazineMenu.RACK_H) {
                int idx = mag + i;
                if (idx >= 0 && idx < menu.slots.size()) return menu.slots.get(idx);
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        anim.held = true;
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            if (MagazineConsolePainter.hitLock(leftPos, topPos, mx, my)) {
                anim.lockHeld = true;
                anim.lockU = MagazineConsolePainter.lockU(leftPos, mx);
                return true;
            }
            int slots = menu.magSlotCount();
            int mounts = menu.layoutMounts;
            if (MagazineConsolePainter.hitBind(leftPos, topPos, slots, mounts, mx, my)) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 400);
                return true;
            }
            if (MagazineConsolePainter.hitValve(leftPos, topPos, slots, mounts, mx, my)) {
                sendEfficiency(mx);
                return true;
            }
            int drop = MagazineConsolePainter.hitDrop(leftPos, topPos, slots, zone(), anim, mx, my);
            if (drop >= 0) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, drop);
                return true;
            }
            int powder = MagazineConsolePainter.hitPowder(leftPos, topPos, slots, mounts, zone(), anim, mx, my);
            if (powder >= 0) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, powder);
                return true;
            }
            int card = MagazineConsolePainter.hitCard(leftPos, topPos, slots, zone(), anim, mx, my);
            if (card >= 0) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, card);
                return true;
            }
            int ship = MagazineConsolePainter.hitShipPanel(leftPos, topPos, imageWidth, imageHeight, mx, my) ? 1 : 0;
            if (ship == 1) {
                anim.shipDrag = true;
                anim.shipPressX = mx;
                anim.shipPressY = my;
                anim.shipDragX = mx;
                anim.shipDragY = my;
                anim.shipPressMount = MagazineConsolePainter.hitShipMount(
                        leftPos, topPos, imageWidth, imageHeight, zone(), anim, mx, my);
                return true;
            }
        }
        if ((button == 0 || button == 1) && !anim.lockHeld) {
            Slot rack = rackSlotAt(mx, my);
            if (rack != null) {
                slotClicked(rack, rack.index, button, hasShiftDown() ? ClickType.QUICK_MOVE : ClickType.PICKUP);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        anim.held = false;
        if (anim.lockHeld && button == 0) {
            anim.lockHeld = false;
            MagazineZone zone = zone();
            boolean locked = zone != null && zone.rack.locked;
            if (minecraft != null && minecraft.gameMode != null) {
                if (!locked && anim.lockU >= 0.85f) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 460);
                } else if (locked && anim.lockU <= 0.15f) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 461);
                }
            }
            return true;
        }
        if (anim.shipDrag && button == 0) {
            anim.shipDrag = false;
            double dx = mx - anim.shipPressX;
            double dy = my - anim.shipPressY;
            if (dx * dx + dy * dy <= 16 && anim.shipPressMount >= 0
                    && minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 480 + anim.shipPressMount);
            }
            anim.shipPressMount = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (anim.lockHeld && button == 0) {
            anim.lockU = MagazineConsolePainter.lockU(leftPos, mx);
            return true;
        }
        if (anim.shipDrag && button == 0) {
            anim.shipPanX += (float) (mx - anim.shipDragX);
            anim.shipPanY += (float) (my - anim.shipDragY);
            anim.shipDragX = mx;
            anim.shipDragY = my;
            return true;
        }
        int slots = menu.magSlotCount();
        if (button == 0 && MagazineConsolePainter.hitValve(leftPos, topPos, slots, menu.layoutMounts, mx, my)) {
            sendEfficiency(mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    private void sendEfficiency(double mx) {
        if (minecraft == null || minecraft.gameMode == null) return;
        int eff = MagazineConsolePainter.valveEff(leftPos, mx);
        MagazineBlockEntity mag = menu.getMagazine();
        if (mag != null && mag.zone() != null) mag.zone().efficiency = eff;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 200 + MagazineFeedTime.clampEfficiency(eff));
    }

    private MagazineZone zone() {
        MagazineBlockEntity mag = menu.getMagazine();
        return mag == null ? null : mag.zone();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        MagazineBlockEntity mag = menu.getMagazine();
        MagazineZone zone = mag == null ? null : mag.zone();
        int fail = 0;
        if (zone != null) {
            for (MagazineMountBind b : zone.mounts) {
                if (b.fail != 0) {
                    fail = b.fail;
                    break;
                }
            }
        }
        anim.observe(zone, fail, mag == null ? 0 : mag.getHp());
        long now = System.currentTimeMillis();
        MagazineConsolePainter.paint(g, font, leftPos, topPos, menu, mag, zone, anim, mouseX, mouseY);
        MagazineConsolePainter.paintShip(g, font, leftPos, topPos, imageWidth, imageHeight, zone, anim, now);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (MagazineConsolePainter.scrollCards(leftPos, topPos, menu.magSlotCount(), zone(), anim, mx, my, delta)) {
            return true;
        }
        if (MagazineConsolePainter.zoomShip(leftPos, topPos, imageWidth, imageHeight, zone(), anim, mx, my, delta)) {
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, "MAGAZINE", 10, 5, RadarGuiTheme.C_ACCENT_DIM, false);
        g.drawString(font, this.title, 10, 14, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, "背包", inventoryLabelX, inventoryLabelY, RadarGuiTheme.C_ACCENT_DIM, false);
    }
}
