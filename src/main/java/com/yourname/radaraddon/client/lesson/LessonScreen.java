package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.ClientDisconnectGuard;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** 磷光思索播放器。ESC 回到 GAL，不结束对话会话。 */
public class LessonScreen extends Screen {

    private final Screen parent;
    private final LessonPlayer player;
    private boolean dragging;
    private boolean dragScene;
    private double lastMx;
    private double lastMy;
    private int sceneX, sceneY, sceneW, sceneH;
    private int consX, consY, consW, consH;

    public LessonScreen(Screen parent, LessonSpec spec) {
        super(Component.literal(spec == null ? "思索" : spec.title));
        this.parent = parent;
        this.player = new LessonPlayer(spec == null ? LessonLibrary.radarStation() : spec);
        LessonConsolePainter.warmup();
    }

    @Override
    public void tick() {
        if (ClientDisconnectGuard.closeIfSessionGone()) return;
        super.tick();
        player.tick();
    }

    private void layoutPanels() {
        int lb = RadarGuiTheme.letterboxH(height);
        int capH = 72;
        int top = lb + 26;
        int bot = height - lb - capH - 8;
        int fullW = width - 28;
        boolean split = player.consoleOpen();
        if (split) {
            float frac = Mth.clamp(player.consoleFrac, 0.34f, 0.78f);
            consW = Mth.clamp((int) (width * frac), 280, width - 160);
            consH = bot - top;
            consX = width - 14 - consW;
            consY = top;
            sceneX = 14;
            sceneY = top;
            sceneW = Math.max(120, consX - sceneX - 10);
            sceneH = consH;
        } else {
            consW = 0;
            consH = 0;
            consX = 0;
            consY = 0;
            sceneX = 14;
            sceneY = top;
            sceneW = fullW;
            sceneH = bot - top;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (ClientDisconnectGuard.closeIfSessionGone()) return;
        renderBackground(g);
        g.fillGradient(0, 0, width, height, 0xE0010302, 0xF8020806);
        RadarGuiTheme.drawHexWash(g, 0, 0, width, height);
        RadarGuiTheme.drawScanlines(g, 0, 0, width, height);
        RadarGuiTheme.drawLetterbox(g, width, height);
        RadarGuiTheme.drawCinematicFrame(g, width, height);
        layoutPanels();

        g.fill(sceneX, sceneY, sceneX + sceneW, sceneY + sceneH, 0xCC020806);
        RadarGuiTheme.drawBorder(g, sceneX, sceneY, sceneW, sceneH, RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawCornerBrackets(g, sceneX, sceneY, sceneW, sceneH, RadarGuiTheme.C_ACCENT, 14);
        LessonRenderer.render(g, player, sceneX + 6, sceneY + 6, sceneW - 12, sceneH - 12);

        if (consW > 0) {
            LessonConsolePainter.paint(g, font, player, consX, consY, consW, consH);
            LessonCursorPainter.paint(g, player.cursor);
        }

        int lb = RadarGuiTheme.letterboxH(height);
        int bx = 16;
        int by = height - lb - 70;
        int bw = width - 32;
        g.fillGradient(bx, by, bx + bw, by + 62, 0xF005100C, 0xF0030806);
        RadarGuiTheme.drawBorder(g, bx, by, bw, 62, RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawChip(g, font, "思索", bx + 8, by + 6, RadarGuiTheme.C_AMBER);
        g.drawString(font, player.spec.title, bx + 48, by + 7, RadarGuiTheme.C_MUTED, false);
        var lines = font.split(Component.literal(player.text), bw - 16);
        int ty = by + 20;
        for (int i = 0; i < lines.size() && i < 2; i++) {
            g.drawString(font, lines.get(i), bx + 8, ty, RadarGuiTheme.C_TEXT, false);
            ty += 11;
        }
        int barX = bx + 8;
        int barY = by + 50;
        int barW = bw - 16;
        g.fill(barX, barY, barX + barW, barY + 4, 0xFF06100A);
        int fill = (int) (barW * player.progress());
        g.fill(barX, barY, barX + fill, barY + 4, 0xCC3CFF6A);
        String hint = player.paused ? "空格继续  R重播  滚轮放大左侧  拖动旋转  ESC返回"
                : (player.done ? "R 重播   ESC 返回米露" : "空格暂停  滚轮放大左侧  拖动旋转  ESC返回");
        g.drawString(font, hint, 20, lb + 10, RadarGuiTheme.C_MUTED, false);
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 32) {
            player.paused = !player.paused;
            if (player.done) player.rewind();
            return true;
        }
        if (key == 82) {
            player.rewind();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            layoutPanels();
            dragging = true;
            dragScene = mx >= sceneX && mx <= sceneX + sceneW && my >= sceneY && my <= sceneY + sceneH;
            lastMx = mx;
            lastMy = my;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && dragScene) {
            player.wantYaw += (float) (mx - lastMx) * 0.6f;
            player.wantPitch = Mth.clamp(player.wantPitch + (float) (my - lastMy) * 0.4f, 8f, 70f);
            player.yaw = player.wantYaw;
            player.pitch = player.wantPitch;
            player.userLook = true;
            lastMx = mx;
            lastMy = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        layoutPanels();
        if (mx < sceneX || mx > sceneX + sceneW || my < sceneY || my > sceneY + sceneH) {
            return super.mouseScrolled(mx, my, delta);
        }
        player.zoom = Mth.clamp(player.zoom + (float) delta * 0.10f, 0.28f, 2.8f);
        player.wantZoom = player.zoom;
        player.userZoom = true;
        return true;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
