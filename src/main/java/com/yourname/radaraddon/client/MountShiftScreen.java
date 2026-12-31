package com.yourname.radaraddon.client;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.MountedShiftTarget;
import com.yourname.radaraddon.aam.MountShiftMath;
import com.yourname.radaraddon.aam.MountShiftNetwork;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** A non-pausing, transparent screen owns mouse and keys only during an authorised edit. */
final class MountShiftScreen extends Screen {
    private final ClientLevel level;
    final BlockPos pos;
    final int entityId;
    private final MountedShiftTarget target;
    private final BlockState state;
    private final IWrenchTunableMount mount;
    private int confirmed, sent, current, dragStart;
    private boolean pending;
    private int slider = -1;
    private static final int TRACK = 69, TOP = 17, ROW = 17;
    private static final int LIMIT = com.yourname.radaraddon.cannon.AircraftCannonBlock.SHIFT_LIMIT;
    private static final int[] TINT = {0xFFFF797D, 0xFF7DE2A1, 0xFF87BAFF};
    int dragging = -1;
    private double axisStart;
    private Vec3 base;
    @Nullable Direction selected;
    boolean embeddedFace;
    private MountShiftView view;

    MountShiftScreen(ClientLevel level, BlockPos pos, BlockState state, IWrenchTunableMount mount, int packed, int entityId) {
        super(Component.translatable("hud.radaraddon.mount_edit"));
        this.level = level;
        this.pos = pos;
        this.entityId = entityId;
        this.target = MountedShiftTarget.find(level, pos, entityId);
        this.state = state;
        this.mount = mount;
        current = sent = confirmed = packed;
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean showAxes() {
        return mount instanceof com.yourname.radaraddon.cannon.AircraftCannonBlock;
    }

    private boolean valid() {
        if (minecraft.level != level || !SensorDisplayWrench.held(minecraft.player)) return false;
        if (entityId != 0) return target != null && target == MountedShiftTarget.find(level, pos, entityId);
        if (!level.hasChunkAt(pos)) return false;
        var now = level.getBlockState(pos);
        return now.is(state.getBlock()) && IWrenchTunableMount.facing(now) == IWrenchTunableMount.facing(state);
    }

    @Override public void tick() {
        if (!valid()) onClose();
        else {
            if ((target != null ? target.shiftPacked() : RackVisualShift.packed(level, pos)) != current) preview(current);
            if (showAxes() && minecraft.player.tickCount % 2 == 0) commit(false);
        }
    }

    private void preview(int value) {
        if (target != null) target.applyShift(value);
        else RackVisualShiftClient.preview(pos, value);
    }

    void aim(MountShiftView frame, AABB bounds, @Nullable AABB embedded) {
        view = frame;
        var window = minecraft.getWindow();
        float x = (float)(minecraft.mouseHandler.xpos() * 2 / window.getScreenWidth() - 1);
        float y = (float)(1 - minecraft.mouseHandler.ypos() * 2 / window.getScreenHeight());
        frame.pick(bounds, embedded, x, y);
        if (dragging >= 0) {
            double t = frame.projection(base, MountShiftView.UNIT[dragging]);
            if (Double.isFinite(t)) move(dragStart, dragging, MountShiftMath.drag(t - axisStart, hasShiftDown()));
        }
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) { onClose(); return true; }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        if (showAxes() && x >= 7 && x < TRACK + 2*LIMIT + 20 && y >= TOP-7 && y < TOP+2*ROW+8) {
            int axis = (int)(y - TOP + 7) / ROW;
            selected = null;
            if (x >= TRACK-3 && x <= TRACK+2*LIMIT+3) {
                slider = axis;
                slide(x);
            } else if (x >= TRACK-18) {
                move(current, axis, (x < TRACK ? -1 : 1) * (hasShiftDown() ? 1 : 2));
            }
            return true;
        }
        if (view == null) return false;
        selected = view.face;
        embeddedFace = view.embeddedFace;
        if (view.hover >= 0) {
            dragging = view.hover;
            base = view.starts[dragging];
            axisStart = view.projection(base, MountShiftView.UNIT[dragging]);
            dragStart = current;
        }
        return true;
    }

    private void slide(double x) {
        double px = Math.max(-LIMIT, Math.min(LIMIT, x - TRACK - LIMIT));
        int value = hasShiftDown() ? (int)Math.round(2*px) : 2*(int)Math.round(px);
        move(current, slider, value - MountShiftMath.half(current, slider));
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (slider < 0 || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return super.mouseDragged(x, y, button, dx, dy);
        slide(x);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        dragging = slider = -1;
        commit(false);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (selected != null && view != null && key >= GLFW.GLFW_KEY_RIGHT && key <= GLFW.GLFW_KEY_UP) {
            boolean vertical = key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN;
            int mapping = MountShiftMath.arrow(selected.getAxis().ordinal(), vertical, view.right, view.up);
            int sign = key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_DOWN ? -1 : 1;
            move(current, Math.abs(mapping)-1, Integer.signum(mapping) * sign * (hasShiftDown() ? 1 : 2));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean keyReleased(int key, int scan, int modifiers) {
        if (key >= GLFW.GLFW_KEY_RIGHT && key <= GLFW.GLFW_KEY_UP) {
            commit(false);
            return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }

    private void move(int initial, int axis, int change) {
        int next = MountShiftMath.set(initial, axis, MountShiftMath.half(initial, axis) + change,
                mount.range(state, Direction.Axis.values()[axis]));
        if (next == current) return;
        current = next;
        preview(current);
    }

    private void commit(boolean done) {
        if (valid() && (done || (!pending && sent != current))) {
            pending = true;
            sent = current;
            MountShiftNetwork.update(pos, current, done, entityId);
        }
    }

    void acknowledge(int packed) {
        // Never let an earlier release overwrite a newer local edit while its packet is in flight.
        confirmed = packed;
        boolean newer = current != sent || dragging >= 0 || slider >= 0;
        pending = false;
        sent = packed;
        if (!newer) current = packed;
        preview(current);
        if (newer && !showAxes() && dragging < 0 && slider < 0) commit(false);
    }

    @Override public void removed() {
        if (minecraft.level == level && (entityId != 0 ? target == MountedShiftTarget.find(level, pos, entityId)
                : level.hasChunkAt(pos) && level.getBlockState(pos).is(state.getBlock()))) {
            if (valid()) commit(true);
            else preview(confirmed);
        }
        super.removed();
    }

    private void axes(GuiGraphics gui, int x, int y) {
        int mid = TRACK + LIMIT, end = mid + LIMIT;
        gui.fill(7, TOP-9, end+20, TOP+2*ROW+9, 0xD2132028);
        for (int axis = 0; axis < 3; axis++) {
            int line = TOP + axis * ROW;
            int value = MountShiftMath.half(current, axis);
            int thumb = mid + Math.round(value * .5f);
            int tint = TINT[axis];
            gui.drawString(font, "XYZ".substring(axis, axis+1), 12, line-4, tint, false);
            String amount = value % 2 == 0 ? Integer.toString(value / 2) : Float.toString(value * .5f);
            gui.drawString(font, amount, 46-font.width(amount), line-4, 0xFFECF1F4, false);
            gui.drawCenteredString(font, "−", TRACK-11, line-4, 0xFFDEEBF5);
            gui.drawCenteredString(font, "+", end+11, line-4, 0xFFDEEBF5);
            gui.fill(TRACK, line-1, end+1, line+1, 0xFF506573);
            gui.fill(Math.min(mid, thumb), line-1, Math.max(mid, thumb)+1, line+1, tint);
            for (int i = -LIMIT; i <= LIMIT; i += LIMIT/3)
                gui.fill(mid+i, line-3, mid+i+1, line+3, i == 0 ? 0xFFEAF4FA : 0xFF78909B);
            boolean hover = Math.abs(y-line) <= 7 && Math.abs(x-thumb) < 5;
            gui.fill(thumb-2, line-5, thumb+3, line+5, hover || slider == axis ? 0xFFFFFFFF : tint);
        }
    }

    @Override public void render(GuiGraphics gui, int x, int y, float partial) {
        if (showAxes()) axes(gui, x, y);
        int bottom = height - 9;
        Component value = RackVisualShift.shiftMessage(state, current);
        int half = Math.max(font.width(value), font.width(title))/2 + 8;
        gui.fill(width/2-half, bottom-28, width/2+half, bottom, 0xC0132028);
        gui.drawCenteredString(font, value, width/2, bottom-24, 0xFF70F5DA);
        gui.drawCenteredString(font, title, width/2, bottom-12, 0xFFECF1F4);
        if (view != null) for (int i=0; i<3; i++) {
            Vec3 end = view.starts[i].add(view.axes[i].scale(MountShiftView.LENGTH + .1));
            var p = view.clip.transform(new org.joml.Vector4f((float)end.x, (float)end.y, (float)end.z, 1));
            if (p.w > .01) gui.drawCenteredString(font, "XYZ".substring(i,i+1),
                    (int)((1+p.x/p.w)*width/2), (int)((1-p.y/p.w)*height/2)-4, MountShiftRenderer.color(i, view, this));
        }
    }
}
