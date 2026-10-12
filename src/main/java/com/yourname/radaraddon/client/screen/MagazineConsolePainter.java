package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineAmmoSize;
import com.yourname.radaraddon.magazine.MagazineFeedTime;
import com.yourname.radaraddon.magazine.MagazineFuzeRead;
import com.yourname.radaraddon.magazine.MagazineMountBind;
import com.yourname.radaraddon.magazine.MagazineReadyRack;
import com.yourname.radaraddon.magazine.MagazineShipSide;
import com.yourname.radaraddon.magazine.MagazineZone;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.menu.MagazineMenu;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** 弹药库控制室的每帧绘制。顶层类，不挂在 Screen 里面。 */
public final class MagazineConsolePainter {

    private static final int ROUND_LEN = 90;
    private static final int MINI_LEN = 20;
    /** 托架在闩后，炮管在前。弹体短于炮管，进闩只改位置。 */
    private static final int TRAY = 22;
    private static final int BREECH_W = 34;
    private static final int BARREL_LEN = 128;
    private static final int SHELL_LEN = 62;

    private MagazineConsolePainter() {}

    public static void paint(GuiGraphics g, Font font, int left, int top, MagazineMenu menu,
                             MagazineBlockEntity mag, MagazineZone zone, MagazineConsoleAnim anim,
                             int mouseX, int mouseY) {
        if (mag == null) return;
        int slots = menu.magSlotCount();
        float ratio = mag.getHp() / (float) Math.max(1, mag.getMaxHp());
        int eff = zone == null ? 40 : zone.efficiency;
        int cook = eff;
        boolean hot = cook >= 40 || eff >= 70;
        long now = System.currentTimeMillis();
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / (hot ? 180.0 : 420.0));

        paintHeader(g, font, left, top, menuHeight(menu), mag, ratio, hot, pulse, anim);
        if (zone != null && (zone.burning || zone.fuseTicks > 0)) {
            int a = (int) (40 + 50 * pulse);
            g.fill(left + 2, top + 2, left + MagazineMenu.WIDTH - 2, top + menuHeight(menu), (a << 24) | 0xE05040);
            if (zone.fuseTicks > 0) {
                g.drawString(font, "引信 " + (zone.fuseTicks / 20) + "秒", left + 150, top + 8, RadarGuiTheme.C_WARN, false);
            }
        }
        MagazineMountBind focus = focus(zone);
        int shake = anim == null ? 0 : anim.shakeX();
        g.pose().pushPose();
        g.pose().translate(shake, 0, 0);
        paintPlate(g, font, left, top, zone, focus, anim, now, mouseX, mouseY);
        paintBelt(g, font, left, top, menu, zone, focus, anim, now, mouseX, mouseY);
        paintStrips(g, font, left, top, slots, zone, eff, anim, mouseX, mouseY, now);
        g.pose().popPose();
        paintValve(g, font, left, top, slots, menu.layoutMounts, eff, cook, hot, tripText(zone, focus, eff), mouseX, mouseY);
    }

    private static int menuHeight(MagazineMenu menu) {
        return MagazineMenu.windowHeight(menu.magSlotCount(), menu.layoutMounts);
    }

    private static void paintPlate(GuiGraphics g, Font font, int left, int top, MagazineZone zone,
                                   MagazineMountBind focus, MagazineConsoleAnim anim, long now,
                                   int mouseX, int mouseY) {
        int x = left + 14;
        int y = top + MagazineMenu.PLATE_Y;
        int w = MagazineMenu.WIDTH - 28;
        int h = MagazineMenu.PLATE_H;
        RadarGuiTheme.drawInsetPanel(g, x, y, w, h);
        RadarGuiTheme.drawCornerBrackets(g, x, y, w, h, RadarGuiTheme.C_ACCENT, 8);
        int hover = beltHover(left, top, mouseX, mouseY);
        ItemStack shown = shownRound(zone, focus, hover);
        boolean ghost = hover >= 0 && zone != null && zone.rack.ghost(hover);
        boolean empty = shown.isEmpty();
        int mid = y + 36;
        float feed = feedU(zone, focus, anim);
        boolean qf = focus != null && focus.quickfire;
        boolean loadingNow = loading(focus);
        boolean hoisting = focus != null && focus.phase == MagazineMountBind.HOIST;
        boolean ramming = focus != null && focus.phase == MagazineMountBind.RAM;
        boolean arcing = loadingNow && feed < 0.25f;
        boolean pushing = loadingNow && feed >= 0.25f && feed < 0.55f;
        boolean inBore = focus != null && (focus.shellInBore || focus.boreFull);
        float slide = slideFromFeed(feed);
        int mouth = mouthX(x);
        int base = roundBase(x, qf, slide);
        int len = drawnLen(qf);
        boolean seating = loadingNow && feed > 0.62f && feed < 0.75f;
        barrel(g, mouth, mid, BARREL_LEN);
        tray(g, x + 2, mid, TRAY - 4);
        float open = wedgeFromFeed(feed);
        slideWedge(g, breechX(x), mid - 29, BREECH_W, 58, mid, open, RadarGuiTheme.C_ACCENT);
        if (pushing) {
            int tail = x + 2;
            pistonLine(g, tail, mid, Math.max(4, base - tail - 2), feed * 8f, RadarGuiTheme.C_ACCENT);
            for (int i = 0; i < 3; i++) {
                int yy = mid - 6 + i * 6;
                int x1 = base - 4;
                line(g, x1 - 14 - i * 4, yy, x1 - 3, yy, 0x663CFF6A);
            }
        }
        if (ramming && !qf && !empty && feed >= 0.75f) {
            int bags = Math.max(1, Math.min(4, chargeOf(zone, focus)));
            boolean damp = dampOf(zone, focus);
            int pocket = Math.max(8, base - mouth - 4);
            float ram = clamp01((feed - 0.75f) / 0.25f);
            for (int i = 0; i < bags; i++) {
                float local = clamp01((ram - i * 0.16f) / 0.5f);
                int bx = x + 4 + Math.round(ease(local) * Math.max(0, mouth + pocket - (x + 4) - 10 - i * 9));
                powderBag(g, bx, mid, damp && i == bags - 1, local > 0.82f);
            }
        }
        if (seating) {
            float impact = (float) Math.sin(clamp01((feed - 0.62f) / 0.13f) * (float) Math.PI);
            int alpha = 30 + Math.round(70f * impact);
            int glowEnd = Math.min(mouth + BARREL_LEN - 8, base + len + 4);
            g.fill(mouth + 2, mid - 9, glowEnd, mid + 9, (alpha << 24) | 0x3CFF6A);
        }
        if (!arcing && !empty) {
            if (qf) {
                int lit = chargeLit(chargeOf(zone, focus), true, feed, loadingNow);
                boolean primer = inBore && !hoisting;
                cartridge(g, base, mid, Math.max(1, chargeOf(zone, focus)), lit, dampOf(zone, focus), primer,
                        ghost ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT);
            } else {
                sideShell(g, base, mid, SHELL_LEN, shown, ghost);
            }
        }
        if (open > 0.04f) extractors(g, mouth - 2, mid, open);
        if (loadingNow && feed > 0.55f && feed < 0.75f) chevron(g, mouth + 4, mid - 22);
        if (seating) {
            float impact = (float) Math.sin(clamp01((feed - 0.62f) / 0.13f) * (float) Math.PI);
            burst(g, base + len - 4, mid, impact * 10f, RadarGuiTheme.C_ACCENT);
        }
        if (!loadingNow && !empty) {
            int boreStart = base + len + 6;
            int boreEnd = mouth + BARREL_LEN - 16;
            if (boreEnd > boreStart + 8) {
                float sweep = (now % 1600L) / 1600f;
                int span = boreEnd - boreStart;
                int sx = boreStart + Math.round(sweep * span);
                line(g, sx, mid - 8, sx + 6, mid - 3, 0xAA3CFF6A);
                line(g, sx, mid + 8, sx + 6, mid + 3, 0xAA3CFF6A);
                int sx2 = boreStart + Math.round(((sweep + 0.5f) % 1f) * span);
                line(g, sx2, mid - 8, sx2 + 6, mid - 3, 0x553CFF6A);
                line(g, sx2, mid + 8, sx2 + 6, mid + 3, 0x553CFF6A);
            }
        }
        if (qf && inBore && !hoisting) {
            g.drawString(font, "定装", breechX(x), mid + 32, RadarGuiTheme.C_ACCENT, false);
        }
        int mountNo = 1;
        if (zone != null && focus != null) {
            int at = zone.mounts.indexOf(focus);
            if (at >= 0) mountNo = at + 1;
        }
        int dx = x + 196;
        g.drawString(font, "炮 " + mountNo, dx, y + 74, RadarGuiTheme.C_ACCENT_DIM, false);
        if (empty) {
            g.drawString(font, "把弹头拖到弹带", dx, y + 28, RadarGuiTheme.C_ACCENT_DIM, false);
        } else {
            int lineY = y + 8;
            if (hover >= 0) {
                g.drawString(font, "第 " + (hover + 1) + " 发", dx, lineY,
                        ghost ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT, false);
                lineY += 12;
            }
            MagazineFuzeRead fuze = MagazineFuzeRead.of(shown);
            String fuzeLine = fuze.detail.isEmpty() ? fuze.name : fuze.name + "  " + fuze.detail;
            g.drawString(font, fitWidth(font, fuzeLine, w - 200), dx, lineY, RadarGuiTheme.C_ACCENT_DIM, false);
        }
        paintBeats(g, font, x + 8, y + h - 16, zone, focus, anim, now);
    }

    private static void partCallouts(GuiGraphics g, Font font, int x, int mid, int len, ItemStack stack, boolean quiet) {
        int nose = Math.round(len * noseFrac(stack));
        int body = Math.max(4, len - nose);
        int band = x + Math.round(len * 0.15f);
        int color = quiet ? 0x553CFF6A : RadarGuiTheme.C_ACCENT_DIM;
        line(g, x + len - 2, mid - 8, x + len - 2, mid - 18, color);
        line(g, x + body - 4, mid - 8, x + body - 4, mid - 18, color);
        line(g, band, mid + 8, band, mid + 16, color);
        line(g, x + 2, mid + 6, x + 2, mid + 16, color);
        if (quiet) return;
        g.drawString(font, "引信", x + len - 12, mid - 28, color, false);
        g.drawString(font, "尖拱", x + body - 16, mid - 28, color, false);
        g.drawString(font, "弹带", band - 6, mid + 18, color, false);
        g.drawString(font, "底", x - 8, mid + 18, color, false);
    }

    private static float noseFrac(ItemStack stack) {
        String path = pathOf(stack);
        if (path.contains("he") || path.contains("explosive") || path.contains("shrapnel")) return 0.16f;
        if (path.contains("ap") || path.contains("shot")) return 0.36f;
        return 0.24f;
    }

    private static void powderBag(GuiGraphics g, int x, int mid, boolean damp, boolean lit) {
        int color = lit ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        int top = mid - 6;
        int bot = mid + 6;
        int right = x + 8;
        if (damp) {
            RadarGuiTheme.drawDashedLine(g, x, top, right, top, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, x, bot, right, bot, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, x, top, x, bot, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, right, top, right, bot, color, 2, 2);
        } else {
            line(g, x, top, right, top, color);
            line(g, x, bot, right, bot, color);
            line(g, x, top, x, bot, color);
            line(g, right, top, right, bot, color);
        }
        if (lit) line(g, x + 2, mid, right - 2, mid, color);
    }

    /** 整轮装填的画面进度。扬弹占前 70%，送药占后 30%，和真实时长同一条。 */
    private static float feedU(MagazineZone zone, MagazineMountBind focus, MagazineConsoleAnim anim) {
        if (focus == null) return 0f;
        float local = plateBeat(zone, focus, anim);
        if (focus.phase == MagazineMountBind.HOIST) return clamp01(local) * 0.70f;
        if (focus.phase == MagazineMountBind.RAM) return 0.70f + clamp01(local) * 0.30f;
        if (focus.shellInBore || focus.boreFull) return 1f;
        return 0f;
    }

    private static boolean loading(MagazineMountBind focus) {
        return focus != null
                && (focus.phase == MagazineMountBind.HOIST || focus.phase == MagazineMountBind.RAM);
    }

    private static float slideFromFeed(float u) {
        if (u < 0.25f) return 0f;
        if (u < 0.55f) return ease((u - 0.25f) / 0.30f);
        return 1f;
    }

    private static float wedgeFromFeed(float u) {
        if (u <= 0.001f || u >= 0.75f) return 0f;
        if (u < 0.55f) return 1f;
        float t = (u - 0.55f) / 0.20f;
        if (t < 0.62f) return 1f - ease(t / 0.62f);
        return 0.22f * (float) Math.sin((t - 0.62f) / 0.38f * (float) Math.PI);
    }

    private static int chargeLit(int charge, boolean qf, float u, boolean loadingNow) {
        int n = Math.max(0, charge);
        if (!loadingNow) return n;
        if (qf) {
            if (u < 0.55f) return 0;
            return (int) Math.ceil(clamp01((u - 0.55f) / 0.20f) * n);
        }
        if (u < 0.75f) return 0;
        return (int) Math.ceil(ease(clamp01((u - 0.75f) / 0.25f)) * n);
    }

    private static float plateBeat(MagazineZone zone, MagazineMountBind focus, MagazineConsoleAnim anim) {
        if (focus == null || focus.phaseNeed <= 0) return 0f;
        int idx = 0;
        if (zone != null) {
            int at = zone.mounts.indexOf(focus);
            if (at > 0) idx = at;
        }
        if (anim == null) return Math.min(1f, focus.phaseTicks / (float) focus.phaseNeed);
        return anim.beat(idx, focus.phase, focus.phaseTicks, focus.phaseNeed);
    }

    private static int breechX(int panelX) {
        return panelX + TRAY;
    }

    private static int mouthX(int panelX) {
        return breechX(panelX) + BREECH_W;
    }

    /** 速射是整发药筒，螺闩是弹头。两种长度都短于炮管。 */
    private static int drawnLen(boolean qf) {
        return qf ? 64 : SHELL_LEN;
    }

    private static float slideOf(boolean hoisting, boolean ramming, boolean inBore, float beat) {
        if (hoisting && beat >= 0.30f) {
            return beat < 0.72f ? ease((beat - 0.30f) / 0.42f) : 1f;
        }
        if (ramming || inBore) return 1f;
        return 1f;
    }

    /** 起点在闩后托架上，终点在膛内，弹尖离炮口还有一段。 */
    private static int roundBase(int panelX, boolean qf, float slide) {
        int mouth = mouthX(panelX);
        int seated = qf ? mouth + 8 : mouth + 36;
        int limit = mouth + BARREL_LEN - drawnLen(qf) - 16;
        if (seated > limit) seated = limit;
        int start = breechX(panelX) - 6;
        if (start > seated) start = seated;
        return start + Math.round(clamp01(slide) * (seated - start));
    }

    private static float wedgeOpen(boolean qf, boolean hoisting, boolean ramming, float beat) {
        if (hoisting) {
            if (beat < 0.72f) return 1f;
            float t = clamp01((beat - 0.72f) / 0.28f);
            if (t < 0.62f) return 1f - ease(t / 0.62f);
            return 0.22f * (float) Math.sin((t - 0.62f) / 0.38f * Math.PI);
        }
        if (!qf && ramming) {
            if (beat < 0.82f) return 1f;
            float t = clamp01((beat - 0.82f) / 0.18f);
            if (t < 0.65f) return 1f - ease(t / 0.65f);
            return 0.2f * (float) Math.sin((t - 0.65f) / 0.35f * Math.PI);
        }
        return 0f;
    }

    private static int chargeTicks(int charge, boolean qf, boolean hoisting, boolean ramming, float beat) {
        if (qf && hoisting) {
            if (beat <= 0.50f) return 0;
            return (int) Math.ceil(Math.min(1f, (beat - 0.50f) / 0.22f) * charge);
        }
        if (!qf && ramming) return (int) Math.ceil(ease(beat) * charge);
        return charge;
    }

    private static void plateWedge(GuiGraphics g, int x, int top, float open) {
        int color = open > 0.2f ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        int h = 28;
        int w = 22;
        int drop = Math.round(clamp01(open) * 8f);
        int gap = 4 + drop;
        line(g, x, top, x + w, top, color);
        line(g, x, top + h, x + w, top + h, color);
        line(g, x, top, x, top + h, color);
        line(g, x + w, top, x + w, top + h / 2 - gap, color);
        line(g, x + w, top + h / 2 + gap, x + w, top + h, color);
        int by = top + 4 + drop;
        int bh = 12;
        line(g, x + 4, by, x + w - 6, by, color);
        line(g, x + 4, by + bh, x + w - 2, by + bh, color);
        line(g, x + 4, by, x + 4, by + bh, color);
        line(g, x + w - 6, by, x + w - 2, by + bh, color);
        RadarGuiTheme.drawCircle(g, x + 8, by + bh / 2, 2, color);
    }

    private static void plateExtractors(GuiGraphics g, int mouth, int mid, float open) {
        int spread = Math.round(clamp01(open) * 6f);
        line(g, mouth, mid - 6 - spread, mouth + 7, mid - 3 - spread / 2, RadarGuiTheme.C_ACCENT);
        line(g, mouth, mid + 6 + spread, mouth + 7, mid + 3 + spread / 2, RadarGuiTheme.C_ACCENT);
    }

    private static void wedgeMark(GuiGraphics g, int x, int y) {
        int color = RadarGuiTheme.C_ACCENT_DIM;
        line(g, x, y, x + 22, y, color);
        line(g, x, y + 28, x + 22, y + 28, color);
        line(g, x, y, x, y + 28, color);
        line(g, x + 22, y, x + 22, y + 8, color);
        line(g, x + 22, y + 20, x + 22, y + 28, color);
        line(g, x + 8, y + 4, x + 8, y + 24, color);
    }

    private static void paintBeats(GuiGraphics g, Font font, int x, int y, MagazineZone zone,
                                   MagazineMountBind focus, MagazineConsoleAnim anim, long now) {
        String[] names = {"取弹", "扬弹", "进闩", "送药"};
        int active = beatIndex(zone, focus, anim);
        boolean settled = settledBore(focus);
        for (int i = 0; i < names.length; i++) {
            int bx = x + i * 36;
            int color = i == active ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
            g.drawString(font, names[i], bx, y, color, false);
            if (i == active) line(g, bx, y + 9, bx + font.width(names[i]), y + 9, color);
        }
        String sec = focus != null && focus.quickfire && focus.phase == MagazineMountBind.RAM
                ? "定装"
                : (focus != null && focus.fail == 1 ? "未接通" : (settled ? "待发" : secondsOf(zone, focus)));
        g.drawString(font, sec, x + 150, y, RadarGuiTheme.C_ACCENT, false);
        if (settled) line(g, x + 150, y + 9, x + 150 + font.width(sec), y + 9, RadarGuiTheme.C_ACCENT);
    }

    /** 药室里已经有弹、装填停了。节拍不再停在进闩上。 */
    private static boolean settledBore(MagazineMountBind focus) {
        if (focus == null || focus.fail == 1) return false;
        if (focus.phase == MagazineMountBind.HOIST || focus.phase == MagazineMountBind.RAM) return false;
        return focus.shellInBore || focus.boreFull;
    }

    private static int beatIndex(MagazineZone zone, MagazineMountBind focus, MagazineConsoleAnim anim) {
        if (focus == null) return -1;
        if (loading(focus)) {
            float u = feedU(zone, focus, anim);
            if (u < 0.25f) return 0;
            if (u < 0.55f) return 1;
            if (u < 0.75f) return 2;
            return 3;
        }
        if (settledBore(focus)) return -1;
        return 0;
    }

    private static void paintBelt(GuiGraphics g, Font font, int left, int top, MagazineMenu menu,
                                  MagazineZone zone, MagazineMountBind focus, MagazineConsoleAnim anim, long now,
                                  int mouseX, int mouseY) {
        int y = top + MagazineMenu.BELT_Y;
        float feed = feedU(zone, focus, anim);
        boolean loadingNow = loading(focus);
        boolean hoisting = focus != null && focus.phase == MagazineMountBind.HOIST;
        boolean picking = loadingNow && feed < 0.25f;
        boolean shifting = picking || (anim != null && now < anim.shiftUntil && !loadingNow);
        float u = picking
                ? ease(feed / 0.25f)
                : (shifting ? ease(1f - (anim.shiftUntil - now) / (float) MagazineConsoleAnim.SHIFT_MS) : 1f);
        ItemStack carried = menu.getCarried();
        boolean carrying = MagazineReadyRack.isShell(carried);
        boolean blink = (now / 140L) % 2L == 0L;
        boolean locked = zone != null && zone.rack.locked;
        int cycle = zone == null ? 0 : zone.rack.cycleLen;
        int hover = beltHover(left, top, mouseX, mouseY);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
            ItemStack stack = zone == null ? ItemStack.EMPTY : zone.rack.shells.getStackInSlot(i);
            if (!stack.isEmpty()) {
                int cx = left + MagazineMenu.rackCellX(i);
                g.fill(cx, y, cx + MagazineMenu.CELL_W - 1, y + MagazineMenu.BELT_H, 0xFF030806);
            }
        }
        g.enableScissor(left + 10, y, left + MagazineMenu.WIDTH - 8, top + MagazineMenu.SLOT_Y + 18);
        int[] xs = new int[MagazineReadyRack.COUNT];
        for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
            ItemStack stack = ItemStack.EMPTY;
            boolean ghost = false;
            if (zone != null) {
                stack = zone.rack.shells.getStackInSlot(i);
                ghost = stack.isEmpty() && zone.rack.ghost(i);
                if (ghost) stack = zone.rack.wanted(i);
            }
            boolean rising = !hoisting && anim != null && now < anim.riseUntil[i] && !stack.isEmpty();
            boolean feeding = picking && i == MagazineReadyRack.COUNT - 1 && !stack.isEmpty()
                    && anim != null && anim.shiftShell != null && !anim.shiftShell.isEmpty();
            float index = shifting ? i + (1f - u) : i;
            int x = left + 14 + Math.round(index * MagazineMenu.CELL_W);
            xs[i] = x;
            int cradleY = y + 4;
            int shellY = cradleY;
            if (shifting && u < 0.22f && i == 0) {
                int dip = Math.round((1f - u / 0.22f) * 4f);
                cradleY += dip;
                shellY += dip;
            }
            if (feeding || rising) {
                float ru = feeding ? u : ease(1f - (anim.riseUntil[i] - now) / (float) MagazineConsoleAnim.SHIFT_MS);
                int from = top + MagazineMenu.SLOT_Y + 4;
                shellY = from + Math.round((cradleY - from) * ru);
            }
            boolean empty = stack.isEmpty();
            boolean dim = locked && cycle > 0 && i >= cycle;
            int frame = hover == i ? RadarGuiTheme.C_ACCENT
                    : (empty && carrying && blink ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM);
            cradle(g, x + 1, cradleY, MagazineMenu.CELL_W - 4, MagazineMenu.BELT_H - 8, frame);
            if (!empty) {
                beltRound(g, x + 6, shellY + 14, stack, ghost || dim);
                if (!rising) {
                    String marks = kindMark(stack) + fuzeMark(stack);
                    if (ghost) marks = marks + "缺";
                    g.drawString(font, fitWidth(font, marks, MagazineMenu.CELL_W - 6), x + 2, cradleY + 22,
                            ghost ? RadarGuiTheme.C_WARN : (dim ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT), false);
                }
            }
        }
        int lag = shifting ? Math.round((1f - u) * MagazineMenu.CELL_W * 0.5f) : 0;
        int sag = shifting ? Math.round((float) Math.sin(u * Math.PI) * 6f) : 1;
        int hot = (int) ((now / 160L) % Math.max(1, MagazineReadyRack.COUNT - 1));
        for (int i = 0; i < MagazineReadyRack.COUNT - 1; i++) {
            beltChain(g, xs[i] + MagazineMenu.CELL_W - 4 + lag, xs[i + 1] + 1 + lag, y + 18, sag, i == hot);
        }
        g.disableScissor();
        if (!hoisting && shifting && anim != null && anim.shiftShell != null && !anim.shiftShell.isEmpty() && u < 0.72f) {
            kickShell(g, left + MagazineMenu.rackCellX(0) + 8, y + 16, u, anim.shiftShell);
            if (u < 0.28f) burst(g, left + MagazineMenu.rackCellX(0) + 16, y + 16, (0.28f - u) * 18f, RadarGuiTheme.C_ACCENT);
        }
        for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
            boolean dim = locked && cycle > 0 && i >= cycle;
            int nx = left + MagazineMenu.rackCellX(i) + 2;
            g.drawString(font, Integer.toString(i + 1), nx, y + 1, dim ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_TEXT, false);
        }
        if (locked && cycle > 0) {
            int x0 = left + 16;
            int x1 = left + 14 + Math.min(cycle, MagazineReadyRack.COUNT) * MagazineMenu.CELL_W - 4;
            claws(g, x0, x1, y + MagazineMenu.BELT_H - 2);
        }
        paintArc(g, left, top, zone, focus, anim, now, shifting, u);
        paintLock(g, font, left, top, zone, anim, now);
        g.pose().popPose();
        int stockRoom = MagazineMenu.lockTrackX() - 80;
        g.drawString(font, fitWidth(font, stockLine(zone), stockRoom),
                left + 16, top + MagazineMenu.STOCK_Y, RadarGuiTheme.C_ACCENT_DIM, false);
    }

    private static void tray(GuiGraphics g, int x, int mid, int w) {
        int color = RadarGuiTheme.C_ACCENT_DIM;
        line(g, x, mid - 8, x + w, mid - 8, color);
        line(g, x, mid + 8, x + w, mid + 8, color);
        line(g, x, mid - 8, x, mid + 8, color);
    }

    private static void beltChain(GuiGraphics g, int x0, int x1, int y, int sag, boolean hot) {
        int span = x1 - x0;
        if (span < 4) return;
        int n = Math.max(1, span / 7);
        int color = hot ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        for (int i = 0; i < n; i++) {
            float f = (i + 0.5f) / n;
            int cx = x0 + Math.round(f * span);
            int drop = Math.round((float) Math.sin(f * Math.PI) * sag);
            RadarGuiTheme.drawBorder(g, cx - 2, y - 2 + drop, 4, 4, color);
        }
    }

    /** 打出去的那发抬起并转一个角度，轮廓跟弹带上的同一种。 */
    private static void kickShell(GuiGraphics g, int x, int y, float u, ItemStack stack) {
        float k = 1f - u / 0.72f;
        int ox = x - Math.round(k * 8f);
        int oy = y - Math.round(k * 10f);
        float ang = (float) Math.toRadians(-32f * k);
        int color = k > 0.4f ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        drawProfile(g, ox, oy, ang, profileOf(stack), color, false);
    }

    private static void seg(GuiGraphics g, int ox, int oy, float ang, int x0, int y0, int x1, int y1, int color) {
        double c = Math.cos(ang);
        double s = Math.sin(ang);
        int ax = ox + (int) Math.round(x0 * c - y0 * s);
        int ay = oy + (int) Math.round(x0 * s + y0 * c);
        int bx = ox + (int) Math.round(x1 * c - y1 * s);
        int by = oy + (int) Math.round(x1 * s + y1 * c);
        line(g, ax, ay, bx, by, color);
    }

    private static void beltLink(GuiGraphics g, int x0, int x1, int y) {
        if (x1 - x0 < 2) return;
        int color = RadarGuiTheme.C_ACCENT_DIM;
        line(g, x0, y - 2, x1, y - 2, color);
        line(g, x0, y + 2, x1, y + 2, color);
        line(g, x0, y - 2, x0, y + 2, color);
        line(g, x1, y - 2, x1, y + 2, color);
    }

    private static void claws(GuiGraphics g, int x0, int x1, int y) {
        int color = RadarGuiTheme.C_ACCENT;
        line(g, x0, y - 7, x0, y, color);
        line(g, x0, y, x0 + 5, y - 3, color);
        line(g, x1, y - 7, x1, y, color);
        line(g, x1, y, x1 - 5, y - 3, color);
    }

    private static void paintArc(GuiGraphics g, int left, int top, MagazineZone zone, MagazineMountBind focus,
                                 MagazineConsoleAnim anim, long now, boolean shifting, float shiftU) {
        float feed = feedU(zone, focus, anim);
        boolean loadingNow = loading(focus);
        boolean arcNow = (loadingNow && feed < 0.25f) || (shifting && !loadingNow);
        if (!arcNow) return;
        float t = loadingNow ? ease(Math.min(1f, feed / 0.25f)) : shiftU;
        ItemStack stack = anim != null && anim.shiftShell != null && !anim.shiftShell.isEmpty()
                ? anim.shiftShell
                : (zone == null ? ItemStack.EMPTY : zone.rack.front());
        int x0 = left + MagazineMenu.rackCellX(0) + 4;
        int y0 = top + MagazineMenu.BELT_Y + 16;
        boolean qf = focus != null && focus.quickfire;
        int x1 = roundBase(left + 14, qf, 0f);
        int y1 = top + MagazineMenu.PLATE_Y + 36;
        arc(g, x0, y0, x1, y0, x1, y1, RadarGuiTheme.C_ACCENT_DIM);
        if (t > 0.22f) roundOnArc(g, x0, y0, x1, y0, x1, y1, t - 0.22f, stack, true, qf);
        if (t > 0.10f) roundOnArc(g, x0, y0, x1, y0, x1, y1, t - 0.10f, stack, true, qf);
        int[] here = roundOnArc(g, x0, y0, x1, y0, x1, y1, t, stack, false, qf);
        int span = drawnLen(qf);
        int half = qf ? 12 : Math.max(4, SHELL_LEN * 14 / ROUND_LEN + 2);
        RadarGuiTheme.drawCornerBrackets(g, here[0] - 4, here[1] - half - 3, span + 8, half * 2 + 6,
                RadarGuiTheme.C_ACCENT, 4);
        if (here[1] < y0 - 4) {
            int hookX = here[0] + drawnLen(qf) / 2;
            hook(g, hookX, here[1] - 12, RadarGuiTheme.C_ACCENT);
            chain(g, hookX, top + MagazineMenu.PLATE_Y + 6, here[1] - 12,
                    (int) ((now / 50L) % 6L), RadarGuiTheme.C_ACCENT);
        }
    }

    private static int[] roundOnArc(GuiGraphics g, int x0, int y0, int cx, int cy, int x1, int y1,
                                    float t, ItemStack stack, boolean ghost, boolean qf) {
        int[] p = quad(clamp01(t), x0, y0, cx, cy, x1, y1);
        if (qf) {
            cartridge(g, p[0], p[1], 1, 0, false, false,
                    ghost ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT);
        } else {
            sideShell(g, p[0], p[1], SHELL_LEN, stack, ghost);
        }
        return p;
    }

    private static void cradle(GuiGraphics g, int x, int y, int w, int h, int color) {
        line(g, x, y + h, x + w, y + h, color);
        line(g, x, y + 6, x, y + h, color);
        line(g, x + w, y + 6, x + w, y + h, color);
    }

    /** 顺序闩。槽在握把两侧断开，右端是方口。行程仍是 28，松手阈值仍是 0.85 / 0.15。 */
    private static void paintLock(GuiGraphics g, Font font, int left, int top, MagazineZone zone,
                                  MagazineConsoleAnim anim, long now) {
        int x = left + MagazineMenu.lockTrackX();
        int y = top + MagazineMenu.BELT_Y + 2;
        int w = 44;
        int h = 36;
        boolean locked = zone != null && zone.rack.locked;
        float knob = anim != null && anim.lockHeld ? anim.lockU : (locked ? 1f : 0f);
        knob = clamp01(knob);
        int color = locked ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        int dim = RadarGuiTheme.C_ACCENT_DIM;
        boolean caught = locked || knob >= 0.85f;
        line(g, x, y, x + w - 1, y, color);
        line(g, x, y + h - 1, x + w - 1, y + h - 1, color);
        line(g, x, y, x, y + h - 1, color);
        line(g, x + w - 1, y, x + w - 1, y + h - 1, color);
        RadarGuiTheme.drawCircle(g, x + 3, y + 3, 1, dim);
        RadarGuiTheme.drawCircle(g, x + w - 4, y + 3, 1, dim);
        RadarGuiTheme.drawCircle(g, x + 3, y + h - 4, 1, dim);
        RadarGuiTheme.drawCircle(g, x + w - 4, y + h - 4, 1, dim);
        int slotT = y + 9;
        int slotB = y + 15;
        int pocketL = x + 30;
        int pocketR = x + 40;
        int pocketB = y + 21;
        int travel = 28;
        int gw = 8;
        int gx = x + Math.round(knob * travel);
        int gy = y + 5;
        int gh = 16;
        groove(g, x + 5, pocketL, slotT, gx, gx + gw, dim);
        groove(g, x + 5, pocketL, slotB, gx, gx + gw, dim);
        int pocketInk = caught ? color : dim;
        line(g, pocketL, slotT, pocketL, pocketB, pocketInk);
        line(g, pocketR, slotT, pocketR, pocketB, pocketInk);
        line(g, pocketL, pocketB, pocketR, pocketB, pocketInk);
        if (caught) g.fill(pocketL + 1, slotB + 1, pocketR, pocketB, 0x883CFF6A);
        g.fill(gx + 1, gy + 1, gx + gw, gy + gh, locked ? 0xFF143828 : RadarGuiTheme.C_BTN);
        line(g, gx, gy, gx + gw, gy, color);
        line(g, gx, gy + gh, gx + gw, gy + gh, color);
        line(g, gx, gy, gx, gy + gh, color);
        line(g, gx + gw, gy, gx + gw, gy + gh, color);
        for (int i = 0; i < 5; i++) {
            int ky = gy + 3 + i * 2;
            line(g, gx + 2, ky, gx + gw - 2, ky, dim);
        }
        if (caught) {
            int pawlX = pocketL + 5;
            line(g, pawlX, slotT + 1, pawlX, pocketB - 1, color);
            line(g, gx - 1, gy + 2, gx + gw + 1, gy + 2, color);
        }
        String label = locked ? "已锁" : "拉开";
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + h - 9, color, false);
    }

    private static void groove(GuiGraphics g, int x0, int x1, int y, int cutL, int cutR, int color) {
        if (x1 <= x0) return;
        if (cutR <= x0 || cutL >= x1) {
            line(g, x0, y, x1, y, color);
            return;
        }
        if (cutL > x0) line(g, x0, y, cutL, y, color);
        if (cutR < x1) line(g, cutR, y, x1, y, color);
    }

    private static void paintStrips(GuiGraphics g, Font font, int left, int top, int slots, MagazineZone zone,
                                    int eff, MagazineConsoleAnim anim, int mouseX, int mouseY, long now) {
        int y0 = top + MagazineMenu.cardY(slots);
        int span = MagazineMenu.WIDTH - 28;
        if (zone == null || zone.mounts.isEmpty()) {
            RadarGuiTheme.drawInsetPanel(g, left + 14, y0, span, MagazineMenu.CARD_H);
            g.drawString(font, "没有炮架", left + 24, y0 + 12, RadarGuiTheme.C_MUTED, false);
            return;
        }
        int total = zone.mounts.size();
        int scroll = cardScroll(anim, total);
        int n = Math.min(MagazineMenu.MOUNT_LINES, total - scroll);
        int stride = MagazineMenu.CARD_H + 4;
        for (int i = 0; i < n; i++) {
            int real = scroll + i;
            MagazineMountBind b = zone.mounts.get(real);
            int y = y0 + i * stride;
            boolean picked = zone.focusMount == real;
            boolean live = picked || b.phase != MagazineMountBind.IDLE;
            RadarGuiTheme.drawFactoryCard(g, left + 14, y, span, MagazineMenu.CARD_H, live, false);
            if (picked) {
                RadarGuiTheme.drawBorder(g, left + 14, y, span, MagazineMenu.CARD_H, RadarGuiTheme.C_ACCENT);
            }
            g.drawString(font, (real + 1) + " " + b.phaseText(), left + 20, y + 4, RadarGuiTheme.C_TEXT, false);
            String loaded = b.loadedName == null ? "" : b.loadedName;
            if (loaded.isEmpty()) {
                g.drawString(font, "空膛", left + 120, y + 4, RadarGuiTheme.C_ACCENT_DIM, false);
            } else {
                g.drawString(font, fitWidth(font, trimName(loaded, 8), 70), left + 120, y + 4, RadarGuiTheme.C_ACCENT, false);
            }
            int charge = chargeOf(zone, b);
            for (int t = 0; t < 4; t++) {
                line(g, left + 120 + t * 8, y + 16, left + 125 + t * 8, y + 16,
                        t < charge ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM);
            }
            ItemStack next = coming(zone, b);
            if (!next.isEmpty()) beltRound(g, left + 210, y + 16, next, false);
            String sec = b.fail == 1 ? "未接通" : secondsOf(zone, b);
            g.drawString(font, sec, left + 250, y + 6, RadarGuiTheme.C_ACCENT, false);
            int dropX = left + MagazineMenu.WIDTH - 46;
            boolean press = anim != null && anim.held;
            boolean drop = hit(mouseX, mouseY, dropX, y + 3, 22, 14);
            button(g, font, dropX, y + 3, 22, "卸", drop, press && drop);
            if (b.quickfire) {
                g.drawString(font, "定装", left + 20, y + 18, RadarGuiTheme.C_ACCENT, false);
            } else {
                boolean minus = hit(mouseX, mouseY, left + 20, y + 18, 12, 10);
                boolean plus = hit(mouseX, mouseY, left + 62, y + 18, 12, 10);
                button(g, font, left + 20, y + 18, 12, "-", minus, press && minus);
                g.drawString(font, "药 " + b.powder, left + 36, y + 20, RadarGuiTheme.C_ACCENT, false);
                button(g, font, left + 62, y + 18, 12, "+", plus, press && plus);
            }
        }
        if (total > MagazineMenu.MOUNT_LINES) {
            int trackX = left + MagazineMenu.WIDTH - 12;
            int trackH = MagazineMenu.MOUNT_LINES * stride - 4;
            int thumb = Math.max(8, trackH * MagazineMenu.MOUNT_LINES / total);
            int travel = Math.max(1, total - MagazineMenu.MOUNT_LINES);
            int thumbY = y0 + (trackH - thumb) * scroll / travel;
            g.fill(trackX, y0, trackX + 2, y0 + trackH, RadarGuiTheme.C_ACCENT_DIM);
            g.fill(trackX, thumbY, trackX + 2, thumbY + thumb, RadarGuiTheme.C_ACCENT);
        }
    }

    /** 穿甲细长尖头，榴弹粗身平头，霰弹体内有点，实心弹有轴线。高度按弹带格子，不按主图比例缩。 */
    private static final int[] AP_PROFILE = {
            0, -4, 8, -4, 0, 4, 8, 4, 0, -4, 0, 4,
            8, -4, 15, -2, 15, -2, 22, 0, 8, 4, 15, 2, 15, 2, 22, 0,
            3, -6, 3, 6, 5, -6, 5, 6
    };
    private static final int[] HE_PROFILE = {
            0, -6, 14, -6, 0, 6, 14, 6, 0, -6, 0, 6,
            14, -6, 18, -3, 14, 6, 18, 3,
            18, -3, 22, -3, 18, 3, 22, 3, 22, -3, 22, 3
    };
    private static final int[] HE_CORE = {4, 0, 11, 0};
    private static final int[] SHOT_CORE = {2, 0, 16, 0};
    private static final int[] OTHER_PROFILE = {
            0, -5, 13, -5, 0, 5, 13, 5, 0, -5, 0, 5,
            13, -5, 22, 0, 13, 5, 22, 0, 4, -6, 4, 6
    };

    private static void beltRound(GuiGraphics g, int x, int mid, ItemStack stack, boolean dashed) {
        int kind = roundKind(stack);
        int color = dashed ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT;
        drawProfile(g, x, mid, 0f, profileOf(stack), color, dashed);
        if (dashed) return;
        if (kind == 1) drawProfile(g, x, mid, 0f, HE_CORE, RadarGuiTheme.C_ACCENT_DIM, false);
        if (kind == 3) drawProfile(g, x, mid, 0f, SHOT_CORE, RadarGuiTheme.C_ACCENT_DIM, false);
        if (kind == 4) {
            RadarGuiTheme.drawCircle(g, x + 6, mid - 2, 1, color);
            RadarGuiTheme.drawCircle(g, x + 6, mid + 2, 1, color);
            RadarGuiTheme.drawCircle(g, x + 11, mid, 1, color);
        }
    }

    private static int[] profileOf(ItemStack stack) {
        int kind = roundKind(stack);
        if (kind == 1 || kind == 4) return HE_PROFILE;
        if (kind == 2 || kind == 3) return AP_PROFILE;
        return OTHER_PROFILE;
    }

    /** 跟弹带底下的字用同一套判断：榴、霰、实心、穿甲。 */
    private static int roundKind(ItemStack stack) {
        String path = pathOf(stack);
        if (path.contains("shrapnel")) return 4;
        if (path.contains("he") || path.contains("explosive")) return 1;
        if (path.contains("ap")) return 2;
        if (path.contains("shot")) return 3;
        return 0;
    }

    private static void drawProfile(GuiGraphics g, int x, int mid, float ang, int[] segs, int color, boolean dashed) {
        for (int i = 0; i + 3 < segs.length; i += 4) {
            int x0 = segs[i];
            int y0 = segs[i + 1];
            int x1 = segs[i + 2];
            int y1 = segs[i + 3];
            if (ang != 0f) {
                seg(g, x, mid, ang, x0, y0, x1, y1, color);
            } else if (dashed) {
                RadarGuiTheme.drawDashedLine(g, x + x0, mid + y0, x + x1, mid + y1, color, 2, 2);
            } else {
                line(g, x + x0, mid + y0, x + x1, mid + y1, color);
            }
        }
    }

    private static void sideShell(GuiGraphics g, int x, int mid, int len, ItemStack stack, boolean dashed) {
        int hh = Math.max(2, len * 14 / ROUND_LEN);
        int nose = Math.max(2, Math.round(len * noseFrac(stack)));
        if (nose > len - 3) nose = Math.max(2, len / 3);
        int body = len - nose;
        int neck = x + body;
        int tip = x + len;
        int band = x + Math.max(2, len * 15 / 100);
        int band2 = band + Math.max(1, len * 4 / 100);
        int bour = x + len * 42 / 100;
        int color = dashed ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT;
        if (dashed) {
            RadarGuiTheme.drawDashedLine(g, x, mid - hh, neck, mid - hh, color, 3, 2);
            RadarGuiTheme.drawDashedLine(g, x, mid + hh, neck, mid + hh, color, 3, 2);
            RadarGuiTheme.drawDashedLine(g, x, mid - hh, x, mid + hh, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, neck, mid - hh, tip, mid, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, neck, mid + hh, tip, mid, color, 2, 2);
            return;
        }
        line(g, x, mid - hh, neck, mid - hh, color);
        line(g, x, mid + hh, neck, mid + hh, color);
        line(g, x, mid - hh, x, mid + hh, color);
        line(g, neck, mid - hh, tip, mid, color);
        line(g, neck, mid + hh, tip, mid, color);
        int extra = Math.max(1, len / 45);
        line(g, band, mid - hh - extra, band, mid + hh + extra, color);
        line(g, band2, mid - hh - extra, band2, mid + hh + extra, color);
        line(g, bour, mid - hh, bour, mid + hh, RadarGuiTheme.C_ACCENT_DIM);
    }

    private static int beltHover(int left, int top, int mouseX, int mouseY) {
        int y = top + MagazineMenu.BELT_Y;
        for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
            int x = left + MagazineMenu.rackCellX(i);
            if (mouseX >= x && mouseX < x + MagazineMenu.CELL_W && mouseY >= y && mouseY < y + MagazineMenu.BELT_H) {
                return i;
            }
        }
        return -1;
    }

    private static ItemStack shownRound(MagazineZone zone, MagazineMountBind focus, int hover) {
        if (hover >= 0 && zone != null) {
            ItemStack wanted = zone.rack.wanted(hover);
            if (!wanted.isEmpty()) return wanted;
        }
        if (focus != null && focus.hoisted != null && !focus.hoisted.isEmpty()) return focus.hoisted;
        if (zone == null) return ItemStack.EMPTY;
        return zone.rack.front();
    }

    private static String plateStatus(MagazineZone zone, MagazineMountBind focus, int hover, ItemStack shown) {
        if (focus != null && focus.fail == 1 && hover < 0) return "未接通";
        if (focus != null && focus.fail == 5 && hover < 0) return "药室已满";
        if (hover >= 0) return "第 " + (hover + 1) + " 发";
        String loaded = focus != null && focus.loadedName != null ? focus.loadedName : "";
        if ((focus != null && (focus.shellInBore || focus.boreFull)) && !loaded.isEmpty()) return "在膛 " + trimName(loaded, 8);
        if (shown.isEmpty()) return "等待弹头";
        return "下一发";
    }

    private static int sameInMagazine(MagazineZone zone, ItemStack shown) {
        if (zone == null || shown.isEmpty()) return 0;
        int n = 0;
        for (int i = 0; i < zone.activeSlots(); i++) {
            ItemStack stack = zone.items.getStackInSlot(i);
            if (com.yourname.radaraddon.magazine.MagazineAmmoFilter.sameAmmo(stack, shown)) n += stack.getCount();
        }
        return n;
    }

    private static String stockLine(MagazineZone zone) {
        if (zone == null) return "";
        String[] labels = new String[8];
        int[] counts = new int[8];
        int n = 0;
        for (int i = 0; i < zone.activeSlots(); i++) {
            ItemStack stack = zone.items.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            String label;
            if (MagazineAmmoSize.isPowder(stack)) {
                label = "药筒";
            } else {
                String kind = kindWord(stack);
                String fuze = fuzeShort(MagazineFuzeRead.of(stack));
                label = fuze.isEmpty() ? kind : kind + " " + fuze;
            }
            int at = -1;
            for (int k = 0; k < n; k++) {
                if (labels[k].equals(label)) {
                    at = k;
                    break;
                }
            }
            if (at < 0) {
                if (n >= labels.length) continue;
                labels[n] = label;
                counts[n] = stack.getCount();
                n++;
            } else {
                counts[at] += stack.getCount();
            }
        }
        if (n == 0) return "库内空";
        StringBuilder text = new StringBuilder();
        int show = Math.min(4, n);
        for (int i = 0; i < show; i++) {
            if (i > 0) text.append(" · ");
            text.append(labels[i]).append(' ').append(counts[i]);
        }
        if (n > 4) text.append(" · 其余");
        return text.toString();
    }

    private static String secondsOf(MagazineZone zone, MagazineMountBind focus) {
        if (zone == null || focus == null) return "";
        ItemStack stack = coming(zone, focus);
        int size = stack.isEmpty() ? 4 : MagazineAmmoSize.of(stack);
        int cycle = MagazineFeedTime.cycleTicks(size, MagazineFeedTime.distance(zone.members, focus.pos),
                zone.volume(), focus.powder, zone.efficiency);
        return MagazineFeedTime.secondsText(cycle);
    }

    private static String kindWord(ItemStack stack) {
        String path = pathOf(stack);
        if (path.contains("he") || path.contains("explosive") || path.contains("shrapnel")) return "榴弹";
        if (path.contains("ap") || path.contains("shot")) return "穿甲";
        String name = stack.getHoverName().getString();
        return name.isEmpty() ? "弹" : trimName(name, 4);
    }

    private static String kindMark(ItemStack stack) {
        String word = kindWord(stack);
        return word.isEmpty() ? "" : word.substring(0, 1);
    }

    private static String fuzeMark(ItemStack stack) {
        String detail = MagazineFuzeRead.of(stack).detail;
        if (detail.contains("定时")) return "定";
        if (detail.contains("近炸")) return "近";
        if (detail.contains("碰炸")) return "碰";
        return "";
    }

    private static String fuzeShort(MagazineFuzeRead fuze) {
        if (fuze.detail.contains("定时")) return "定时";
        if (fuze.detail.contains("近炸")) return "近炸";
        if (fuze.detail.contains("碰炸")) return "碰炸";
        return "";
    }

    private static String pathOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "" : id.getPath();
    }

    private static void paintHeader(GuiGraphics g, Font font, int left, int top, int height,
                                    MagazineBlockEntity mag, float ratio, boolean hot, float pulse,
                                    MagazineConsoleAnim anim) {
        long now = System.currentTimeMillis();
        RadarGuiTheme.drawFactorySweep(g, left + 4, top + 22, MagazineMenu.WIDTH - 8, 6);
        int lit = Math.max(0, Math.min(10, Math.round(ratio * 10f)));
        boolean filling = anim != null && now < anim.repairUntil;
        int x = left + MagazineMenu.WIDTH - 12 - 10 * 8;
        int ink = hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT;
        for (int i = 0; i < 10; i++) {
            int sx = x + i * 8;
            boolean on = i < lit;
            RadarGuiTheme.drawBorder(g, sx, top + 8, 6, 8, on ? ink : RadarGuiTheme.C_ACCENT_DIM);
            if (on) {
                boolean blink = ratio <= 0.3f && pulse > 0.5f;
                boolean grow = filling && i == lit - 1;
                if (!blink || pulse > 0.5f) {
                    line(g, sx + 1, top + 12, sx + (grow && pulse > 0.45f ? 5 : 4), top + 12, ink);
                }
            } else {
                line(g, sx, top + 8, sx + 6, top + 16, 0xFF803030);
                line(g, sx + 6, top + 8, sx, top + 16, 0xFF803030);
            }
        }
        g.drawString(font, mag.getVolume() + " 格", left + 118, top + 8, RadarGuiTheme.C_ACCENT, false);
        int glow = hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT;
        nail(g, left + 4, top + 4, glow);
        nail(g, left + MagazineMenu.WIDTH - 8, top + 4, glow);
        nail(g, left + 4, top + height - 8, glow);
        nail(g, left + MagazineMenu.WIDTH - 8, top + height - 8, glow);
    }

    private static void nail(GuiGraphics g, int x, int y, int color) {
        RadarGuiTheme.drawCircle(g, x + 2, y + 2, 2, color);
    }

    private static void paintTheater(GuiGraphics g, Font font, int left, int top, MagazineZone zone,
                                     MagazineMountBind focus, MagazineConsoleAnim anim, long now, float pulse) {
        int x = left + 14;
        int y = top + MagazineMenu.THEATER_Y;
        int w = MagazineMenu.WIDTH - 28;
        int h = MagazineMenu.THEATER_H;
        RadarGuiTheme.drawInsetPanel(g, x, y, w, h);
        RadarGuiTheme.drawCornerBrackets(g, x, y, w, h, RadarGuiTheme.C_ACCENT, 8);
        int breechX = x + 8;
        int breechY = y + 12;
        int trayX = x + 50;
        int tubeX = x + 96;
        int tubeY = y + 16;
        int mid = tubeY + 16;
        int cell = 48;
        boolean qf = focus != null && focus.quickfire;
        int cells = qf ? 2 : 4;
        if (zone == null || zone.mounts.isEmpty() || focus == null || focus.fail == 1) {
            rails(g, trayX, mid, Math.max(8, tubeX - trayX - 4));
            boreTube(g, tubeX, tubeY, cell, 4, true, pulse);
            breechLine(g, breechX, breechY, 0f, 0f, RadarGuiTheme.C_ACCENT_DIM);
            muzzle(g, x + w - 18, mid, false);
            g.drawString(font, focus != null && focus.fail == 1 ? "找不到炮" : "未绑定炮架",
                    tubeX, y + 8, RadarGuiTheme.C_ACCENT_DIM, false);
            return;
        }
        int focusIndex = zone.mounts.indexOf(focus);
        float beat = anim == null
                ? (focus.phaseNeed <= 0 ? 0f : Math.min(1f, focus.phaseTicks / (float) focus.phaseNeed))
                : anim.beat(focusIndex, focus.phase, focus.phaseTicks, focus.phaseNeed);
        boolean hoisting = focus.phase == MagazineMountBind.HOIST;
        boolean ramming = focus.phase == MagazineMountBind.RAM && !focus.boreFull;
        int power = powderOf(zone, focus);
        boolean seated = focus.boreFull || focus.seatKind == 2;
        if (qf) {
            paintQuickfire(g, font, left, top, x, y, w, h, zone, focus, beat, hoisting, now, power, seated, pulse);
            return;
        }
        float open = ramming ? ease(Math.min(1f, beat / 0.25f)) : 0f;
        breechLine(g, breechX, breechY, ramming ? beat * 6.2f : 0f, open, RadarGuiTheme.C_ACCENT);
        rails(g, trayX, mid, Math.max(8, tubeX - trayX - 4));
        boreTube(g, tubeX, tubeY, cell, cells, false, pulse);
        RadarGuiTheme.drawDashedLine(g, tubeX + cells * cell, mid, x + w - 30, mid, RadarGuiTheme.C_ACCENT_DIM, 3, 3);
        int lit = seatedPowder(focus) ? power : (ramming && beat > 0.55f ? (int) Math.ceil((beat - 0.55f) / 0.45f * power) : 0);
        paintBag(g, font, left, top, y, h, zone, focus, beat, hoisting, ramming, breechX, trayX, tubeX, tubeY, mid, cell, power, lit, seated, now);
        boolean inBore = seated || focus.shellInBore || (hoisting && beat >= 0.80f);
        float reveal = hoisting ? (beat < 0.80f ? 0f : ease((beat - 0.80f) / 0.20f)) : 1f;
        if (!hoisting && !ramming && !inBore && !coming(zone, focus).isEmpty()) {
            shellLine(g, trayX + 4, mid, RadarGuiTheme.C_ACCENT);
            int sx = trayX + 4 + (int) (((now % 2000L) / 2000f) * 24);
            line(g, sx, mid - 8, sx, mid + 8, 0x663CFF6A);
        }
        boreCaption(g, font, x + 8, y + h - 22, zone, focus, inBore, reveal);
        if (focus.fail == 5 && pulse > 0.65f) {
            line(g, tubeX, tubeY + 1, tubeX + cell, tubeY + 1, RadarGuiTheme.C_ACCENT);
        }
        boolean ready = focus.boreFull && focus.phase == MagazineMountBind.IDLE && focus.fail == 0;
        if (focus.phase == MagazineMountBind.IDLE) {
            float sweep = (now % 2500L) / 2500f;
            int sx = tubeX + (int) (sweep * cell * cells);
            line(g, sx, tubeY + 2, sx, tubeY + 30, 0x443CFF6A);
        }
        muzzle(g, x + w - 18, mid, ready);
    }

    private static boolean seatedPowder(MagazineMountBind focus) {
        return focus.seatKind == 2 || focus.boreFull;
    }

    private static void paintQuickfire(GuiGraphics g, Font font, int left, int top, int x, int y, int w, int h,
                                       MagazineZone zone, MagazineMountBind focus, float beat, boolean hoisting, long now,
                                       int power, boolean seated, float pulse) {
        int mid = y + 26;
        int railX = x + 6;
        int railW = 56;
        int hx = railX + railW;
        int hy = mid - 16;
        int hw = 40;
        int hh = 58;
        int mouth = hx + hw;
        int chX = mouth;
        int caseLen = 40;
        int neckLen = 36;
        float drop = 0f;
        if (hoisting) {
            if (beat < 0.18f) drop = ease(beat / 0.18f);
            else if (beat < 0.72f) drop = 1f;
            else drop = 1f - ease((beat - 0.72f) / 0.28f);
        }
        int park = railX + 8;
        int seat = mouth - 14;
        int rear = seat + 6;
        boolean showRound = seated || hoisting || focus.shellInBore;
        boolean onArc = false;
        int arcX = park;
        int arcY = mid;
        if (hoisting && beat < 0.32f) {
            int x0 = left + MagazineMenu.rackCellX(0) + MagazineMenu.CELL_W / 2;
            int y0 = top + MagazineMenu.RACK_Y + 36;
            int x1 = park + 32;
            float travel = beat < 0.18f ? 0f : ease((beat - 0.18f) / 0.14f);
            arc(g, x0, y0, x1, y0, x1, mid, RadarGuiTheme.C_ACCENT_DIM);
            int[] here = quad(travel, x0, y0, x1, y0, x1, mid);
            arcX = here[0] - 32;
            arcY = here[1];
            onArc = true;
        } else if (hoisting && beat < 0.72f) {
            float slide = ease((beat - 0.32f) / 0.40f);
            rear = park + (int) ((seat - park) * slide);
        } else if (hoisting) {
            rear = seat + (int) (6 * ease((beat - 0.72f) / 0.28f));
        } else if (!seated) {
            showRound = focus.shellInBore;
            rear = chX + caseLen;
        }
        rails(g, railX, mid, railW - 4);
        if (drop > 0.35f) rails(g, hx + 6, mid, hw - 14);
        chamber(g, chX, mid, caseLen, neckLen, RadarGuiTheme.C_ACCENT);
        int band = (onArc ? arcX : rear) + 40;
        for (int i = 0; i < 4; i++) {
            int tx = chX + caseLen + 4 + i * 6;
            int tick = (!hoisting && seated) || (hoisting && beat >= 0.32f && band >= tx)
                    ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
            line(g, tx, mid - 5, tx + 4, mid - 2, tick);
            line(g, tx, mid + 5, tx + 4, mid + 2, tick);
        }
        RadarGuiTheme.drawDashedLine(g, chX + caseLen + neckLen, mid, x + w - 30, mid, RadarGuiTheme.C_ACCENT_DIM, 3, 3);
        if (hoisting && beat >= 0.32f && beat < 0.84f) {
            int head = rear - 6;
            line(g, head, mid - 9, head, mid + 9, RadarGuiTheme.C_ACCENT);
            line(g, railX + 2, mid - 2, head, mid - 2, RadarGuiTheme.C_ACCENT);
            line(g, railX + 2, mid + 2, head, mid + 2, RadarGuiTheme.C_ACCENT);
        }
        slideWedge(g, hx, hy, hw, hh, mid, drop, RadarGuiTheme.C_ACCENT);
        extractors(g, mouth - 2, mid, drop);
        int lit = seated && !hoisting ? power : (hoisting && beat > 0.50f
                ? (int) Math.ceil(Math.min(1f, (beat - 0.50f) / 0.22f) * power) : 0);
        boolean primer = (seated && !hoisting) || (hoisting && beat > 0.90f);
        if (showRound) {
            if (onArc) {
                cartridge(g, arcX, arcY, power, 0, focus.boreDamp, false, RadarGuiTheme.C_ACCENT);
                if (arcX >= railX - 4) {
                    hook(g, arcX + 20, arcY - 16, RadarGuiTheme.C_ACCENT);
                    chain(g, railX + railW / 2, y + 6, arcY - 16, (int) ((now / 50L) % 6L), RadarGuiTheme.C_ACCENT);
                }
            } else {
                cartridge(g, rear, mid, power, lit, focus.boreDamp, primer, RadarGuiTheme.C_ACCENT);
            }
        }
        boolean inBore = seated || focus.shellInBore || (hoisting && beat >= 0.80f);
        if (!hoisting && !inBore && !coming(zone, focus).isEmpty()) {
            miniCartridge(g, railX + 4, mid);
            int sx = railX + 4 + (int) (((now % 2000L) / 2000f) * 28);
            line(g, sx, mid - 6, sx, mid + 6, 0x663CFF6A);
        }
        if ((hoisting && beat > 0.84f) || (seated && !hoisting)) {
            chevron(g, hx + 6, hy + 8);
        }
        if (hoisting && beat > 0.80f) {
            float impact = (float) Math.sin(clamp01((beat - 0.80f) / 0.20f) * (float) Math.PI);
            burst(g, hx + 6, hy + hh - 8, impact * 8f, RadarGuiTheme.C_ACCENT);
        }
        if (focus.fail == 5 && pulse > 0.65f) {
            line(g, chX + 2, mid - 10, chX + caseLen - 4, mid - 10, RadarGuiTheme.C_ACCENT);
        }
        float reveal = hoisting ? (beat < 0.80f ? 0f : ease((beat - 0.80f) / 0.20f)) : 1f;
        boreCaption(g, font, x + 8, y + h - 22, zone, focus, inBore, reveal);
        boolean ready = focus.boreFull && focus.phase == MagazineMountBind.IDLE && focus.fail == 0;
        if (focus.phase == MagazineMountBind.IDLE && inBore) {
            float sweep = (now % 2500L) / 2500f;
            int span = Math.max(8, x + w - 36 - chX);
            int sx = chX + (int) (sweep * span);
            line(g, sx, mid - 10, sx, mid + 10, 0x443CFF6A);
        }
        muzzle(g, x + w - 18, mid, ready);
    }

    private static void paintBag(GuiGraphics g, Font font, int left, int top, int panelY, int panelH,
                                 MagazineZone zone, MagazineMountBind focus, float beat, boolean hoisting, boolean ramming,
                                 int breechX, int trayX, int tubeX, int tubeY, int mid, int cell, int power, int lit,
                                 boolean seated, long now) {
        int trayShell = trayX + 16;
        if (hoisting) {
            int x0 = left + MagazineMenu.rackCellX(0) + MagazineMenu.CELL_W / 2;
            int y0 = top + MagazineMenu.RACK_Y + 36;
            int x1 = trayX + 28;
            int y1 = mid;
            float travel = ease(Math.min(1f, beat / 0.85f));
            if (beat < 0.85f) {
                arc(g, x0, y0, x1, y0, x1, y1, RadarGuiTheme.C_ACCENT_DIM);
                int[] here = quad(travel, x0, y0, x1, y0, x1, y1);
                shellLine(g, here[0] - 12, here[1], RadarGuiTheme.C_ACCENT);
                if (here[0] >= trayX) {
                    hook(g, here[0], here[1] - 12, RadarGuiTheme.C_ACCENT);
                    chain(g, trayX + 16, panelY + 6, here[1] - 12, (int) ((now / 50L) % 6L), RadarGuiTheme.C_ACCENT);
                }
            } else {
                shellLine(g, trayShell, mid, RadarGuiTheme.C_ACCENT);
            }
            g.drawString(font, "扬弹", tubeX, panelY + 8, RadarGuiTheme.C_ACCENT, false);
            return;
        }
        float push = 0f;
        if (ramming && beat > 0.25f) push = ease((beat - 0.25f) / 0.75f);
        else if (seated || focus.shellInBore) push = 1f;
        if (ramming && beat <= 0.25f) {
            shellLine(g, trayShell, mid, RadarGuiTheme.C_ACCENT);
            return;
        }
        if (focus.shellInBore || seated || ramming) {
            int sx = ramming ? trayShell + (int) (push * (tubeX + 4 + cell - trayShell)) : tubeX + 4 + (seated ? cell : 0);
            shellLine(g, sx, mid, RadarGuiTheme.C_ACCENT);
        }
        if (seated || ramming || focus.fail == 4) {
            float ram = ramming ? push : (focus.fail == 4 ? 0.55f + 0.12f * (float) Math.sin(now / 90.0) : 1f);
            int cartX = tubeX + 2;
            if (!seated || ramming) cartX = trayX + (int) ((tubeX + 2 - trayX) * ram);
            cartLine(g, cartX, mid, power, lit, focus.boreDamp, RadarGuiTheme.C_ACCENT);
            if (ramming && beat > 0.25f) {
                pistonLine(g, breechX + 36, mid, Math.max(0, cartX - (breechX + 36)), beat * 4f, RadarGuiTheme.C_ACCENT);
            }
            if (focus.boreDamp) g.drawString(font, "潮", cartX + 2, mid - 10, RadarGuiTheme.C_ACCENT_DIM, false);
            if (ramming && beat > 0.82f) {
                float impact = (float) Math.sin((beat - 0.82f) / 0.18f * Math.PI);
                burst(g, tubeX + 16, mid, impact * 9f, RadarGuiTheme.C_ACCENT);
            }
        }
    }

    private static int powderOf(MagazineZone zone, MagazineMountBind focus) {
        return chargeOf(zone, focus);
    }

    private static int chargeOf(MagazineZone zone, MagazineMountBind focus) {
        if (zone != null) {
            for (int i = 0; i < zone.activeSlots(); i++) {
                ItemStack stack = zone.items.getStackInSlot(i);
                if (MagazineAmmoSize.isPowder(stack)) {
                    return Math.min(4, Math.max(1, MagazineAmmoSize.cartridgePower(stack)));
                }
            }
        }
        if (focus != null && focus.borePower > 0) return Math.min(4, focus.borePower);
        return 1;
    }

    private static boolean dampOf(MagazineZone zone, MagazineMountBind focus) {
        if (focus != null && focus.boreDamp) return true;
        if (zone == null) return false;
        for (int i = 0; i < zone.activeSlots(); i++) {
            ItemStack stack = zone.items.getStackInSlot(i);
            if (MagazineAmmoSize.isPowder(stack) && MagazineAmmoSize.damp(stack)) return true;
        }
        return false;
    }

    private static String trimName(String name) {
        if (name == null || name.isEmpty()) return "";
        return name.length() <= 12 ? name : name.substring(0, 12);
    }

    private static void clipText(GuiGraphics g, Font font, String text, int x, int y, int color, float reveal) {
        if (text == null || text.isEmpty() || reveal <= 0f) return;
        if (reveal >= 0.99f) {
            g.drawString(font, text, x, y, color, false);
            return;
        }
        int limit = Math.max(1, (int) (font.width(text) * reveal));
        int n = 0;
        while (n < text.length() && font.width(text.substring(0, n + 1)) <= limit) n++;
        if (n > 0) g.drawString(font, text.substring(0, n), x, y, color, false);
    }

    private static void boreCaption(GuiGraphics g, Font font, int x, int y, MagazineZone zone,
                                    MagazineMountBind focus, boolean inBore, float reveal) {
        ItemStack stack = coming(zone, focus);
        int color = inBore && reveal > 0.85f ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        String loaded = focus != null && focus.loadedName != null ? focus.loadedName : "";
        if (stack.isEmpty() && loaded.isEmpty() && !inBore) {
            g.drawString(font, "等待弹头", x, y, RadarGuiTheme.C_ACCENT_DIM, false);
            return;
        }
        String head = inBore ? "在膛" : "待发";
        g.drawString(font, head, x, y, color, false);
        String name = inBore && !loaded.isEmpty() ? loaded : (stack.isEmpty() ? "" : stack.getHoverName().getString());
        if (!name.isEmpty()) {
            clipText(g, font, trimName(name), x + font.width(head) + 4, y, color, inBore ? reveal : 1f);
        }
        if (inBore && reveal <= 0f) return;
        int charge = chargeOf(zone, focus);
        boolean damp = dampOf(zone, focus);
        String dose = "装药 " + charge + (damp ? " 潮" : "");
        g.drawString(font, dose, x, y + 10, color, false);
        int lit = !inBore || reveal >= 1f ? charge : (int) Math.ceil(reveal * charge);
        int tx = x + font.width(dose) + 6;
        for (int i = 0; i < 4; i++) {
            line(g, tx + i * 8, y + 14, tx + i * 8 + 5, y + 14, i < lit ? color : RadarGuiTheme.C_ACCENT_DIM);
        }
    }

    private static String tripText(MagazineZone zone, MagazineMountBind focus, int eff) {
        if (zone == null || focus == null) return "";
        if (focus.fail == 1) return "未接通";
        ItemStack stack = coming(zone, focus);
        int size = stack.isEmpty() ? 4 : MagazineAmmoSize.of(stack);
        int cycle = MagazineFeedTime.cycleTicks(size, MagazineFeedTime.distance(zone.members, focus.pos),
                zone.volume(), focus.powder, eff);
        return MagazineFeedTime.secondsText(cycle);
    }

    private static void boreTube(GuiGraphics g, int x, int y, int cell, int n, boolean dashed, float pulse) {
        int color = dashed ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT;
        int right = x + n * cell;
        if (dashed) {
            RadarGuiTheme.drawDashedLine(g, x, y, right, y, color, 3, 3);
            RadarGuiTheme.drawDashedLine(g, x, y + 32, right, y + 32, color, 3, 3);
        } else {
            line(g, x, y, right, y, color);
            line(g, x, y + 32, right, y + 32, color);
            RadarGuiTheme.drawDashedLine(g, x, y + 16, right, y + 16, RadarGuiTheme.C_ACCENT_DIM, 2, 4);
        }
        for (int i = 0; i <= n; i++) {
            line(g, x + i * cell, y, x + i * cell, y + 32, dashed ? color : RadarGuiTheme.C_ACCENT_DIM);
        }
        if (!dashed) {
            int breath = (int) (pulse * n);
            int tick = x + breath * cell + 4;
            line(g, tick, y + 4, tick + 8, y + 4, 0x663CFF6A);
        }
    }

    private static void breechLine(GuiGraphics g, int x, int y, float spin, float open, int color) {
        int jaw = (int) (open * 5);
        line(g, x, y, x + 36, y + jaw, color);
        line(g, x, y + 44, x + 36, y + 44 - jaw, color);
        line(g, x, y, x, y + 44, color);
        line(g, x + 36, y + jaw, x + 36, y + 44 - jaw, color);
        for (int i = 0; i < 4; i++) {
            int oy = (int) (Math.sin(spin + i * 1.5) * 5);
            int ox = 7 + i * 7;
            line(g, x + ox, y + 14 + oy, x + ox + 5, y + 20 + oy, RadarGuiTheme.C_ACCENT_DIM);
        }
    }

    private static void rails(GuiGraphics g, int x, int y, int w) {
        line(g, x, y - 10, x + w, y - 10, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x, y + 10, x + w, y + 10, RadarGuiTheme.C_ACCENT_DIM);
    }

    /** 炮管比弹体长。外廓包住弹，弹尖前面还留一段膛。 */
    private static void barrel(GuiGraphics g, int mouth, int mid, int len) {
        int color = RadarGuiTheme.C_ACCENT;
        int dim = RadarGuiTheme.C_ACCENT_DIM;
        line(g, mouth, mid - 16, mouth + len - 8, mid - 16, color);
        line(g, mouth, mid + 16, mouth + len - 8, mid + 16, color);
        line(g, mouth + len - 8, mid - 16, mouth + len - 8, mid - 18, color);
        line(g, mouth + len - 8, mid + 16, mouth + len - 8, mid + 18, color);
        line(g, mouth + len - 8, mid - 18, mouth + len, mid - 18, color);
        line(g, mouth + len - 8, mid + 18, mouth + len, mid + 18, color);
        line(g, mouth + len, mid - 18, mouth + len, mid + 18, color);
        line(g, mouth + 2, mid - 11, mouth + len - 14, mid - 11, dim);
        line(g, mouth + 2, mid + 11, mouth + len - 14, mid + 11, dim);
    }

    private static void chamber(GuiGraphics g, int x, int mid, int caseLen, int neckLen, int color) {
        int neck = x + caseLen;
        int end = neck + neckLen;
        line(g, x, mid - 11, neck, mid - 11, color);
        line(g, x, mid + 11, neck, mid + 11, color);
        line(g, neck, mid - 11, neck, mid - 6, color);
        line(g, neck, mid + 11, neck, mid + 6, color);
        line(g, neck, mid - 6, end, mid - 6, color);
        line(g, neck, mid + 6, end, mid + 6, color);
        line(g, x, mid - 11, x, mid + 11, color);
    }

    private static void slideWedge(GuiGraphics g, int x, int y, int w, int h, int mid, float open, int color) {
        line(g, x, y, x + w, y, color);
        line(g, x, y + h, x + w, y + h, color);
        line(g, x, y, x, y + h, color);
        line(g, x + w, y, x + w, mid - 12, color);
        line(g, x + w, mid + 12, x + w, y + h, color);
        line(g, x + 7, y + 4, x + 7, y + h - 4, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x + w - 9, y + 4, x + w - 9, y + h - 4, RadarGuiTheme.C_ACCENT_DIM);
        int blockH = 24;
        int closedTop = mid - blockH / 2;
        int openTop = y + h - 3 - blockH;
        if (openTop < closedTop) openTop = closedTop;
        int top = closedTop + (int) ((openTop - closedTop) * clamp01(open));
        int bot = top + blockH;
        line(g, x + 10, top, x + w - 16, top, color);
        line(g, x + 10, bot, x + w - 8, bot, color);
        line(g, x + 10, top, x + 10, bot, color);
        line(g, x + w - 16, top, x + w - 8, bot, color);
        RadarGuiTheme.drawCircle(g, x + 18, top + blockH / 2, 2, RadarGuiTheme.C_ACCENT_DIM);
    }

    private static void extractors(GuiGraphics g, int mouth, int mid, float open) {
        int spread = (int) (clamp01(open) * 8);
        line(g, mouth, mid - 9 - spread, mouth + 8, mid - 5 - spread / 2, RadarGuiTheme.C_ACCENT);
        line(g, mouth + 8, mid - 5 - spread / 2, mouth + 11, mid - 8 - spread, RadarGuiTheme.C_ACCENT);
        line(g, mouth, mid + 9 + spread, mouth + 8, mid + 5 + spread / 2, RadarGuiTheme.C_ACCENT);
        line(g, mouth + 8, mid + 5 + spread / 2, mouth + 11, mid + 8 + spread, RadarGuiTheme.C_ACCENT);
    }

    private static void chevron(GuiGraphics g, int x, int y) {
        line(g, x, y, x + 6, y + 4, RadarGuiTheme.C_ACCENT);
        line(g, x, y + 5, x + 6, y + 9, RadarGuiTheme.C_ACCENT);
    }

    private static void cartridge(GuiGraphics g, int x, int y, int power, int lit, boolean damp, boolean primer, int color) {
        line(g, x - 2, y - 10, x - 2, y + 10, color);
        line(g, x - 2, y - 10, x + 2, y - 8, color);
        line(g, x - 2, y + 10, x + 2, y + 8, color);
        line(g, x + 2, y - 8, x + 34, y - 8, color);
        line(g, x + 2, y + 8, x + 34, y + 8, color);
        line(g, x + 34, y - 8, x + 40, y - 5, color);
        line(g, x + 34, y + 8, x + 40, y + 5, color);
        line(g, x + 40, y - 6, x + 40, y + 6, color);
        line(g, x + 43, y - 6, x + 43, y + 6, color);
        line(g, x + 43, y - 5, x + 52, y - 5, color);
        line(g, x + 43, y + 5, x + 52, y + 5, color);
        line(g, x + 52, y - 5, x + 64, y, color);
        line(g, x + 52, y + 5, x + 64, y, color);
        RadarGuiTheme.drawCircle(g, x + 4, y, 2, primer ? color : RadarGuiTheme.C_ACCENT_DIM);
        int n = Math.max(1, Math.min(4, power));
        for (int i = 0; i < n; i++) {
            int py = y - 3 + i * 2;
            int ink = i < lit ? color : RadarGuiTheme.C_ACCENT_DIM;
            if (damp) RadarGuiTheme.drawDashedLine(g, x + 12, py, x + 24, py, ink, 1, 1);
            else line(g, x + 12, py, x + 24, py, ink);
        }
    }

    private static void miniCartridge(GuiGraphics g, int x, int y) {
        line(g, x, y - 4, x, y + 4, RadarGuiTheme.C_ACCENT);
        line(g, x, y - 3, x + 16, y - 3, RadarGuiTheme.C_ACCENT);
        line(g, x, y + 3, x + 16, y + 3, RadarGuiTheme.C_ACCENT);
        line(g, x + 16, y - 3, x + 22, y - 2, RadarGuiTheme.C_ACCENT);
        line(g, x + 16, y + 3, x + 22, y + 2, RadarGuiTheme.C_ACCENT);
        line(g, x + 22, y - 2, x + 30, y, RadarGuiTheme.C_ACCENT);
        line(g, x + 22, y + 2, x + 30, y, RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawCircle(g, x + 3, y, 1, RadarGuiTheme.C_ACCENT);
    }

    private static void pistonLine(GuiGraphics g, int x, int y, int len, float roll, int color) {
        line(g, x, y - 7, x, y + 7, color);
        if (len <= 1) return;
        line(g, x, y - 2, x + len, y - 2, color);
        line(g, x, y + 2, x + len, y + 2, color);
        line(g, x + len, y - 8, x + len + 4, y - 8, color);
        line(g, x + len, y + 8, x + len + 4, y + 8, color);
        line(g, x + len, y - 8, x + len, y + 8, color);
        line(g, x + len + 4, y - 8, x + len + 4, y + 8, color);
        for (int i = 0; i < len / 9; i++) {
            int rx = x + 8 + i * 9;
            RadarGuiTheme.drawCircle(g, rx, y, 4, color);
            int tx = rx + (int) (Math.cos(roll + i) * 4);
            int ty = y + (int) (Math.sin(roll + i) * 4);
            line(g, rx, y, tx, ty, color);
        }
    }

    private static void shellLine(GuiGraphics g, int x, int y, int color) {
        line(g, x, y - 6, x + 16, y - 6, color);
        line(g, x, y + 6, x + 16, y + 6, color);
        line(g, x, y - 6, x, y + 6, color);
        line(g, x + 16, y - 6, x + 24, y, color);
        line(g, x + 16, y + 6, x + 24, y, color);
        line(g, x + 6, y - 8, x + 6, y + 8, color);
        line(g, x + 8, y - 8, x + 8, y + 8, color);
    }

    private static void cartLine(GuiGraphics g, int x, int y, int power, int lit, boolean damp, int color) {
        line(g, x, y - 7, x + 16, y - 7, color);
        line(g, x, y + 7, x + 16, y + 7, color);
        line(g, x, y - 9, x, y + 9, color);
        line(g, x + 16, y - 7, x + 16, y + 7, color);
        int n = Math.max(1, power);
        for (int i = 0; i < n; i++) {
            int px = x + 3 + i * 3;
            if (damp) RadarGuiTheme.drawDashedLine(g, px, y - 3, px, y + 3, i < lit ? color : RadarGuiTheme.C_ACCENT_DIM, 1, 1);
            else line(g, px, y - 3, px, y + 3, i < lit ? color : RadarGuiTheme.C_ACCENT_DIM);
            if (i == lit - 1) line(g, px, y - 4, px, y - 3, color);
        }
    }

    private static void muzzle(GuiGraphics g, int x, int y, boolean ready) {
        RadarGuiTheme.drawCircle(g, x, y, 8, RadarGuiTheme.C_ACCENT);
        line(g, x - 11, y, x + 11, y, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x, y - 11, x, y + 11, RadarGuiTheme.C_ACCENT_DIM);
        if (ready) {
            g.fill(x - 1, y - 1, x + 2, y + 2, RadarGuiTheme.C_ACCENT);
            line(g, x + 6, y - 6, x + 10, y - 10, RadarGuiTheme.C_ACCENT);
        }
    }

    private static void hook(GuiGraphics g, int x, int y, int color) {
        line(g, x - 4, y, x + 4, y, color);
        line(g, x - 4, y, x - 4, y + 6, color);
        line(g, x + 4, y, x + 4, y + 6, color);
        line(g, x - 4, y + 6, x + 4, y + 6, color);
    }

    private static void chain(GuiGraphics g, int x, int y0, int y1, int shift, int color) {
        int top = Math.min(y0, y1);
        int bot = Math.max(y0, y1);
        for (int yy = top + shift; yy < bot; yy += 6) {
            RadarGuiTheme.drawBorder(g, x, yy, 5, 4, color);
        }
    }

    private static void arc(GuiGraphics g, int x0, int y0, int cx, int cy, int x1, int y1, int color) {
        int[] prev = quad(0f, x0, y0, cx, cy, x1, y1);
        for (int i = 1; i <= 12; i++) {
            int[] p = quad(i / 12f, x0, y0, cx, cy, x1, y1);
            if ((i & 1) == 0) line(g, prev[0], prev[1], p[0], p[1], color);
            prev = p;
        }
    }

    private static void ghostShell(GuiGraphics g, int x0, int y0, int cx, int cy, int x1, int y1, float t) {
        shellAt(g, x0, y0, cx, cy, x1, y1, t, RadarGuiTheme.C_ACCENT);
        if (t > 0.08f) shellAt(g, x0, y0, cx, cy, x1, y1, t - 0.08f, 0x883CFF6A);
        if (t > 0.16f) shellAt(g, x0, y0, cx, cy, x1, y1, t - 0.16f, 0x443CFF6A);
    }

    private static void shellAt(GuiGraphics g, int x0, int y0, int cx, int cy, int x1, int y1, float t, int color) {
        int[] p = quad(clamp01(t), x0, y0, cx, cy, x1, y1);
        shellLine(g, p[0] - 12, p[1], color);
    }

    private static void burst(GuiGraphics g, int x, int y, float len, int color) {
        if (len < 1f) return;
        int n = Math.max(3, (int) len);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4.0;
            line(g, x, y, x + (int) (Math.cos(a) * n), y + (int) (Math.sin(a) * n), color);
        }
    }

    private static void cross(GuiGraphics g, int x, int y, int r, int color) {
        line(g, x - r, y, x + r, y, color);
        line(g, x, y - r, x, y + r, color);
    }

    private static int[] quad(float t, int x0, int y0, int cx, int cy, int x1, int y1) {
        float u = 1f - t;
        return new int[] {
                (int) (u * u * x0 + 2f * u * t * cx + t * t * x1),
                (int) (u * u * y0 + 2f * u * t * cy + t * t * y1)
        };
    }

    private static float ease(float t) {
        t = clamp01(t);
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    private static float settle(float t) {
        t = clamp01(t);
        float c1 = 1.4f;
        float c3 = c1 + 1f;
        return 1f + c3 * (t - 1f) * (t - 1f) * (t - 1f) + c1 * (t - 1f) * (t - 1f);
    }

    private static float clamp01(float t) {
        return t < 0f ? 0f : Math.min(1f, t);
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        RadarGuiTheme.drawLine(g, x0, y0, x1, y1, color);
    }

    private static void paintRack(GuiGraphics g, Font font, int left, int top, MagazineMenu menu,
                                  MagazineZone zone, MagazineConsoleAnim anim, long now) {
        int rackY = top + MagazineMenu.RACK_Y;
        int cells = MagazineReadyRack.COUNT;
        boolean shifting = anim != null && now < anim.shiftUntil;
        float u = shifting ? ease(1f - (anim.shiftUntil - now) / 400f) : 1f;
        ItemStack carried = menu.getCarried();
        boolean carrying = MagazineReadyRack.isShell(carried);
        boolean blink = (now / 140L) % 2L == 0L;
        boolean locked = zone != null && zone.rack.locked;
        g.drawString(font, locked ? "顺序已锁定" : "待发弹药架", left + 250, top + 8,
                locked ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM, false);
        int clipL = left + 12;
        int clipR = left + 14 + MagazineMenu.CELL_W * cells;
        g.enableScissor(clipL, rackY, clipR, top + MagazineMenu.SLOT_Y + 16);
        for (int i = 0; i < cells; i++) {
            ItemStack stack = ItemStack.EMPTY;
            boolean ghost = false;
            if (zone != null) {
                stack = zone.rack.shells.getStackInSlot(i);
                ghost = stack.isEmpty() && zone.rack.ghost(i);
                if (ghost) stack = zone.rack.wanted(i);
            }
            boolean rising = anim != null && now < anim.riseUntil[i] && !stack.isEmpty();
            float index = i;
            if (shifting && !rising) index = i + (1f - u);
            int x = left + 14 + Math.round(index * MagazineMenu.CELL_W);
            int y = rackY;
            if (rising) {
                float ru = ease(1f - (anim.riseUntil[i] - now) / 400f);
                int from = top + MagazineMenu.SLOT_Y;
                y = from + Math.round((rackY - from) * ru);
            }
            int sx = left + MagazineMenu.rackSlotX(i);
            int sy = top + MagazineMenu.rackSlotY();
            g.fill(sx, sy, sx + 16, sy + 16, RadarGuiTheme.C_BG);
            boolean empty = stack.isEmpty();
            int frame = empty && carrying && blink ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
            RadarGuiTheme.drawBorder(g, x + 2, y, MagazineMenu.CELL_W - 6, MagazineMenu.RACK_H - 4, frame);
            if (!empty) {
                projectile(g, x + MagazineMenu.CELL_W / 2, y + 4, 92, stack, ghost);
                int tx = x + 4;
                int tw = MagazineMenu.CELL_W - 8;
                g.drawString(font, fitWidth(font, trimName(stack.getHoverName().getString(), 6), tw),
                        tx, y + 100, ghost ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT, false);
                MagazineFuzeRead fuze = MagazineFuzeRead.of(stack);
                g.drawString(font, fitWidth(font, fuze.name, tw), tx, y + 110, RadarGuiTheme.C_ACCENT_DIM, false);
                String third = ghost ? "缺" : fuze.detail;
                if (!third.isEmpty()) {
                    g.drawString(font, fitWidth(font, third, tw), tx, y + 120,
                            ghost ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT_DIM, false);
                }
            }
        }
        g.disableScissor();
        paintLock(g, font, left, top, zone, anim, now);
        g.drawString(font, "弹药库", left + 16, top + MagazineMenu.SLOT_Y - 10, RadarGuiTheme.C_ACCENT_DIM, false);
    }


    private static void projectile(GuiGraphics g, int cx, int top, int h, ItemStack stack, boolean dashed) {
        String path = "";
        if (stack != null && !stack.isEmpty()) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id != null) path = id.getPath();
        }
        boolean blunt = path.contains("he") || path.contains("explosive") || path.contains("shrapnel");
        int nose = blunt ? h / 6 : (path.contains("ap") || path.contains("shot") ? h / 3 : h / 4);
        int color = dashed ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT;
        int bodyTop = top + nose;
        int base = top + h;
        int hw = 7;
        int tip = cx;
        if (dashed) {
            RadarGuiTheme.drawDashedLine(g, tip, top, cx - hw, bodyTop, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, tip, top, cx + hw, bodyTop, color, 2, 2);
            RadarGuiTheme.drawDashedLine(g, cx - hw, bodyTop, cx - hw, base, color, 3, 2);
            RadarGuiTheme.drawDashedLine(g, cx + hw, bodyTop, cx + hw, base, color, 3, 2);
            RadarGuiTheme.drawDashedLine(g, cx - hw, base, cx + hw, base, color, 2, 2);
        } else {
            line(g, tip, top, cx - hw, bodyTop, color);
            line(g, tip, top, cx + hw, bodyTop, color);
            line(g, cx - hw, bodyTop, cx - hw, base, color);
            line(g, cx + hw, bodyTop, cx + hw, base, color);
            line(g, cx - hw, base, cx + hw, base, color);
            line(g, cx - hw, bodyTop + 3, cx + hw, bodyTop + 3, color);
            line(g, cx - hw - 2, base - 12, cx + hw + 2, base - 12, color);
            line(g, cx - hw - 2, base - 8, cx + hw + 2, base - 8, color);
            line(g, cx - hw, bodyTop + (base - bodyTop) / 2, cx + hw, bodyTop + (base - bodyTop) / 2, RadarGuiTheme.C_ACCENT_DIM);
        }
    }

    private static ItemStack coming(MagazineZone zone, MagazineMountBind bind) {
        if (bind != null && bind.hoisted != null && !bind.hoisted.isEmpty()) return bind.hoisted;
        if (zone == null) return ItemStack.EMPTY;
        return zone.rack.front();
    }

    private static void paintPlates(GuiGraphics g, Font font, int left, int top, MagazineMenu menu,
                                    MagazineZone zone, MagazineMountBind focus, MagazineConsoleAnim anim,
                                    long now, int mouseX, int mouseY) {
        int slots = menu.magSlotCount();
        int rackX = left + MagazineMenu.leftWell();
        int rackY = top + MagazineMenu.RACK_Y;
        int rackW = MagazineMenu.WIDTH - 28;
        int well = MagazineMenu.wellW();
        int shell = shellSlot(zone, focus);
        int powder = powderSlot(zone);
        boolean qf = focus != null && focus.quickfire;
        boolean hoisting = focus != null && focus.phase == MagazineMountBind.HOIST;
        int mid = rackY + 18;
        int centerX = rackX + well + 8;
        int centerR = rackX + rackW - well - 8;
        rails(g, centerX, mid, Math.max(8, centerR - centerX));
        paintWell(g, font, left, top, 0, zone, focus, anim, now, mouseX, mouseY, shell, hoisting);
        if (slots > 1) paintWell(g, font, left, top, 1, zone, focus, anim, now, mouseX, mouseY, shell, hoisting);
        paintMarriage(g, font, left, top, zone, focus, anim, now, shell, powder, qf, hoisting, centerX, mid);
        int chainX = left + 16;
        int chainTop = top + MagazineMenu.THEATER_Y + 28;
        int chainBot = rackY + 2;
        int chainColor = hoisting ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        chain(g, chainX, chainTop, chainBot, (int) ((now / 80L) % 6L), chainColor);
        long beat = now % 4000L;
        if (qf && !hoisting && shell >= 0 && powder >= 0 && beat < 280L) {
            RadarGuiTheme.drawBorder(g, chainX, chainBot - 8, 5, 4, RadarGuiTheme.C_ACCENT);
        }
        for (int i = 2; i < slots; i++) {
            paintExtra(g, font, left, top, i, zone, anim, now, mouseX, mouseY);
        }
        paintSwapFlight(g, left, top, zone, focus, anim, now, shell, centerX, mid);
    }

    private static void paintWell(GuiGraphics g, Font font, int left, int top, int index, MagazineZone zone,
                                  MagazineMountBind focus, MagazineConsoleAnim anim, long now,
                                  int mouseX, int mouseY, int shell, boolean hoisting) {
        int x = left + (index == 0 ? MagazineMenu.leftWell() : MagazineMenu.rightWell());
        int y = top + MagazineMenu.RACK_Y;
        int w = MagazineMenu.wellW();
        cage(g, x, y, w, MagazineMenu.RACK_H);
        int sx = left + MagazineMenu.slotX(index);
        int sy = top + MagazineMenu.slotY(index);
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, RadarGuiTheme.C_BG);
        ItemStack stack = stackIn(zone, index);
        boolean powder = MagazineAmmoSize.isPowder(stack);
        boolean lifting = hoisting && index == shell;
        if (!stack.isEmpty() && !lifting) {
            if (powder) cartLine(g, sx, y + 16, chargeOf(zone, focus), chargeOf(zone, focus),
                    MagazineAmmoSize.damp(stack), RadarGuiTheme.C_ACCENT);
            else if (focus != null && focus.quickfire) miniCartridge(g, sx, y + 16);
            else shellLine(g, sx, y + 16, RadarGuiTheme.C_ACCENT);
        }
        String kind = stack.isEmpty() ? "空" : powder ? "药筒" : "弹头";
        int color = powder || stack.isEmpty() ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT;
        int tx = x + 40;
        g.drawString(font, kind, tx, y + 6, color, false);
        if (!stack.isEmpty()) {
            if (powder) {
                int power = Math.min(4, MagazineAmmoSize.cartridgePower(stack));
                String dose = "装药 " + power + (MagazineAmmoSize.damp(stack) ? " 潮" : "");
                g.drawString(font, dose, tx, y + 16, color, false);
                for (int p = 0; p < 4; p++) {
                    int ink = p < power ? color : RadarGuiTheme.C_ACCENT_DIM;
                    if (MagazineAmmoSize.damp(stack)) {
                        RadarGuiTheme.drawDashedLine(g, tx + p * 8, y + 28, tx + p * 8 + 5, y + 28, ink, 1, 1);
                    } else {
                        line(g, tx + p * 8, y + 28, tx + p * 8 + 5, y + 28, ink);
                    }
                }
            } else {
                g.drawString(font, fitWidth(font, trimName(stack.getHoverName().getString(), 8), w - 46),
                        tx, y + 16, color, false);
            }
            g.drawString(font, "余 " + stack.getCount(), tx, y + 36, RadarGuiTheme.C_ACCENT_DIM, false);
        }
        if (index == shell && !powder) {
            RadarGuiTheme.drawBorder(g, sx - 1, sy - 1, 18, 18, RadarGuiTheme.C_ACCENT);
        }
        if (hit(mouseX, mouseY, sx, sy, 16, 16)) {
            RadarGuiTheme.drawCornerBrackets(g, sx - 2, sy - 2, 20, 20, RadarGuiTheme.C_ACCENT, 4);
        }
        if (anim != null && anim.wellHot(index)) {
            RadarGuiTheme.drawCornerBrackets(g, x, y, w, MagazineMenu.RACK_H, RadarGuiTheme.C_ACCENT, 6);
        }
        if (anim != null && anim.selectHot(index)) {
            float u = 1f - (anim.selectUntil - now) / 280f;
            trace(g, x, y, w, MagazineMenu.RACK_H, u);
        }
    }

    private static void paintExtra(GuiGraphics g, Font font, int left, int top, int index, MagazineZone zone,
                                   MagazineConsoleAnim anim, long now, int mouseX, int mouseY) {
        int sx = left + MagazineMenu.slotX(index);
        int sy = top + MagazineMenu.slotY(index);
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, RadarGuiTheme.C_BG);
        cage(g, sx - 2, sy - 2, 20, 20);
        ItemStack stack = stackIn(zone, index);
        if (!stack.isEmpty()) {
            if (MagazineAmmoSize.isPowder(stack)) cartLine(g, sx, sy + 8, 1, 1, MagazineAmmoSize.damp(stack), RadarGuiTheme.C_ACCENT_DIM);
            else shellLine(g, sx - 4, sy + 8, RadarGuiTheme.C_ACCENT);
        }
        if (hit(mouseX, mouseY, sx, sy, 16, 16)) {
            RadarGuiTheme.drawCornerBrackets(g, sx - 2, sy - 2, 20, 20, RadarGuiTheme.C_ACCENT, 4);
        }
        if (anim != null && anim.selectHot(index)) {
            float u = 1f - (anim.selectUntil - now) / 280f;
            trace(g, sx - 3, sy - 3, 22, 22, u);
        }
    }

    private static void paintMarriage(GuiGraphics g, Font font, int left, int top, MagazineZone zone,
                                      MagazineMountBind focus, MagazineConsoleAnim anim, long now,
                                      int shell, int powder, boolean qf, boolean hoisting, int centerX, int mid) {
        ItemStack shellStack = stackIn(zone, shell);
        ItemStack powderStack = stackIn(zone, powder);
        int charge = powderStack.isEmpty() ? 0 : Math.min(4, MagazineAmmoSize.cartridgePower(powderStack));
        boolean damp = !powderStack.isEmpty() && MagazineAmmoSize.damp(powderStack);
        if (shellStack.isEmpty()) {
            g.drawString(font, "等待弹头", centerX, mid - 4, RadarGuiTheme.C_ACCENT_DIM, false);
            return;
        }
        if (hoisting) {
            g.drawString(font, "扬弹", centerX, mid - 4, RadarGuiTheme.C_ACCENT, false);
            return;
        }
        String name = fitWidth(font, trimName(shellStack.getHoverName().getString(), 8), 96);
        if (!qf) {
            shellLine(g, centerX, mid, RadarGuiTheme.C_ACCENT);
            int bags = focus == null ? 0 : focus.powder;
            int focusIndex = focus == null || zone == null ? -1 : zone.mounts.indexOf(focus);
            boolean sliding = anim != null && focusIndex == anim.powderSlideMount && now < anim.powderSlideUntil;
            float u = sliding ? ease(1f - (anim.powderSlideUntil - now) / 200f) : 1f;
            int dir = sliding ? anim.powderDir : 0;
            int rightX = left + MagazineMenu.slotX(Math.max(0, powder)) + 8;
            for (int i = 0; i < bags; i++) {
                int settled = centerX + 28 + i * 12;
                int bx = settled;
                if (sliding && dir > 0 && i == bags - 1) bx = rightX + (int) ((settled - rightX) * u);
                bagMark(g, bx, mid);
            }
            if (sliding && dir < 0) {
                int from = centerX + 28 + bags * 12;
                bagMark(g, from + (int) ((rightX - from) * u), mid);
            }
            String dose = powderStack.isEmpty() ? "装药 无" : "装药 " + charge + (damp ? " 潮" : "");
            g.drawString(font, name + "  " + dose, centerX, mid + 14, RadarGuiTheme.C_ACCENT, false);
            return;
        }
        long beat = now % 4000L;
        boolean playing = powder >= 0 && beat < 700L;
        float marry = playing ? beat / 700f : 1f;
        if (!playing || marry >= 0.40f) {
            int lit = !playing ? Math.max(charge, 0) : (int) Math.ceil(((marry - 0.40f) / 0.60f) * Math.max(1, charge));
            if (powderStack.isEmpty()) {
                shellLine(g, centerX, mid, RadarGuiTheme.C_ACCENT);
            } else {
                cartridge(g, centerX, mid, Math.max(1, charge), lit, damp, marry > 0.85f, RadarGuiTheme.C_ACCENT);
                if (playing) line(g, centerX + 34, mid - 8, centerX + 34, mid + 8, RadarGuiTheme.C_ACCENT);
            }
        } else {
            float slide = ease(marry / 0.40f);
            int from = left + MagazineMenu.slotX(shell);
            int mouth = centerX + 8;
            int x = from + (int) ((mouth - from) * slide);
            if (!powderStack.isEmpty()) cartLine(g, centerX + 28, mid, Math.max(1, charge), 0, damp, RadarGuiTheme.C_ACCENT_DIM);
            shellLine(g, x, mid, RadarGuiTheme.C_ACCENT);
        }
        String state = !playing || marry >= 0.55f ? "定装" : "分置";
        String dose = powderStack.isEmpty() ? "装药 无" : "装药 " + charge + (damp ? " 潮" : "");
        g.drawString(font, state + "  " + name, centerX, mid + 14, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, dose, centerX, mid + 24, RadarGuiTheme.C_ACCENT_DIM, false);
    }

    private static void paintSwapFlight(GuiGraphics g, int left, int top, MagazineZone zone, MagazineMountBind focus,
                                        MagazineConsoleAnim anim, long now, int shell, int centerX, int mid) {
        if (anim == null || now >= anim.selectUntil || anim.selected < 0) return;
        ItemStack moving = stackIn(zone, anim.selected);
        if (moving.isEmpty() || MagazineAmmoSize.isPowder(moving)) return;
        float raw = 1f - (anim.selectUntil - now) / 280f;
        int x0 = left + MagazineMenu.slotX(anim.selected) + 4;
        int y0 = top + MagazineMenu.slotY(anim.selected) + 8;
        int well = shell >= 0 ? shell : 0;
        int x1 = left + MagazineMenu.slotX(well) + 4;
        int y1 = top + MagazineMenu.RACK_Y + 16;
        int x2 = centerX;
        int y2 = mid;
        int x;
        int y;
        if (raw < 0.5f) {
            float e = ease(raw / 0.5f);
            x = x0 + (int) ((x1 - x0) * e);
            y = y0 + (int) ((y1 - y0) * e);
        } else {
            float e = ease((raw - 0.5f) / 0.5f);
            x = x1 + (int) ((x2 - x1) * e);
            y = y1 + (int) ((y2 - y1) * e);
        }
        if (focus != null && focus.quickfire) miniCartridge(g, x, y);
        else shellLine(g, x, y, RadarGuiTheme.C_ACCENT);
    }

    private static void cage(GuiGraphics g, int x, int y, int w, int h) {
        int color = RadarGuiTheme.C_ACCENT_DIM;
        line(g, x, y, x + w, y, color);
        line(g, x, y + h, x + w, y + h, color);
        line(g, x, y, x, y + h, color);
        line(g, x + w, y, x + w, y + h, color);
        line(g, x + 6, y + 2, x + 6, y + h - 2, color);
        line(g, x + w - 6, y + 2, x + w - 6, y + h - 2, color);
    }

    private static void bagMark(GuiGraphics g, int x, int y) {
        line(g, x, y - 5, x + 8, y - 5, RadarGuiTheme.C_ACCENT);
        line(g, x, y + 5, x + 8, y + 5, RadarGuiTheme.C_ACCENT);
        line(g, x, y - 5, x, y + 5, RadarGuiTheme.C_ACCENT);
        line(g, x + 8, y - 5, x + 8, y + 5, RadarGuiTheme.C_ACCENT);
    }

    private static ItemStack stackIn(MagazineZone zone, int slot) {
        if (zone == null || slot < 0 || slot >= zone.activeSlots()) return ItemStack.EMPTY;
        return zone.items.getStackInSlot(slot);
    }

    private static int powderSlot(MagazineZone zone) {
        if (zone == null) return -1;
        for (int i = 0; i < zone.activeSlots(); i++) {
            if (MagazineAmmoSize.isPowder(zone.items.getStackInSlot(i))) return i;
        }
        return -1;
    }

    private static String trimName(String name, int n) {
        if (name == null || name.isEmpty()) return "";
        return name.length() <= n ? name : name.substring(0, n);
    }

    private static String fitWidth(Font font, String text, int max) {
        if (text == null || text.isEmpty() || font.width(text) <= max) return text == null ? "" : text;
        int n = text.length();
        while (n > 1 && font.width(text.substring(0, n)) > max) n--;
        return text.substring(0, Math.max(1, n));
    }

    private static void paintCards(GuiGraphics g, Font font, int left, int top, int slots, MagazineZone zone,
                                   MagazineMountBind focus, int eff, MagazineConsoleAnim anim,
                                   int mouseX, int mouseY, long now, float pulse) {
        int y0 = top + MagazineMenu.cardY(slots);
        int span = MagazineMenu.WIDTH - 28;
        if (zone == null || zone.mounts.isEmpty()) {
            RadarGuiTheme.drawInsetPanel(g, left + 14, y0, span, MagazineMenu.CARD_H);
            g.drawString(font, "没有炮架", left + 24, y0 + 28, RadarGuiTheme.C_MUTED, false);
            return;
        }
        int n = Math.min(MagazineMenu.MOUNT_LINES, zone.mounts.size());
        int colW = (span - 4) / 2;
        int stride = MagazineMenu.CARD_H + 4;
        for (int i = 0; i < n; i++) {
            MagazineMountBind b = zone.mounts.get(i);
            int y = y0 + i * stride;
            boolean live = b.phase != MagazineMountBind.IDLE || (pulse > 0.82f && b.boreFull);
            RadarGuiTheme.drawFactoryCard(g, left + 14, y, span, MagazineMenu.CARD_H, live, false);
            int c0 = left + 14;
            int c1 = c0 + colW + 4;
            line(g, c1 - 2, y + 6, c1 - 2, y + MagazineMenu.CARD_H - 6, RadarGuiTheme.C_ACCENT_DIM);
            float beat = anim == null
                    ? (b.phaseNeed <= 0 ? 0f : Math.min(1f, b.phaseTicks / (float) b.phaseNeed))
                    : anim.beat(i, b.phase, b.phaseTicks, b.phaseNeed);
            paintGunCol(g, font, c0, y, colW, zone, b, i, eff, anim, mouseX, mouseY);
            paintBoreCol(g, font, c1, y, colW, zone, b, beat);
        }
    }

    private static void paintGunCol(GuiGraphics g, Font font, int x, int y, int w, MagazineZone zone,
                                    MagazineMountBind b, int index, int eff, MagazineConsoleAnim anim,
                                    int mouseX, int mouseY) {
        ItemStack round = coming(zone, b);
        int size = round.isEmpty() ? 4 : MagazineAmmoSize.of(round);
        String sec = b.fail == 1 ? "未接通" : MagazineFeedTime.secondsText(
                MagazineFeedTime.cycleTicks(size, MagazineFeedTime.distance(zone.members, b.pos),
                        zone.volume(), b.powder, eff));
        g.drawString(font, (index + 1) + "  " + b.phaseText(), x + 6, y + 6, RadarGuiTheme.C_TEXT, false);
        g.drawString(font, sec, x + w - 6 - font.width(sec), y + 6, RadarGuiTheme.C_ACCENT, false);
        if (b.quickfire) {
            miniCartridge(g, x + 8, y + 36);
            g.drawString(font, "定装", x + 6, y + 56, RadarGuiTheme.C_ACCENT, false);
            return;
        }
        int cy = y + 28;
        cellFrame(g, x + 6, cy);
        cellFrame(g, x + 32, cy);
        if (b.boreFull || b.seatKind == 2) {
            line(g, x + 9, cy + 3, x + 9, cy + 9, RadarGuiTheme.C_ACCENT);
            line(g, x + 9, cy + 3, x + 20, cy + 3, RadarGuiTheme.C_ACCENT);
            line(g, x + 9, cy + 9, x + 20, cy + 9, RadarGuiTheme.C_ACCENT);
            line(g, x + 20, cy + 3, x + 20, cy + 9, RadarGuiTheme.C_ACCENT);
        }
        if (b.shellInBore) {
            int sx = x + 36;
            line(g, sx, cy + 6, sx + 8, cy + 2, RadarGuiTheme.C_ACCENT);
            line(g, sx, cy + 6, sx + 8, cy + 10, RadarGuiTheme.C_ACCENT);
        }
        boolean press = anim != null && anim.held;
        boolean minus = hit(mouseX, mouseY, x + 6, y + 54, 12, 10);
        boolean plus = hit(mouseX, mouseY, x + 48, y + 54, 12, 10);
        button(g, font, x + 6, y + 54, 12, "-", minus, press && minus);
        g.drawString(font, "药 " + b.powder, x + 22, y + 56, RadarGuiTheme.C_ACCENT, false);
        button(g, font, x + 48, y + 54, 12, "+", plus, press && plus);
    }

    private static void cellFrame(GuiGraphics g, int x, int y) {
        line(g, x, y, x + 22, y, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x, y + 12, x + 22, y + 12, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x, y, x, y + 12, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x + 22, y, x + 22, y + 12, RadarGuiTheme.C_ACCENT_DIM);
    }

    private static void paintBoreCol(GuiGraphics g, Font font, int x, int y, int w, MagazineZone zone,
                                     MagazineMountBind b, float beat) {
        boolean hoisting = b.phase == MagazineMountBind.HOIST;
        float reveal = hoisting ? (beat < 0.80f ? 0f : ease((beat - 0.80f) / 0.20f)) : 1f;
        boolean inBore = b.boreFull || b.seatKind == 2 || b.shellInBore || (hoisting && beat >= 0.80f);
        int color = inBore && reveal > 0.85f ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM;
        g.drawString(font, "在膛", x + 6, y + 6, color, false);
        String loaded = b.loadedName == null ? "" : b.loadedName;
        ItemStack stack = coming(zone, b);
        if (inBore && !loaded.isEmpty()) {
            clipText(g, font, trimName(loaded), x + 6, y + 20, color, reveal);
        } else if (stack.isEmpty() && !inBore) {
            g.drawString(font, "空膛", x + 6, y + 22, RadarGuiTheme.C_ACCENT_DIM, false);
            return;
        } else if (!stack.isEmpty()) {
            clipText(g, font, trimName(stack.getHoverName().getString()), x + 6, y + 20, color, inBore ? reveal : 1f);
        } else if (inBore) {
            g.drawString(font, "在膛", x + 6, y + 22, color, false);
        }
        if (inBore && reveal <= 0f) return;
        int charge = chargeOf(zone, b);
        String dose = "装药 " + charge + (dampOf(zone, b) ? " 潮" : "");
        g.drawString(font, dose, x + 6, y + 34, color, false);
        int lit = !inBore || reveal >= 1f ? charge : (int) Math.ceil(reveal * charge);
        for (int i = 0; i < 4; i++) {
            line(g, x + 6 + i * 10, y + 48, x + 12 + i * 10, y + 48, i < lit ? color : RadarGuiTheme.C_ACCENT_DIM);
        }
    }

    private static void paintReadyCol(GuiGraphics g, Font font, int x, int y, int w, MagazineZone zone,
                                      MagazineMountBind b, MagazineConsoleAnim anim, long now, boolean swapHere) {
        int pick = anim != null && anim.selected >= 0 ? anim.selected : shellSlot(zone, b);
        ItemStack stack = stackAt(zone, pick);
        boolean full = b.boreFull || b.seatKind == 2;
        boolean swapping = swapHere && anim != null && now < anim.selectUntil;
        float u = swapping ? 1f - (anim.selectUntil - now) / 280f : 1f;
        int color = full ? RadarGuiTheme.C_ACCENT_DIM : RadarGuiTheme.C_ACCENT;
        if (stack.isEmpty()) {
            g.drawString(font, "等待弹头", x + 6, y + 6, RadarGuiTheme.C_ACCENT_DIM, false);
            return;
        }
        g.drawString(font, full ? "下一发" : "待发", x + 6, y + 6, color, false);
        String remain = "余 " + stack.getCount();
        g.drawString(font, remain, x + w - 4 - font.width(remain), y + 6, RadarGuiTheme.C_ACCENT_DIM, false);
        String name = trimName(stack.getHoverName().getString());
        if (swapping && u < 0.40f) {
            ItemStack old = stackAt(zone, anim.prevSelected);
            String oldName = old.isEmpty() ? name : trimName(old.getHoverName().getString());
            g.drawString(font, oldName, x + 6, y + 20, RadarGuiTheme.C_ACCENT_DIM, false);
            line(g, x + 6, y + 24, x + 6 + font.width(oldName), y + 24, RadarGuiTheme.C_ACCENT_DIM);
        } else {
            float reveal = !swapping || u >= 0.99f ? 1f : (u < 0.40f ? 0f : (u - 0.40f) / 0.60f);
            clipText(g, font, name, x + 6, y + 20, color, reveal);
        }
        int charge = chargeOf(zone, b);
        String dose = "装药 " + charge + (dampOf(zone, b) ? " 潮" : "");
        g.drawString(font, dose, x + 6, y + 32, color, false);
        float tickU = !swapping ? 1f : (u < 0.40f ? 0f : (u - 0.40f) / 0.60f);
        int lit = (int) Math.ceil(tickU * charge);
        for (int i = 0; i < 4; i++) {
            line(g, x + 6 + i * 8, y + 42, x + 11 + i * 8, y + 42, i < lit ? color : RadarGuiTheme.C_ACCENT_DIM);
        }
        int ry = y + 56;
        line(g, x + 6, ry - 5, x + 40, ry - 5, RadarGuiTheme.C_ACCENT_DIM);
        line(g, x + 6, ry + 5, x + 40, ry + 5, RadarGuiTheme.C_ACCENT_DIM);
        if (!swapping) {
            if (b.quickfire) miniCartridge(g, x + 8, ry);
            else shellLine(g, x + 8, ry, color);
            if (!full) {
                int sx = x + 8 + (int) (((now % 2000L) / 2000f) * 24);
                line(g, sx, ry - 6, sx, ry + 6, 0x553CFF6A);
            }
        }
    }

    private static ItemStack stackAt(MagazineZone zone, int slot) {
        if (zone == null || slot < 0 || slot >= zone.activeSlots()) return ItemStack.EMPTY;
        ItemStack stack = zone.items.getStackInSlot(slot);
        return stack.isEmpty() || MagazineAmmoSize.isPowder(stack) ? ItemStack.EMPTY : stack;
    }

    private static void trace(GuiGraphics g, int x, int y, int w, int h, float u) {
        int edge = (int) (clamp01(u) * 4f);
        int len = (int) (clamp01(u) * Math.max(w, h));
        if (edge == 0) line(g, x, y, x + Math.min(w, len), y, RadarGuiTheme.C_ACCENT);
        else if (edge == 1) line(g, x + w, y, x + w, y + Math.min(h, len), RadarGuiTheme.C_ACCENT);
        else if (edge == 2) line(g, x + w, y + h, x + w - Math.min(w, len), y + h, RadarGuiTheme.C_ACCENT);
        else line(g, x, y + h, x, y + h - Math.min(h, len), RadarGuiTheme.C_ACCENT);
    }

    private static void paintValve(GuiGraphics g, Font font, int left, int top, int slots, int mounts,
                                   int eff, int cook, boolean hot, String trip, int mouseX, int mouseY) {
        int y = top + MagazineMenu.valveY(slots, mounts);
        g.drawString(font, "装填", left + 16, y, RadarGuiTheme.C_MUTED, false);
        int barX = left + 44;
        RadarGuiTheme.drawProgressBar(g, barX, y + 1, 150, 8, hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT, eff / 100f);
        int ticks = 8;
        for (int i = 0; i <= ticks; i++) {
            int tx = barX + i * (150 / ticks);
            boolean on = eff >= i * (100 / ticks);
            line(g, tx, y - 3, tx, y + 1, on ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM);
        }
        int knob = barX + (int) (150 * (eff / 100f));
        line(g, knob, y - 4, knob, y + 12, hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawCircle(g, knob, y + 4, 3, hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT);
        String pct = eff + "%";
        g.drawString(font, pct, barX + 156, y, hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT, false);
        if (trip != null && !trip.isEmpty()) {
            int tripX = barX + 156 + font.width(pct) + 4;
            int room = left + 276 - tripX;
            int tw = font.width(trip);
            if (room > 24 && tw > 0) {
                float scale = tw <= room ? 1f : room / (float) tw;
                g.pose().pushPose();
                g.pose().translate(tripX, y + 1, 0);
                g.pose().scale(scale, scale, 1f);
                g.drawString(font, trip, 0, 0, RadarGuiTheme.C_ACCENT_DIM, false);
                g.pose().popPose();
            }
        }
        g.drawString(font, "殉爆 " + cook + "%", barX, y + 12, hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_MUTED, false);
        int arc = (int) (80 * (cook / 100f));
        g.fill(barX, y + 22, barX + 80, y + 24, 0xFF1A1210);
        if (arc > 0) g.fill(barX, y + 22, barX + arc, y + 24, hot ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT);
        button(g, font, left + 338, y, 68, "再绑", hit(mouseX, mouseY, left + 338, y, 68, 14));
    }

    private static void button(GuiGraphics g, Font font, int x, int y, int w, String text, boolean hover) {
        button(g, font, x, y, w, text, hover, false);
    }

    private static void button(GuiGraphics g, Font font, int x, int y, int w, String text, boolean hover, boolean pressed) {
        int dx = pressed ? 1 : 0;
        g.fill(x + dx, y + dx, x + w - dx, y + 14 - dx, hover ? RadarGuiTheme.C_BTN_HOVER : RadarGuiTheme.C_BTN);
        RadarGuiTheme.drawBorder(g, x + dx, y + dx, w - dx * 2, 14 - dx * 2, hover ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM);
        line(g, x + 1 + dx, y + 1 + dx, x + w - 1 - dx, y + 1 + dx, 0x663CFF6A);
        int tw = font.width(text);
        g.drawString(font, text, x + (w - tw) / 2, y + 3 + dx, hover ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
    }

    public static void paintShip(GuiGraphics g, Font font, int left, int top, int imageW, int imageH,
                                 MagazineZone zone, MagazineConsoleAnim anim, long now) {
        int[] rect = shipRect(left, top, imageW, imageH);
        int px = rect[0];
        int py = rect[1];
        int pw = rect[2];
        int ph = rect[3];
        g.fill(px, py, px + pw, py + ph, 0xFF030806);
        MagazineShipSide side = zone == null ? null : zone.shipSide;
        if (side == null || side.absent || side.w <= 0 || side.h <= 0) {
            g.drawString(font, "不在船上", px + 8, py + 8, RadarGuiTheme.C_ACCENT_DIM, false);
            RadarGuiTheme.drawBorder(g, px, py, pw, ph, RadarGuiTheme.C_ACCENT_DIM);
            return;
        }
        float[] view = shipView(rect, side, anim);
        float ox = view[0];
        float oy = view[1];
        float cell = view[2];
        g.enableScissor(px + 1, py + 1, px + pw - 1, py + ph - 1);
        int edge = RadarGuiTheme.C_ACCENT;
        for (int r = 0; r < side.h; r++) {
            for (int c = 0; c < side.w; c++) {
                if (!side.filled(c, r)) continue;
                int x0 = Math.round(ox + c * cell);
                int y0 = Math.round(oy + r * cell);
                int x1 = Math.round(ox + (c + 1) * cell);
                int y1 = Math.round(oy + (r + 1) * cell);
                if (x1 <= x0) x1 = x0 + 1;
                if (y1 <= y0) y1 = y0 + 1;
                g.fill(x0, y0, x1, y1, 0xFF1A5C3A);
                if (!side.filled(c - 1, r)) line(g, x0, y0, x0, y1, edge);
                if (!side.filled(c + 1, r)) line(g, x1, y0, x1, y1, edge);
                if (!side.filled(c, r - 1)) line(g, x0, y0, x1, y0, edge);
                if (!side.filled(c, r + 1)) line(g, x0, y1, x1, y1, edge);
            }
        }
        float pulse = 0.45f + 0.55f * (float) Math.sin(now / 180.0);
        if (zone != null) {
            int alpha = 50 + Math.round(70f * pulse);
            int ink = (alpha << 24) | 0x3CFF6A;
            for (BlockPos p : zone.members) {
                if (p == null) continue;
                fillSpan(g, ox, oy, cell, side.col(p.getX(), p.getZ()), side.row(p.getY()), side.sub, ink);
            }
        }
        for (int i = 0; i < side.zoneCount; i++) {
            if (side.zoneX == null || side.zoneY == null || side.zoneZ == null
                    || i >= side.zoneX.length || i >= side.zoneY.length || i >= side.zoneZ.length
                    || i >= side.zoneHp.length || i >= side.zoneMax.length) break;
            if (side.zoneHere != null && i < side.zoneHere.length && side.zoneHere[i] != 0) continue;
            fillSpan(g, ox, oy, cell, side.col(side.zoneX[i], side.zoneZ[i]), side.row(side.zoneY[i]),
                    side.sub, (70 << 24) | 0x3CFF6A);
        }
        int selected = zone == null ? -1 : zone.focusMount;
        for (int i = 0; i < side.mountCount; i++) {
            if (side.mountX == null || i >= side.mountX.length || i >= side.mountY.length || i >= side.mountZ.length) break;
            boolean bound = side.mountBound != null && i < side.mountBound.length && side.mountBound[i] != 0;
            boolean hot = bound && side.mountBind != null && i < side.mountBind.length && side.mountBind[i] == selected
                    && selected >= 0;
            int alpha = hot ? 80 + Math.round(120f * pulse) : (bound ? 110 : 50);
            int col = side.col(side.mountX[i], side.mountZ[i]);
            int row = side.row(side.mountY[i]);
            int span = Math.max(1, side.sub);
            fillSpan(g, ox, oy, cell, col, row, span, (alpha << 24) | 0x3CFF6A);
            int bx = Math.round(ox + col * cell);
            int by = Math.round(oy + row * cell);
            int mark = Math.max(2, Math.round(cell * span));
            RadarGuiTheme.drawCornerBrackets(g, bx - 1, by - 1, mark + 2, mark + 2,
                    hot ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_ACCENT_DIM, 3);
        }
        int keel = Math.round(oy + side.h * cell) + 3;
        if (keel > py + 8 && keel < py + ph - 16) {
            int xL = Math.round(ox);
            int xR = Math.round(ox + side.w * cell);
            line(g, xL, keel, xR, keel, 0xFF1E4C58);
            g.drawString(font, "水线", xL + 2, keel + 2, 0xFF6AA8B4, false);
        }
        g.disableScissor();
        int guns = 0;
        int racks = 0;
        if (side.lineKind != null) {
            for (int i = 0; i < side.lineCount && i < side.lineKind.length; i++) {
                if (side.lineKind[i] == MagazineShipSide.KIND_MISSILE) racks++;
                else guns++;
            }
        }
        int length = Math.max(1, (side.w / Math.max(1, side.sub)) * Math.max(1, side.step));
        g.fill(px, py + ph - 14, px + pw, py + ph, 0xEE030806);
        line(g, px + 6, py + ph - 10, px + 16, py + ph - 10, RadarGuiTheme.C_ACCENT);
        g.drawString(font, "炮管 " + guns, px + 18, py + ph - 11, RadarGuiTheme.C_ACCENT, false);
        line(g, px + 62, py + ph - 10, px + 72, py + ph - 10, RadarGuiTheme.C_ACCENT_DIM);
        g.drawString(font, "发射架 " + racks, px + 74, py + ph - 11, RadarGuiTheme.C_ACCENT_DIM, false);
        g.drawString(font, "约 " + length + " 格", px + pw - 52, py + ph - 11, RadarGuiTheme.C_ACCENT_DIM, false);
        RadarGuiTheme.drawBorder(g, px, py, pw, ph, RadarGuiTheme.C_ACCENT_DIM);
    }

    public static boolean hitShipPanel(int left, int top, int imageW, int imageH, double mx, double my) {
        int[] rect = shipRect(left, top, imageW, imageH);
        return mx >= rect[0] && mx < rect[0] + rect[2] && my >= rect[1] && my < rect[1] + rect[3];
    }

    public static boolean zoomShip(int left, int top, int imageW, int imageH, MagazineZone zone,
                                   MagazineConsoleAnim anim, double mx, double my, double delta) {
        if (anim == null || !hitShipPanel(left, top, imageW, imageH, mx, my)) return false;
        MagazineShipSide side = zone == null ? null : zone.shipSide;
        if (side == null || side.absent || side.w <= 0 || side.h <= 0) return false;
        int[] rect = shipRect(left, top, imageW, imageH);
        float[] view = shipView(rect, side, anim);
        float oldZoom = anim.shipZoom <= 0f ? 1f : anim.shipZoom;
        float oldCell = view[2];
        float next = oldZoom * (delta > 0 ? 1.1f : 1f / 1.1f);
        if (next < 0.6f) next = 0.6f;
        if (next > 8f) next = 8f;
        float fit = oldCell / oldZoom;
        float bx = (float) ((mx - view[0]) / Math.max(0.01f, oldCell));
        float by = (float) ((my - view[1]) / Math.max(0.01f, oldCell));
        float newCell = fit * next;
        anim.shipZoom = next;
        anim.shipPanX = (float) (mx - bx * newCell - rect[0] - (rect[2] - side.w * newCell) / 2f);
        anim.shipPanY = (float) (my - by * newCell - rect[1] - (rect[3] - side.h * newCell) / 2f);
        return true;
    }

    public static int hitShipMount(int left, int top, int imageW, int imageH, MagazineZone zone,
                                   MagazineConsoleAnim anim, double mx, double my) {
        MagazineShipSide side = zone == null ? null : zone.shipSide;
        if (side == null || side.absent || side.mountCount <= 0) return -1;
        if (!hitShipPanel(left, top, imageW, imageH, mx, my)) return -1;
        int[] rect = shipRect(left, top, imageW, imageH);
        float[] view = shipView(rect, side, anim);
        float ox = view[0];
        float oy = view[1];
        float cell = view[2];
        int reach = Math.max(8, Math.round(cell * Math.max(1, side.sub)));
        int best = -1;
        int bestD = reach * reach;
        for (int i = 0; i < side.mountCount; i++) {
            if (side.mountX == null || i >= side.mountX.length || i >= side.mountY.length || i >= side.mountZ.length) break;
            int span = Math.max(1, side.sub);
            float cx = ox + (side.col(side.mountX[i], side.mountZ[i]) + span * 0.5f) * cell;
            float cy = oy + (side.row(side.mountY[i]) + span * 0.5f) * cell;
            float dx = (float) mx - cx;
            float dy = (float) my - cy;
            int d = Math.round(dx * dx + dy * dy);
            if (d <= bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static int[] shipRect(int left, int top, int imageW, int imageH) {
        int gap = imageW - MagazineMenu.WIDTH;
        if (gap >= 160) {
            return new int[]{left + MagazineMenu.WIDTH + 6, top + 28,
                    Math.max(8, gap - 14), Math.max(8, imageH - 40)};
        }
        return new int[]{left + 14 + 196, top + MagazineMenu.PLATE_Y + 4,
                Math.max(8, MagazineMenu.WIDTH - 28 - 196), Math.max(8, MagazineMenu.PLATE_H - 28)};
    }

    private static float[] shipView(int[] rect, MagazineShipSide side, MagazineConsoleAnim anim) {
        float zoom = anim == null || anim.shipZoom <= 0f ? 1f : anim.shipZoom;
        if (zoom < 0.6f) zoom = 0.6f;
        if (zoom > 8f) zoom = 8f;
        float panX = anim == null ? 0f : anim.shipPanX;
        float panY = anim == null ? 0f : anim.shipPanY;
        float fit = Math.min(rect[2] / (float) Math.max(1, side.w), rect[3] / (float) Math.max(1, side.h));
        if (fit <= 0f) fit = 1f;
        float cell = fit * zoom;
        float ox = rect[0] + (rect[2] - side.w * cell) / 2f + panX;
        float oy = rect[1] + (rect[3] - side.h * cell) / 2f + panY;
        return new float[]{ox, oy, cell};
    }

    private static void fillCell(GuiGraphics g, float ox, float oy, float cell, int col, int row, int argb) {
        fillSpan(g, ox, oy, cell, col, row, 1, argb);
    }

    private static void fillSpan(GuiGraphics g, float ox, float oy, float cell, int col, int row, int span, int argb) {
        int n = Math.max(1, span);
        int x0 = Math.round(ox + col * cell);
        int y0 = Math.round(oy + row * cell);
        int x1 = Math.round(ox + (col + n) * cell);
        int y1 = Math.round(oy + (row + n) * cell);
        if (x1 <= x0) x1 = x0 + 1;
        if (y1 <= y0) y1 = y0 + 1;
        g.fill(x0, y0, x1, y1, argb);
    }

    public static boolean hitLock(int left, int top, double mx, double my) {
        int x = left + MagazineMenu.lockTrackX();
        int y = top + MagazineMenu.BELT_Y + 2;
        return hit(mx, my, x, y, 44, 36);
    }

    public static float lockU(int left, double mx) {
        float span = 28f;
        float u = (float) ((mx - (left + MagazineMenu.lockTrackX())) / span);
        if (u < 0f) return 0f;
        return Math.min(1f, u);
    }

    public static boolean hitRepair(int left, int top, int slots, int mounts, double mx, double my) {
        int y = top + MagazineMenu.valveY(slots, mounts);
        return hit(mx, my, left + 280, y, 52, 14);
    }

    public static boolean hitBind(int left, int top, int slots, int mounts, double mx, double my) {
        int y = top + MagazineMenu.valveY(slots, mounts);
        return hit(mx, my, left + 338, y, 68, 14);
    }

    public static boolean hitValve(int left, int top, int slots, int mounts, double mx, double my) {
        int y = top + MagazineMenu.valveY(slots, mounts);
        return mx >= left + 44 && mx <= left + 194 && my >= y - 2 && my <= y + 12;
    }

    public static int valveEff(int left, double mx) {
        return MagazineFeedTime.clampEfficiency((int) Math.round((mx - (left + 44)) * 100.0 / 150.0));
    }

    public static int cardScroll(MagazineConsoleAnim anim, int mounts) {
        int max = Math.max(0, mounts - MagazineMenu.MOUNT_LINES);
        int s = anim == null ? 0 : anim.cardScroll;
        if (s < 0) s = 0;
        if (s > max) s = max;
        if (anim != null) anim.cardScroll = s;
        return s;
    }

    public static boolean scrollCards(int left, int top, int slots, MagazineZone zone,
                                      MagazineConsoleAnim anim, double mx, double my, double delta) {
        if (anim == null || !overCards(left, top, slots, mx, my)) return false;
        int mounts = zone == null ? 0 : zone.mounts.size();
        int max = Math.max(0, mounts - MagazineMenu.MOUNT_LINES);
        if (delta > 0) anim.cardScroll--;
        else if (delta < 0) anim.cardScroll++;
        if (anim.cardScroll < 0) anim.cardScroll = 0;
        if (anim.cardScroll > max) anim.cardScroll = max;
        return true;
    }

    /** 点在可见炮座卡片上（药量按钮除外）时，返回 350 + 真实下标。 */
    public static int hitCard(int left, int top, int slots, MagazineZone zone,
                              MagazineConsoleAnim anim, double mx, double my) {
        if (zone == null || zone.mounts.isEmpty() || !overCards(left, top, slots, mx, my)) return -1;
        int scroll = cardScroll(anim, zone.mounts.size());
        int stride = MagazineMenu.CARD_H + 4;
        int y0 = top + MagazineMenu.cardY(slots);
        int row = (int) ((my - y0) / stride);
        if (row < 0 || row >= MagazineMenu.MOUNT_LINES) return -1;
        int real = scroll + row;
        if (real < 0 || real >= zone.mounts.size()) return -1;
        int y = y0 + row * stride;
        if (hit(mx, my, left + MagazineMenu.WIDTH - 46, y + 3, 22, 14)) return -1;
        if (!zone.mounts.get(real).quickfire) {
            if (hit(mx, my, left + 20, y + 18, 12, 10)) return -1;
            if (hit(mx, my, left + 62, y + 18, 12, 10)) return -1;
        }
        if (real >= MagazineShipSide.MAX_MOUNTS) return -1;
        return 350 + real;
    }

    private static boolean overCards(int left, int top, int slots, double mx, double my) {
        int y0 = top + MagazineMenu.cardY(slots);
        int h = MagazineMenu.MOUNT_LINES * (MagazineMenu.CARD_H + 4);
        return mx >= left + 14 && mx <= left + MagazineMenu.WIDTH - 14 && my >= y0 && my < y0 + h;
    }

    public static int hitDrop(int left, int top, int slots, MagazineZone zone,
                              MagazineConsoleAnim anim, double mx, double my) {
        if (zone == null || zone.mounts.isEmpty()) return -1;
        int scroll = cardScroll(anim, zone.mounts.size());
        int n = Math.min(MagazineMenu.MOUNT_LINES, Math.max(0, zone.mounts.size() - scroll));
        int stride = MagazineMenu.CARD_H + 4;
        int y0 = top + MagazineMenu.cardY(slots);
        int x = left + MagazineMenu.WIDTH - 46;
        for (int i = 0; i < n; i++) {
            int real = scroll + i;
            if (real >= MagazineShipSide.MAX_MOUNTS) break;
            if (hit(mx, my, x, y0 + i * stride + 3, 22, 14)) return 570 + real;
        }
        return -1;
    }

    public static int hitPowder(int left, int top, int slots, int mounts, MagazineZone zone,
                                MagazineConsoleAnim anim, double mx, double my) {
        int total = zone == null ? mounts : zone.mounts.size();
        int scroll = cardScroll(anim, total);
        int n = Math.min(MagazineMenu.MOUNT_LINES, Math.max(0, total - scroll));
        int stride = MagazineMenu.CARD_H + 4;
        for (int i = 0; i < n; i++) {
            int real = scroll + i;
            if (zone != null && real < zone.mounts.size() && zone.mounts.get(real).quickfire) continue;
            int y = top + MagazineMenu.cardY(slots) + i * stride + 18;
            if (hit(mx, my, left + 20, y, 12, 10)) return 510 + real;
            if (hit(mx, my, left + 62, y, 12, 10)) return 540 + real;
        }
        return -1;
    }

    public static int hitPlate(int left, int top, int slots, double mx, double my) {
        for (int i = 0; i < slots; i++) {
            int sx = left + MagazineMenu.slotX(i);
            int sy = top + MagazineMenu.slotY(i);
            if (i <= 1) {
                if (hit(mx, my, sx + 18, sy - 28, 78, 24)) return 430 + i;
            } else if (hit(mx, my, sx, sy - 11, 18, 10)) {
                return 430 + i;
            }
        }
        return -1;
    }

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static MagazineMountBind focus(MagazineZone zone) {
        if (zone == null || zone.mounts.isEmpty()) return null;
        if (zone.focusMount >= 0 && zone.focusMount < zone.mounts.size()) {
            return zone.mounts.get(zone.focusMount);
        }
        MagazineMountBind connected = null;
        MagazineMountBind other = null;
        for (MagazineMountBind b : zone.mounts) {
            if (b.phase != MagazineMountBind.IDLE) return b;
            if (connected == null && b.fail == 0) connected = b;
            if (other == null && b.fail != 1) other = b;
        }
        if (connected != null) return connected;
        if (other != null) return other;
        return zone.mounts.get(0);
    }

    private static int shellSlot(MagazineZone zone, MagazineMountBind bind) {
        if (zone == null) return -1;
        if (bind != null && bind.slot >= 0 && bind.slot < zone.activeSlots()) {
            ItemStack stack = zone.items.getStackInSlot(bind.slot);
            if (!stack.isEmpty() && !MagazineAmmoSize.isPowder(stack)) return bind.slot;
        }
        for (int i = 0; i < zone.activeSlots(); i++) {
            ItemStack stack = zone.items.getStackInSlot(i);
            if (!stack.isEmpty() && !MagazineAmmoSize.isPowder(stack)) return i;
        }
        return -1;
    }
}
