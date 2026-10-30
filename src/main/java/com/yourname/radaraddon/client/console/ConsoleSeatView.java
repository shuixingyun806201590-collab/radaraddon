package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleSeatEntity;
import com.yourname.radaraddon.console.ConsoleSeatPacket;
import com.yourname.radaraddon.console.ConsoleSeatRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 坐下贴近视角（TK-007 §5，客户端）：入席时视角对准面板中心，之后鼠标只在 yaw ±45°、pitch −30..+35° 内动准星，
 * Z 切 1.0× / 1.6×（只缩 FOV，不移相机）；下席恢复入席前的视角与 FOV。
 * <p>坐标：限幅在<b>椅子局部</b>做。乘客骑在船坞里的实体上时 yaw/pitch 本来就是船坐标系（VS 只在相机上叠船的旋转），
 * 所以这里不做任何世界换算——船移动/转向时基准不变，视角不漂；夹在渲染帧开头（鼠标转动之后、画面之前），不抖。
 * <p>门控：只有"收到入席包且正骑着 {@link ConsoleSeatEntity}"才锁；断线、包丢、被别的方式下车都会自己解锁。
 * 站着用准星操作部件不受影响（D0 三问②）。给 A3：{@link #active()}、{@link #zoomed()}、{@link #corePos()}。
 */
public final class ConsoleSeatView {

    /** 入席包先于乘客同步到达时，最多等这么多 tick 看到坐骑；超时放弃。 */
    static final int MOUNT_GRACE_TICKS = 40;

    private static boolean pending;
    private static boolean active;
    private static int waitTicks;
    @Nullable private static BlockPos seat;
    @Nullable private static BlockPos core;
    private static float baseYaw, basePitch, yawLim, pitchUp, pitchDown;
    private static boolean zoom;
    private static boolean saved;
    private static float savedYaw, savedPitch;

    private ConsoleSeatView() {}

    /** A3 / HUD：正在席位视角里。 */
    public static boolean active() {
        return active;
    }

    public static boolean zoomed() {
        return active && zoom;
    }

    @Nullable
    public static BlockPos corePos() {
        return active ? core : null;
    }

    public static void apply(ConsoleSeatPacket p) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (!p.enter) {
            if ((active || pending) && p.seat.equals(seat)) leave(player);
            return;
        }
        if (!saved) {
            savedYaw = player.getYRot();
            savedPitch = player.getXRot();
            saved = true;
        }
        seat = p.seat;
        core = p.core;
        baseYaw = ConsoleSeatRules.baseYaw(p.facing);
        basePitch = p.basePitch;
        yawLim = p.yawLim;
        pitchUp = p.pitchUp;
        pitchDown = p.pitchDown;
        zoom = false;
        pending = true;
        waitTicks = 0;
        if (ridingSeat(player)) begin(player);
    }

    private static void begin(LocalPlayer player) {
        pending = false;
        active = true;
        set(player, baseYaw, basePitch);
    }

    private static void leave(@Nullable LocalPlayer player) {
        boolean restore = saved && player != null;
        pending = false;
        active = false;
        zoom = false;
        seat = null;
        core = null;
        if (restore) set(player, savedYaw, savedPitch);
        saved = false;
    }

    private static boolean ridingSeat(LocalPlayer player) {
        return player.getVehicle() instanceof ConsoleSeatEntity;
    }

    /** 客户端 tick：等坐骑 / 坐骑没了就解锁；Z 切换贴近。 */
    public static void tick(boolean zoomPressed) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            if (active || pending) leave(null);
            return;
        }
        if (pending) {
            if (ridingSeat(player)) begin(player);
            else if (++waitTicks > MOUNT_GRACE_TICKS) leave(player);
            return;
        }
        if (!active) return;
        if (!ridingSeat(player) || !player.isAlive() || player.isSpectator()) {
            leave(player);
            return;
        }
        if (zoomPressed) zoom = !zoom;
    }

    /** 渲染帧开头：把这一帧鼠标转出去的部分夹回限幅内（yRotO/xRotO 同步平移，插值不回弹）。 */
    public static void frame() {
        if (!active) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !ridingSeat(player)) return;
        float y = player.getYRot(), x = player.getXRot();
        float cy = ConsoleSeatRules.clampYaw(baseYaw, y, yawLim);
        float cx = ConsoleSeatRules.clampPitch(basePitch, x, pitchUp, pitchDown);
        if (cy != y) {
            player.setYRot(cy);
            player.yRotO += cy - y;
            player.setYHeadRot(cy);
        }
        if (cx != x) {
            player.setXRot(cx);
            player.xRotO += cx - x;
        }
    }

    public static double fov(double fov) {
        return zoomed() ? ConsoleSeatRules.fov((float) fov, true) : fov;
    }

    public static void reset() {
        pending = false;
        active = false;
        zoom = false;
        saved = false;
        seat = null;
        core = null;
    }

    private static void set(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
    }
}
