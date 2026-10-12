package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.carrier.CarrierMocapStudio;
import com.yourname.radaraddon.carrier.CarrierMocapStudio.ClipKind;
import com.yourname.radaraddon.carrier.CarrierMocapStudio.EditFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * mocap 工作室：时间轴缩放/双击关键帧、洋葱皮、自由相机入口。
 */
public class CarrierMocapStudioScreen extends Screen {

    private static final int PANEL_H = 132;

    private final CarrierMocapStudio studio = CarrierMocapStudio.get();
    private int timelineX, timelineY, timelineW, timelineH;
    private boolean scrubbing;
    private boolean worldDragging;
    private double lastMouseX, lastMouseY;
    private String status = "";
    private int statusTicks;
    private long lastClickMs;
    private int lastClickFrame = -1;

    public CarrierMocapStudioScreen() {
        super(Component.literal("Mocap Studio"));
        if (!studio.isActive()) {
            studio.open(ClipKind.ATTACK);
        }
        studio.setFreeCam(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int y = height - PANEL_H + 4;
        int x = 4;
        int bw = 52;
        int bh = 16;
        int gap = 2;

        addRenderableWidget(Button.builder(Component.literal("攻击轨"), b -> {
            studio.loadFromBuiltin(ClipKind.ATTACK);
            status(studio.teleportPlayerToCurrent(true));
            rebuildWidgets();
        }).bounds(x, y, bw, bh).build());
        x += bw + gap;
        addRenderableWidget(Button.builder(Component.literal("着舰轨"), b -> {
            studio.loadFromBuiltin(ClipKind.LAND);
            status(studio.teleportPlayerToCurrent(true));
            rebuildWidgets();
        }).bounds(x, y, bw, bh).build());
        x += bw + gap;
        addRenderableWidget(Button.builder(Component.literal("锚点←我"), b -> {
            studio.reanchorToPlayer();
            status("锚点已固定并保存");
        }).bounds(x, y, bw + 8, bh).build());
        x += bw + 10;
        addRenderableWidget(Button.builder(Component.literal("飞到当前帧"), b -> status(studio.teleportPlayerToCurrent(true)))
                .bounds(x, y, 72, bh).build());
        x += 74;
        addRenderableWidget(Button.builder(Component.literal(studio.isLoopPlay() ? "循环:开" : "循环:关"), b -> {
            studio.toggleLoopPlay();
            rebuildWidgets();
        }).bounds(x, y, 52, bh).build());
        x += 54;
        addRenderableWidget(Button.builder(Component.literal(studio.isOnionSkin() ? "洋葱:开" : "洋葱:关"), b -> {
            studio.toggleOnionSkin();
            rebuildWidgets();
        }).bounds(x, y, 52, bh).build());
        x += 54;
        addRenderableWidget(Button.builder(Component.literal("自由相机"), b -> enterFreeCam())
                .bounds(x, y, 56, bh).build());

        x = 4;
        y += bh + gap;
        addRenderableWidget(Button.builder(Component.literal("|◀"), b -> studio.setPlayhead(0))
                .bounds(x, y, 28, bh).build());
        x += 30;
        addRenderableWidget(Button.builder(Component.literal("◀"), b -> studio.setPlayhead(studio.playhead() - 1))
                .bounds(x, y, 24, bh).build());
        x += 26;
        addRenderableWidget(Button.builder(Component.literal(studio.isPlaying() ? "❚❚" : "▶"), b -> {
            studio.togglePlay();
            rebuildWidgets();
        }).bounds(x, y, 28, bh).build());
        x += 30;
        addRenderableWidget(Button.builder(Component.literal("▶"), b -> studio.setPlayhead(studio.playhead() + 1))
                .bounds(x, y, 24, bh).build());
        x += 26;
        addRenderableWidget(Button.builder(Component.literal("■"), b -> {
            studio.stopPlay();
            rebuildWidgets();
        }).bounds(x, y, 24, bh).build());
        x += 28;
        addRenderableWidget(Button.builder(Component.literal("撤销"), b -> {
            if (studio.undo()) status("撤销");
            else status("无可撤销");
        }).bounds(x, y, 36, bh).build());
        x += 38;
        addRenderableWidget(Button.builder(Component.literal("重做"), b -> {
            if (studio.redo()) status("重做");
            else status("无可重做");
        }).bounds(x, y, 36, bh).build());
        x += 40;
        addRenderableWidget(Button.builder(Component.literal("轴-"), b -> {
            studio.zoomTimeline(1f / 1.35f, studio.playhead());
            status(String.format("缩放 %.1fx", studio.timelineZoom()));
        }).bounds(x, y, 28, bh).build());
        x += 30;
        addRenderableWidget(Button.builder(Component.literal("轴+"), b -> {
            studio.zoomTimeline(1.35f, studio.playhead());
            status(String.format("缩放 %.1fx", studio.timelineZoom()));
        }).bounds(x, y, 28, bh).build());

        x = 4;
        y += bh + gap;
        addNudge(x, y, "沿+", 1, 0, 0, 0, 0, 0);
        x += 34;
        addNudge(x, y, "沿-", -1, 0, 0, 0, 0, 0);
        x += 34;
        addNudge(x, y, "侧+", 0, 1, 0, 0, 0, 0);
        x += 34;
        addNudge(x, y, "侧-", 0, -1, 0, 0, 0, 0);
        x += 34;
        addNudge(x, y, "高+", 0, 0, 1, 0, 0, 0);
        x += 34;
        addNudge(x, y, "高-", 0, 0, -1, 0, 0, 0);

        x = 4;
        y += bh + gap;
        addNudge(x, y, "偏航+", 0, 0, 0, 1, 0, 0);
        x += 40;
        addNudge(x, y, "偏航-", 0, 0, 0, -1, 0, 0);
        x += 40;
        addNudge(x, y, "俯仰+", 0, 0, 0, 0, 1, 0);
        x += 40;
        addNudge(x, y, "俯仰-", 0, 0, 0, 0, -1, 0);
        x += 40;
        addNudge(x, y, "滚转+", 0, 0, 0, 0, 0, 1);
        x += 40;
        addNudge(x, y, "滚转-", 0, 0, 0, 0, 0, -1);

        x = 4;
        y += bh + gap;
        addRenderableWidget(Button.builder(Component.literal("打关键帧"), b -> {
            studio.markKey();
            status("标记关键帧 @" + studio.playhead());
        }).bounds(x, y, 48, bh).build());
        x += 50;
        addRenderableWidget(Button.builder(Component.literal("插帧"), b -> {
            studio.insertFrame();
            status("插入帧");
        }).bounds(x, y, 36, bh).build());
        x += 38;
        addRenderableWidget(Button.builder(Component.literal("删帧"), b -> {
            studio.deleteFrame();
            status("删除帧");
        }).bounds(x, y, 36, bh).build());
        x += 38;
        addRenderableWidget(Button.builder(Component.literal("关键帧插值"), b -> {
            studio.smoothBetweenKeys();
            status("已在关键帧间插值");
        }).bounds(x, y, 60, bh).build());
        x += 62;
        addRenderableWidget(Button.builder(Component.literal("标记投放"), b -> {
            studio.toggleRelease();
            status("投放帧 @" + studio.playhead());
        }).bounds(x, y, 56, bh).build());
        x += 58;
        addRenderableWidget(Button.builder(Component.literal("保存"), b -> status(studio.saveToDisk()))
                .bounds(x, y, 36, bh).build());
        x += 38;
        addRenderableWidget(Button.builder(Component.literal("热更应用"), b -> status(studio.applyHot()))
                .bounds(x, y, 56, bh).build());
        x += 58;
        addRenderableWidget(Button.builder(Component.literal("关闭"), b -> {
            studio.close();
            onClose();
        }).bounds(x, y, 36, bh).build());

        timelineX = 4;
        timelineY = height - PANEL_H + 22;
        // 时间轴放第一行按钮右侧区域更宽：整宽底部上方一条
        timelineX = 210;
        timelineW = Math.max(80, width - timelineX - 8);
        timelineH = 16;
    }

    private void enterFreeCam() {
        studio.setFreeCam(true);
        status("自由相机：飞看轨迹 · C 回面板 · O 洋葱皮");
        Minecraft.getInstance().setScreen(null);
    }

    private void addNudge(int x, int y, String label, float sAlong, float sCross, float sAlt,
                          float sYaw, float sPitch, float sRoll) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            float step = nudgeStep();
            studio.nudge(sAlong * step, sCross * step, sAlt * step,
                    sYaw * Math.max(1f, step), sPitch * Math.max(1f, step), sRoll * Math.max(1f, step));
        }).bounds(x, y, 32, 16).build());
    }

    private float nudgeStep() {
        long win = Minecraft.getInstance().getWindow().getWindow();
        boolean shift = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
        boolean ctrl = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
        if (shift) return 0.25f;
        if (ctrl) return 5f;
        return 1f;
    }

    private void status(String s) {
        status = s;
        statusTicks = 80;
    }

    @Override
    public void tick() {
        studio.clientTick();
        if (statusTicks > 0) statusTicks--;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int top = height - PANEL_H;
        g.fill(0, top, width, height, 0xCC101418);
        g.fill(0, top, width, top + 1, 0xFF4A90D9);

        super.render(g, mouseX, mouseY, partial);

        // 时间轴（缩放窗口）
        g.fill(timelineX, timelineY, timelineX + timelineW, timelineY + timelineH, 0xFF1A2430);
        int n = Math.max(1, studio.length());
        int view0 = studio.timelineViewStart();
        int win = studio.timelineWindow();
        int view1 = Math.min(n, view0 + win);

        var frames = studio.framesView();
        for (int i = view0; i < view1; i++) {
            if (i >= frames.size()) break;
            if (!frames.get(i).key && !frames.get(i).release) continue;
            float u = studio.timelineUFromFrame(i);
            int px = timelineX + (int) (u * (timelineW - 2));
            int col = frames.get(i).release ? 0xFFFF5533 : 0xFF66CCFF;
            g.fill(px, timelineY + 1, px + 2, timelineY + timelineH - 1, col);
        }

        float t = studio.timelineUFromFrame(studio.playhead());
        int kx = timelineX + (int) (t * (timelineW - 4));
        g.fill(kx, timelineY, kx + 4, timelineY + timelineH, 0xFFE8C547);

        EditFrame f = studio.current();
        String head = String.format("帧 %d / %d  ·  窗%d-%d  ·  %.1fx  ·  %s%s%s",
                studio.playhead(), studio.length(),
                view0, view1 - 1,
                studio.timelineZoom(),
                studio.kind() == ClipKind.LAND ? "着舰" : "攻击",
                studio.isDirty() ? " *" : "",
                studio.isOnionSkin() ? " 洋葱" : "");
        g.drawString(font, head, timelineX, timelineY - 12, 0xFFE8EEF5, false);

        if (f != null) {
            String pose = String.format("沿%.1f 侧%.1f 高%.1f | 偏航%.1f 俯仰%.1f 滚转%.1f%s%s",
                    f.along, f.cross, f.alt, f.dYaw, f.pitch, f.roll,
                    f.key ? " [K]" : "",
                    f.release ? " [投放]" : "");
            g.drawString(font, pose, 4, height - 12, 0xFFB8C4D0, false);
        }

        g.drawString(font, "双击时间轴打/取消关键帧 · Ctrl滚轮缩放 · Shift滚轮平移 · O洋葱 · 自由相机可飞看",
                timelineX, timelineY + timelineH + 2, 0xFF8A9AAB, false);

        if (statusTicks > 0 && status != null && !status.isEmpty()) {
            g.drawString(font, status, 4, top - 12, 0xFF7DFFB0, false);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g) {
    }

    private boolean inTimeline(double mx, double my) {
        return mx >= timelineX && mx <= timelineX + timelineW
                && my >= timelineY && my <= timelineY + timelineH;
    }

    private boolean inPanel(double my) {
        return my >= height - PANEL_H;
    }

    private void scrubTo(double mx) {
        float u = (float) Mth.clamp((mx - timelineX) / (double) timelineW, 0, 1);
        studio.setPlayhead(studio.frameFromTimelineU(u));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && inTimeline(mx, my)) {
            float u = (float) Mth.clamp((mx - timelineX) / (double) timelineW, 0, 1);
            int frame = studio.frameFromTimelineU(u);
            long now = System.currentTimeMillis();
            if (now - lastClickMs < 350 && Math.abs(frame - lastClickFrame) <= 2) {
                status(studio.doubleClickTimeline(frame));
                lastClickMs = 0;
                lastClickFrame = -1;
                return true;
            }
            lastClickMs = now;
            lastClickFrame = frame;
            scrubbing = true;
            scrubTo(mx);
            return true;
        }
        if (button == 0 && !inPanel(my) && !studio.isFreeCam()) {
            worldDragging = true;
            studio.beginWorldDrag();
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (scrubbing) {
            scrubTo(mx);
            return true;
        }
        if (worldDragging && button == 0) {
            float camYaw = Minecraft.getInstance().player != null
                    ? Minecraft.getInstance().player.getYRot()
                    : 0f;
            studio.dragWorld((float) (mx - lastMouseX), (float) (my - lastMouseY), camYaw);
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        scrubbing = false;
        worldDragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        long win = Minecraft.getInstance().getWindow().getWindow();
        boolean ctrl = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
        boolean shift = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;

        if (inTimeline(mx, my) || inPanel(my)) {
            if (ctrl) {
                studio.zoomTimeline(delta > 0 ? 1.25f : 1f / 1.25f, studio.playhead());
                status(String.format("缩放 %.1fx", studio.timelineZoom()));
                return true;
            }
            if (shift) {
                int pan = Math.max(1, studio.timelineWindow() / 8);
                studio.panTimeline(delta > 0 ? -pan : pan);
                return true;
            }
            studio.setPlayhead(studio.playhead() + (delta > 0 ? -1 : 1));
            return true;
        }
        if (!inPanel(my)) {
            studio.nudge(0, 0, (float) delta * nudgeStep(), 0, 0, 0);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_LEFT) {
            studio.setPlayhead(studio.playhead() - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_RIGHT) {
            studio.setPlayhead(studio.playhead() + 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_LEFT_BRACKET) {
            studio.jumpKey(-1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_RIGHT_BRACKET) {
            studio.jumpKey(1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_G) {
            status(studio.teleportPlayerToCurrent(true));
            return true;
        }
        if (key == GLFW.GLFW_KEY_O) {
            studio.toggleOnionSkin();
            rebuildWidgets();
            status(studio.isOnionSkin() ? "洋葱皮开" : "洋葱皮关");
            return true;
        }
        if (key == GLFW.GLFW_KEY_SPACE) {
            studio.togglePlay();
            rebuildWidgets();
            return true;
        }
        if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) {
            studio.deleteFrame();
            return true;
        }
        if (key == GLFW.GLFW_KEY_I) {
            studio.insertFrame();
            return true;
        }
        if (key == GLFW.GLFW_KEY_K) {
            studio.markKey();
            status("关键帧 @" + studio.playhead());
            return true;
        }
        if (key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD) {
            studio.zoomTimeline(1.35f, studio.playhead());
            return true;
        }
        if (key == GLFW.GLFW_KEY_MINUS || key == GLFW.GLFW_KEY_KP_SUBTRACT) {
            studio.zoomTimeline(1f / 1.35f, studio.playhead());
            return true;
        }
        if (key == GLFW.GLFW_KEY_Z && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            studio.undo();
            return true;
        }
        if (key == GLFW.GLFW_KEY_Y && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            studio.redo();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        super.onClose();
    }
}
