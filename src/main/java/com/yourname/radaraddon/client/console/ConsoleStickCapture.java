package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.client.display.SensorDisplayRenderer;
import com.yourname.radaraddon.console.ConsoleAct;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePartTypes;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 操纵杆鼠标操控（10-31 用户：拖着按住太难控）：右键摇杆进入，鼠标位移不再转视角而是推杆（{@link #FULL_DEG} 度推满，
 * 右 / 上为正，松开鼠标杆停在原位）；再按右键退出并回中。打开任何界面、离面板 &gt; {@link #EXIT_DIST} 格、部件没了也退出。
 * 鼠标经 {@code EoMouseInput.capture}（MouseHandler.turnPlayer 的拦截点，已乘过灵敏度）；
 * 每 tick 发一包 {@code STICK_TO}（服务端 6 tick 无包自动回中）。只在客户端渲染线程用。
 */
public final class ConsoleStickCapture {

    /** 鼠标转这么多度推满一边 */
    public static final double FULL_DEG = 25.0;
    public static final double EXIT_DIST = 8.0;

    private static boolean active;
    @Nullable
    private static BlockPos panel;
    private static int cell;
    private static double x, y;

    private ConsoleStickCapture() {}

    public static boolean active() {
        return active;
    }

    /** 右键摇杆：进入（换了一根摇杆也算进入新的）。 */
    static void enter(BlockPos panelPos, int partCell) {
        if (active && panelPos.equals(panel) && partCell == cell) return;
        if (active) exit(false);
        active = true;
        panel = panelPos.immutable();
        cell = partCell;
        x = 0;
        y = 0;
        tell("console.stick.enter");
    }

    /** 退出并回中。 */
    public static void exit() {
        exit(true);
    }

    private static void exit(boolean say) {
        if (!active) return;
        active = false;
        if (panel != null) ConsoleClientInteract.send(panel, cell, ConsoleAct.STICK_TO, ConsoleAct.packUv(0.5f, 0.5f));
        panel = null;
        if (say) tell("console.stick.exit");
    }

    /**
     * {@code EoMouseInput.capture}：占用中把这一帧的转向（度，已含灵敏度）记成偏转，返回 true = 视角不动。
     */
    public static boolean captureMouse(double dYawDeg, double dPitchDeg) {
        if (!active) return false;
        if (Minecraft.getInstance().screen != null) return true;
        x = clamp(x + dYawDeg / FULL_DEG);
        y = clamp(y - dPitchDeg / FULL_DEG); // 鼠标上推 = pitch 减小 = 杆向前（上）
        return true;
    }

    /** 每 tick：检查还能不能操控，能就发当前偏转。 */
    static void tick() {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive()) {
            reset();
            return;
        }
        BlockEntity be = ExistingBlockEntities.get(mc.level, panel);
        boolean ok = mc.screen == null
                && be instanceof ConsolePanelBlockEntity p && p.powered()
                && p.parts().anchored(cell) != null && p.parts().anchored(cell).type == ConsolePartTypes.JOYSTICK
                && mc.player.getEyePosition().distanceToSqr(SensorDisplayRenderer.blockWorldCenter(mc.level, panel)) <= EXIT_DIST * EXIT_DIST;
        if (!ok) {
            exit(true);
            return;
        }
        // 持杆期间不挥手
        mc.player.swinging = false;
        mc.player.swingTime = 0;
        ConsoleClientInteract.send(panel, cell, ConsoleAct.STICK_TO, ConsoleAct.packUv((float) (x + 1) / 2f, (float) (y + 1) / 2f));
    }

    /** 断线 / 退档：直接放手（服务端会自己回中）。 */
    static void reset() {
        active = false;
        panel = null;
    }

    static double clamp(double v) {
        return v < -1 ? -1 : (v > 1 ? 1 : v);
    }

    private static void tell(String key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.translatable(key), true);
    }
}
