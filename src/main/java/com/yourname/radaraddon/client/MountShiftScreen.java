package com.yourname.radaraddon.client;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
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
    private final BlockState state;
    private final IWrenchTunableMount mount;
    private int confirmed, sent, current, dragStart;
    private boolean pending;
    int dragging = -1;
    private double axisStart;
    private Vec3 base;
    @Nullable Direction selected;
    boolean embeddedFace;
    private MountShiftView view;

    MountShiftScreen(ClientLevel level, BlockPos pos, BlockState state, IWrenchTunableMount mount, int packed) {
        super(Component.translatable("hud.radaraddon.mount_edit"));
        this.level = level;
        this.pos = pos;
        this.state = state;
        this.mount = mount;
        current = sent = confirmed = packed;
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean valid() {
        if (minecraft.level != level || !level.hasChunkAt(pos) || !SensorDisplayWrench.held(minecraft.player)) return false;
        var now = level.getBlockState(pos);
        return now.is(state.getBlock()) && IWrenchTunableMount.facing(now) == IWrenchTunableMount.facing(state);
    }

    @Override public void tick() {
        if (!valid()) onClose();
        else if (RackVisualShift.packed(level, pos) != current) RackVisualShiftClient.preview(pos, current);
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
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || view == null) return false;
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

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        dragging = -1;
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
        RackVisualShiftClient.preview(pos, current);
    }

    private void commit(boolean done) {
        if (valid() && (done || (!pending && sent != current))) {
            pending = true;
            sent = current;
            MountShiftNetwork.update(pos, current, done);
        }
    }

    void acknowledge(int packed) {
        // Never let an earlier release overwrite a newer local edit while its packet is in flight.
        confirmed = packed;
        boolean newer = current != sent || dragging >= 0;
        pending = false;
        sent = packed;
        if (!newer) current = packed;
        RackVisualShiftClient.preview(pos, current);
        if (newer && dragging < 0) commit(false);
    }

    @Override public void removed() {
        if (minecraft.level == level && level.hasChunkAt(pos) && level.getBlockState(pos).is(state.getBlock())) {
            if (valid()) commit(true);
            else RackVisualShiftClient.preview(pos, confirmed);
        }
        super.removed();
    }

    @Override public void render(GuiGraphics gui, int x, int y, float partial) {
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
