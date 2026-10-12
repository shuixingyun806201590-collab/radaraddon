package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.menu.NavalFireComputerMenu;
import com.yourname.radaraddon.navalfc.NavalFcBoard;
import com.yourname.radaraddon.navalfc.NavalFcMission;
import com.yourname.radaraddon.navalfc.NavalFcPlanClick;
import com.yourname.radaraddon.network.NavalFcActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class NavalFireComputerScreen extends AbstractContainerScreen<NavalFireComputerMenu> {

    public static NavalFcBoard board = new NavalFcBoard();

    private int leftX, leftW, rightX, rightW, bodyY, bodyH;
    private int plotX, plotY, plotS;
    private int solH, rhY, rhH, planY, planH;
    private int bankScroll;
    private int selectedContact = -1;
    private NavalFcCicPlot lastPlot;
    private final NavalFcPlotView view = new NavalFcPlotView();
    private boolean panning;
    private boolean plotClick;
    private int panLastX, panLastY;
    private int clickX, clickY;
    private byte planDrag;
    private IffXpdrPanel iff;

    public NavalFireComputerScreen(NavalFireComputerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        this.imageWidth = Math.max(8, this.width - 6);
        this.imageHeight = Math.max(8, this.height - 6);
        super.init();
        int pad = 6;
        bodyY = this.topPos + 20;
        bodyH = this.imageHeight - 44;
        leftW = Mth.clamp(this.imageWidth * 18 / 100, 128, 156);
        rightW = Mth.clamp(this.imageWidth * 28 / 100, 196, 252);
        leftX = this.leftPos + pad;
        rightX = this.leftPos + this.imageWidth - pad - rightW;
        int plotAvailW = Math.max(80, rightX - (leftX + leftW) - 8);
        plotS = Math.min(plotAvailW, Math.max(80, bodyH - 4));
        plotX = leftX + leftW + 4 + Math.max(0, (plotAvailW - plotS) / 2);
        plotY = bodyY + Math.max(0, (bodyH - plotS) / 2);
        /* SOLUTION 单行数字；RH 独立框。不能再挤 52px 让 RNG 盖住弹道标题。 */
        solH = 56;
        rhH = Mth.clamp(bodyH * 18 / 100, 56, 80);
        rhY = bodyY + solH + 6;
        planY = rhY + rhH + 6;
        planH = Math.max(48, bodyY + bodyH - planY);
        view.follow = true;
        WorldMapEngine.INSTANCE.mapOpen = true;
        NavalFcPlanClick.warm();

        int by = this.topPos + this.imageHeight - 20;
        int bh = 14;
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(leftX, by, 40, bh,
                Component.literal("+SHIP"), b -> send(NavalFcBoard.ADD_SHIP)));
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(leftX + 42, by, 40, bh,
                Component.literal("+GPS"), b -> send(NavalFcBoard.ADD_POINT)));
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(leftX + 84, by, 36, bh,
                Component.literal("DES"), b -> send(NavalFcBoard.TAKE_DESIGNATOR)));

        int fx = plotX + Math.max(0, (plotS - 262) / 2);
        this.addRenderableWidget(new NavalFcFirePickle(fx, by, 52, bh,
                Component.literal("FIRE"), b -> send(NavalFcBoard.FIRE)));
        this.addRenderableWidget(new NavalFcTrajKey(fx + 54, by, 60, bh,
                b -> send(NavalFcBoard.TOGGLE_TRAJ)));
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(fx + 116, by, 32, bh,
                Component.literal("CTR"), b -> view.follow = true));
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(fx + 150, by, 36, bh,
                Component.literal("UNDO"), b -> send(NavalFcBoard.UNDO_LEG)));
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(fx + 188, by, 32, bh,
                Component.literal("LNK"), b -> send(NavalFcBoard.TOGGLE_LINK)));
        this.addRenderableWidget(new NavalFcSlewKey(fx + 222, by, 36, bh,
                b -> send(NavalFcBoard.TOGGLE_CIC_SLEW)));
        this.iff = new IffXpdrPanel().create(this.font, this::commitIff);
        this.iff.layout(rightX, by);
        this.addRenderableWidget(this.iff.box);
        this.addRenderableWidget(this.iff.setBtn);
        this.addRenderableWidget(this.iff.clrBtn);
        this.iff.syncFrom(board.iffCode);
    }

    private void commitIff() {
        int code = iff != null ? iff.parseCode() : 0;
        board.iffCode = code;
        sendValue(NavalFcBoard.SET_IFF, code);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (iff != null) {
            iff.syncFrom(board.iffCode);
        }
    }

    private void sendValue(byte op, long value) {
        RadarAddonNetwork.sendToServer(NavalFcActionPacket.ship(menu.getBlockPos(), op, board.selectedId, value));
    }

    private void send(byte op) {
        send(op, board.selectedId);
    }

    private void send(byte op, byte mid) {
        BlockPos pos = menu.getBlockPos();
        long sid = selectedContact >= 0 && selectedContact < board.contacts.size()
                ? board.contacts.get(selectedContact).shipId : board.cueShipId;
        Vec3 p = board.cuePoint;
        if (op == NavalFcBoard.ADD_SHIP) {
            if (selectedContact >= 0 && selectedContact < board.contacts.size()
                    && NavalFcBoard.isDatalinkName(board.contacts.get(selectedContact).name)) {
                return;
            }
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.ship(pos, op, mid, sid));
        } else if (op == NavalFcBoard.TOGGLE_LINK) {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.ship(pos, op, mid, sid));
        } else if (op == NavalFcBoard.ADD_POINT || op == NavalFcBoard.SET_CUE_POINT) {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.point(pos, op, mid, p));
        } else if (op == NavalFcBoard.SELECT_BANK || op == NavalFcBoard.BIND_BANK || op == NavalFcBoard.SET_SHELL) {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.bank(pos, op, mid, board.selectedBank));
        } else if (op == NavalFcBoard.START || op == NavalFcBoard.FIRE || op == NavalFcBoard.NEW) {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.go(pos, op, mid, board.selectedBank, p));
        } else {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.op(pos, op, mid));
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        RenderSystem.disableScissor();
        NavalFcCicPainter.chassis(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        int green = 0;
        for (var b : board.banks) if (b.green) green++;
        String mode = board.footer == null ? "SEMI" : board.footer;
        String cue = "";
        if (board.footer != null) {
            int i = board.footer.indexOf("CUE");
            if (i >= 0) {
                int j = board.footer.indexOf("  GREEN");
                cue = j > i ? board.footer.substring(i, j).trim() : board.footer.substring(i).trim();
            }
        }
        NavalFcCicPainter.masthead(g, this.font, this.leftPos, this.topPos, this.imageWidth,
                "GFC  射击计算机", mode, cue, green, board.banks.size(), true);
        NavalFcCicPainter.drawBanks(g, this.font, leftX, bodyY, leftW, bodyH, board, bankScroll);
        lastPlot = NavalFcCicPainter.drawPlot(g, this.font, plotX, plotY, plotS, board, selectedContact, mx, my, view);
        NavalFcCicPainter.drawSolution(g, this.font, rightX, bodyY, rightW, solH, board);
        NavalFcCicPainter.drawRangeHeight(g, this.font, rightX, rhY, rightW, rhH, board);
        NavalFcCicPainter.drawPlan(g, this.font, rightX, planY, rightW, planH, board);
        if (iff != null) {
            iff.draw(g, this.font, board.iffCode);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return true;
        try {
        if (iff != null && iff.clickDigits(this, mx, my)) {
            return true;
        }
        NavalFcPlanClick hit = NavalFcCicPainter.hitPlan(rightX, planY, rightW, planH, board, mx, my);
        if (hit.kind != NavalFcPlanClick.NONE) {
            if (hit.kind == NavalFcPlanClick.QTY || hit.kind == NavalFcPlanClick.INTERVAL
                    || hit.kind == NavalFcPlanClick.DELAY || hit.kind == NavalFcPlanClick.STAGGER) {
                planDrag = hit.kind;
            }
            applyPlanClick(hit, button == 1);
            return true;
        }
        int footerY = this.topPos + this.imageHeight - 24;
        int row = bodyY + 16;
        List<NavalFcBoard.NavalFcBankView> banks = board.banks;
        for (int i = bankScroll; i < banks.size(); i++) {
            if (row + 52 >= bodyY + bodyH) break;
            if (mx >= leftX && mx < leftX + leftW && my >= row && my < row + 52) {
                board.selectedBank = banks.get(i).pos;
                RadarAddonNetwork.sendToServer(NavalFcActionPacket.bank(
                        menu.getBlockPos(), NavalFcBoard.SELECT_BANK, board.selectedId, banks.get(i).pos));
                if (button == 1) {
                    RadarAddonNetwork.sendToServer(NavalFcActionPacket.bank(
                            menu.getBlockPos(), NavalFcBoard.BIND_BANK, board.selectedId, banks.get(i).pos));
                }
                return true;
            }
            row += 52;
        }
        if (lastPlot != null && lastPlot.contains(mx, my) && my < footerY) {
            NavalFcMission m = board.selected();
            boolean placingB = button == 0 && m != null && m.needsB()
                    && (m.aimB == null || m.aimB.lengthSqr() < 1);
            if (placingB) {
                var worldHit = lastPlot.hitWorld(mx, my);
                if (worldHit != null) {
                    applyMapAim(m, worldHit);
                    return true;
                }
            }
            plotClick = true;
            panning = false;
            clickX = (int) mx;
            clickY = (int) my;
            panLastX = clickX;
            panLastY = (int) my;
            return true;
        }
        return super.mouseClicked(mx, my, button);
        } catch (Throwable t) {
            return true;
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return true;
        try {
        if (planDrag == NavalFcPlanClick.QTY || planDrag == NavalFcPlanClick.INTERVAL
                || planDrag == NavalFcPlanClick.DELAY || planDrag == NavalFcPlanClick.STAGGER) {
            NavalFcPlanClick hit = NavalFcCicPainter.hitPlan(rightX, planY, rightW, planH, board, mx, my);
            if (hit.kind == NavalFcPlanClick.NONE) {
                byte mid = board.selectedId;
                int v = switch (planDrag) {
                    case NavalFcPlanClick.QTY -> NavalFcCicPainter.qtyAt(rightX, rightW, mx);
                    case NavalFcPlanClick.INTERVAL -> NavalFcCicPainter.intervalAt(rightX, rightW, mx);
                    case NavalFcPlanClick.STAGGER -> NavalFcCicPainter.staggerAt(rightX, rightW, mx);
                    default -> NavalFcCicPainter.delayAt(rightX, rightW, mx);
                };
                hit = NavalFcPlanClick.slide(planDrag, mid, v);
            }
            applyPlanClick(hit, false);
            return true;
        }
        if (plotClick && lastPlot != null) {
            NavalFcMission m = board.selected();
            boolean placingB = m != null && m.needsB() && (m.aimB == null || m.aimB.lengthSqr() < 1);
            if (placingB) return true;
            if (!panning && (Math.abs(mx - clickX) > 8 || Math.abs(my - clickY) > 8)) {
                panning = true;
                view.follow = false;
            }
            if (panning) {
                view.panPixels(mx - panLastX, my - panLastY);
                panLastX = (int) mx;
                panLastY = (int) my;
                return true;
            }
        }
        return super.mouseDragged(mx, my, button, dx, dy);
        } catch (Throwable t) {
            return true;
        }
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return true;
        try {
        if (plotClick && !panning && lastPlot != null && lastPlot.contains(mx, my)) {
            NavalFcMission m = board.selected();
            boolean placingB = m != null && m.needsB() && (m.aimB == null || m.aimB.lengthSqr() < 1);
            if (placingB) {
                var worldHit = lastPlot.hitWorld(mx, my);
                if (worldHit != null) applyMapAim(m, worldHit);
            } else {
                int shellId = lastPlot.hitShell(NavalFcPlotFxClient.shellsNow(), mx, my);
                if (shellId != 0) {
                    NavalFcPlotFxClient.selectShell(shellId);
                } else {
                    int contactHit = lastPlot.hitContact(board, mx, my);
                    if (contactHit >= 0) {
                        selectedContact = contactHit;
                        var c = board.contacts.get(contactHit);
                        if (!NavalFcBoard.isDatalinkName(c.name)) {
                            RadarAddonNetwork.sendToServer(NavalFcActionPacket.ship(
                                    menu.getBlockPos(), NavalFcBoard.SET_CUE_SHIP, board.selectedId, c.shipId));
                        }
                    } else if (WorldMapShips.hitOwn(lastPlot.map(), lastPlot.x(), lastPlot.y(),
                            lastPlot.size(), lastPlot.size(), mx, my)) {
                        /* GPS 点在本舰船体上会把落点设成本体，弹打自己。 */
                    } else {
                        var worldHit = lastPlot.hitWorld(mx, my);
                        if (worldHit != null) {
                            if (m != null && m.needsB()) {
                                applyMapAim(m, worldHit);
                            } else {
                                RadarAddonNetwork.sendToServer(NavalFcActionPacket.point(
                                        menu.getBlockPos(), NavalFcBoard.SET_CUE_POINT, board.selectedId, worldHit));
                            }
                        }
                    }
                }
            }
        }
        plotClick = false;
        panning = false;
        planDrag = 0;
        return super.mouseReleased(mx, my, button);
        } catch (Throwable t) {
            plotClick = false;
            panning = false;
            planDrag = 0;
            return true;
        }
    }

    private void applyMapAim(NavalFcMission m, Vec3 worldHit) {
        if (worldHit == null) return;
        if (m != null && m.needsB()) {
            if (!board.cueValid()) {
                board.cuePoint = worldHit;
                board.cueIsShip = false;
                board.cueShipId = 0L;
                RadarAddonNetwork.sendToServer(NavalFcActionPacket.point(
                        menu.getBlockPos(), NavalFcBoard.SET_CUE_POINT, board.selectedId, worldHit));
                return;
            }
            m.aimB = worldHit;
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.point(
                    menu.getBlockPos(), NavalFcBoard.SET_AIM_B, board.selectedId, worldHit));
            return;
        }
        RadarAddonNetwork.sendToServer(NavalFcActionPacket.point(
                menu.getBlockPos(), NavalFcBoard.SET_CUE_POINT, board.selectedId, worldHit));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return true;
        try {
        if (mx >= leftX && mx < leftX + leftW && my >= bodyY && my < bodyY + bodyH) {
            bankScroll = Math.max(0, Math.min(Math.max(0, board.banks.size() - 1),
                    bankScroll - (int) Math.signum(delta)));
            return true;
        }
        if (mx >= rightX && mx < rightX + rightW && my >= planY && my < planY + planH) {
            NavalFcPlanClick hit = NavalFcCicPainter.hitPlan(rightX, planY, rightW, planH, board, mx, my);
            if (hit.kind == NavalFcPlanClick.QTY || hit.kind == NavalFcPlanClick.INTERVAL
                    || hit.kind == NavalFcPlanClick.DELAY || hit.kind == NavalFcPlanClick.STAGGER) {
                hit.abs = false;
                int step = hit.kind == NavalFcPlanClick.QTY ? 1
                        : (hit.kind == NavalFcPlanClick.INTERVAL || hit.kind == NavalFcPlanClick.STAGGER ? 4 : 20);
                hit.delta = (delta > 0 ? 1 : -1) * step;
                applyPlanClick(hit, false);
                return true;
            }
        }
        if (lastPlot != null && lastPlot.contains(mx, my)) {
            view.zoomAt(mx, my, lastPlot.x(), lastPlot.y(), lastPlot.size(), delta > 0 ? 1.28 : 0.78);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
        } catch (Throwable t) {
            return true;
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return;
        RenderSystem.disableScissor();
        this.renderBackground(g);
        super.render(g, mx, my, partial);
        this.renderTooltip(g, mx, my);
        WorldMapApi.restoreGuiAfterBlit();
    }

    @Override
    public void removed() {
        RenderSystem.disableScissor();
        WorldMapEngine.INSTANCE.mapOpen = false;
        NavalFcPlotFxClient.clear();
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        super.removed();
    }

    private void applyPlanClick(NavalFcPlanClick hit, boolean right) {
        if (hit == null || hit.kind == NavalFcPlanClick.NONE) return;
        NavalFcMission m = board.get(hit.missionId);
        if (m == null) m = board.selected();
        switch (hit.kind) {
            case NavalFcPlanClick.SELECT -> {
                board.selectedId = hit.missionId;
                RadarAddonNetwork.sendToServer(NavalFcActionPacket.op(
                        menu.getBlockPos(), NavalFcBoard.SELECT, hit.missionId));
            }
            case NavalFcPlanClick.QTY -> {
                if (hit.abs) {
                    int next = Mth.clamp(hit.delta, 1, NavalFcMission.MAX_QTY);
                    if (m != null) m.qty = next;
                    sendValue(NavalFcBoard.SET_QTY, next);
                    break;
                }
                int d = right ? -Math.abs(hit.delta == 0 ? 1 : hit.delta) : hit.delta;
                int next = Mth.clamp((m == null ? 1 : m.qty) + d, 1, NavalFcMission.MAX_QTY);
                if (m != null) m.qty = next;
                sendValue(NavalFcBoard.SET_QTY, next);
            }
            case NavalFcPlanClick.INTERVAL -> {
                if (hit.abs) {
                    int next = Mth.clamp(hit.delta, 1, 400);
                    if (m != null) m.intervalTicks = next;
                    sendValue(NavalFcBoard.SET_INTERVAL, next);
                    break;
                }
                int d = right ? -Math.abs(hit.delta == 0 ? 2 : hit.delta) : hit.delta;
                int next = Mth.clamp((m == null ? 10 : m.intervalTicks) + d, 1, 400);
                if (m != null) m.intervalTicks = next;
                sendValue(NavalFcBoard.SET_INTERVAL, next);
            }
            case NavalFcPlanClick.DELAY -> {
                if (hit.abs) {
                    int next = Mth.clamp(hit.delta, 0, 1200);
                    if (m != null) m.delayTicks = next;
                    sendValue(NavalFcBoard.SET_DELAY, next);
                    break;
                }
                int d = right ? -Math.abs(hit.delta == 0 ? 20 : hit.delta) : hit.delta;
                int next = Mth.clamp((m == null ? 0 : m.delayTicks) + d, 0, 1200);
                if (m != null) m.delayTicks = next;
                sendValue(NavalFcBoard.SET_DELAY, next);
            }
            case NavalFcPlanClick.CREEP -> {
                NavalFcMission mm = board.get(hit.missionId);
                if (mm == null) mm = board.selected();
                byte next = (mm != null && mm.pattern == NavalFcMission.PATTERN_CREEP)
                        ? NavalFcMission.PATTERN_POINT : NavalFcMission.PATTERN_CREEP;
                if (mm != null) {
                    mm.setPattern(next);
                    if (!mm.needsB()) mm.aimB = Vec3.ZERO;
                }
                sendValue(NavalFcBoard.SET_PATTERN, next);
            }
            case NavalFcPlanClick.BOX -> {
                NavalFcMission mm = board.get(hit.missionId);
                if (mm == null) mm = board.selected();
                byte next = (mm != null && mm.pattern == NavalFcMission.PATTERN_BOX)
                        ? NavalFcMission.PATTERN_POINT : NavalFcMission.PATTERN_BOX;
                if (mm != null) {
                    mm.setPattern(next);
                    if (!mm.needsB()) mm.aimB = Vec3.ZERO;
                }
                sendValue(NavalFcBoard.SET_PATTERN, next);
            }
            case NavalFcPlanClick.CANCEL -> send(NavalFcBoard.CANCEL, hit.missionId);
            case NavalFcPlanClick.BANK -> {
                if (hit.delta >= 0 && hit.delta < board.banks.size()) {
                    board.selectedBank = board.banks.get(hit.delta).pos;
                    RadarAddonNetwork.sendToServer(NavalFcActionPacket.bank(
                            menu.getBlockPos(), NavalFcBoard.SELECT_BANK, board.selectedId, board.selectedBank));
                }
            }
            case NavalFcPlanClick.TOOL_NEW -> send(NavalFcBoard.NEW);
            case NavalFcPlanClick.TOOL_GO -> {
                if (hit.missionId != 0) board.selectedId = hit.missionId;
                send(NavalFcBoard.START, hit.missionId != 0 ? hit.missionId : board.selectedId);
            }
            case NavalFcPlanClick.TOOL_PAU -> send(NavalFcBoard.PAUSE, hit.missionId);
            case NavalFcPlanClick.TOOL_DEL -> send(NavalFcBoard.DELETE, hit.missionId);
            case NavalFcPlanClick.TOOL_AUTO -> send(NavalFcBoard.TOGGLE_AUTO, hit.missionId);
            case NavalFcPlanClick.TRAJ -> {
                boolean wantHigh = hit.delta != 0;
                if (board.highAngle == wantHigh) break;
                board.highAngle = wantHigh;
                send(NavalFcBoard.TOGGLE_TRAJ);
            }
            case NavalFcPlanClick.SALVO -> {
                if (m != null) m.salvo = true;
                sendValue(NavalFcBoard.SET_SALVO, 1);
            }
            case NavalFcPlanClick.RIPPLE -> {
                if (m != null) m.salvo = false;
                sendValue(NavalFcBoard.SET_SALVO, 0);
            }
            case NavalFcPlanClick.STAGGER -> {
                if (hit.abs) {
                    int next = Mth.clamp(hit.delta, 0, 400);
                    if (m != null) m.staggerTicks = next;
                    sendValue(NavalFcBoard.SET_STAGGER, next);
                    break;
                }
                int d = right ? -Math.abs(hit.delta == 0 ? 4 : hit.delta) : hit.delta;
                int next = Mth.clamp((m == null ? 20 : m.staggerTicks) + d, 0, 400);
                if (m != null) m.staggerTicks = next;
                sendValue(NavalFcBoard.SET_STAGGER, next);
            }
            case NavalFcPlanClick.PYLON_ALL -> {
                if (m != null) m.pylons.clear();
                RadarAddonNetwork.sendToServer(NavalFcActionPacket.bank(
                        menu.getBlockPos(), NavalFcBoard.TOGGLE_PYLON, board.selectedId, BlockPos.ZERO));
            }
            case NavalFcPlanClick.PYLON -> {
                NavalFcBoard.NavalFcBankView bank = null;
                if (board.selectedBank != null) {
                    for (var b : board.banks) {
                        if (b.pos.equals(board.selectedBank)) {
                            bank = b;
                            break;
                        }
                    }
                }
                if (bank == null && !board.banks.isEmpty()) bank = board.banks.get(0);
                if (bank == null || hit.delta < 0 || hit.delta >= bank.pylons.size()) break;
                var py = bank.pylons.get(hit.delta);
                if (m != null) {
                    java.util.List<BlockPos> known = new java.util.ArrayList<>();
                    for (var p : bank.pylons) {
                        if (p.pos != null) known.add(p.pos);
                    }
                    m.togglePylon(py.pos, known);
                }
                RadarAddonNetwork.sendToServer(NavalFcActionPacket.bank(
                        menu.getBlockPos(), NavalFcBoard.TOGGLE_PYLON, board.selectedId, py.pos));
            }
            default -> {
            }
        }
    }
}
