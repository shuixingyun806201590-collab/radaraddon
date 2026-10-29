package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.function.UnaryOperator;

/**
 * 席位纯规则（TK-007 第 5 段；双端共用，无世界/渲染依赖，替身测试直接调用）。
 * <ul>
 *   <li>核心 {@code Seats} 表：{@code [{DX,DY,DZ(i 相对核心)}]}，≤ {@link #MAX_SEATS}，不重复</li>
 *   <li>椅子找面板：椅子 FACING = 坐下后看的方向；正前 1..2 格、同高或高 1 格</li>
 *   <li>距离判定：两点都必须是世界坐标（TK-004：船坞点先 pointToWorld，换算失败就拒绝，不猜）</li>
 *   <li>视角限幅：在<b>椅子局部</b>朝向上做（船上乘客的 yaw/pitch 本来就在船的坐标系里，不换算世界，船转向不漂）</li>
 * </ul>
 */
public final class ConsoleSeatRules {

    public static final int MAX_SEATS = 4;
    /** 站着到椅子中心的入席距离（与部件 6 格一致）。 */
    public static final double SIT_RANGE = 6.0;
    /** TK-007 §5：yaw ±45°，pitch −30..+35°（MC 约定：正 = 向下看；相对"看面板中心"的基准）。 */
    public static final float YAW_LIMIT = 45f;
    public static final float PITCH_UP = -30f;
    public static final float PITCH_DOWN = 35f;
    /** Z 贴近：FOV 缩放倍数（不移相机，避免穿模）。 */
    public static final float ZOOM = 1.6f;
    /** 实体在椅子方块底面中心；乘客偏移 0.1 → 脚在 −0.25、胯在 +0.5（椅面）；眼 = 0.1 − 0.35 + 1.62。 */
    public static final double RIDE_OFFSET = 0.1;
    public static final double EYE_Y = 1.37;
    public static final double SEAT_TOP = 0.5;
    /** 船坞边界（与 {@link ConsoleActServer#SHIPYARD_EDGE} 同值；这里不引用 MC 类以便替身测试）。 */
    public static final double SHIPYARD_EDGE = 27_000_000;

    public static final int OK = 0;
    public static final int FULL = 1;
    public static final int DUP = 2;

    // 入席结果码（userVisible 的才提示）
    public static final int SIT_OK = 0;
    public static final int SIT_DEAD = 1;
    public static final int SIT_RANGE_FAR = 2;
    public static final int SIT_NO_PANEL = 3;
    public static final int SIT_FULL = 4;
    public static final int SIT_TAKEN = 5;
    public static final int SIT_NOT_OWNER = 6;
    public static final int SIT_BAD_COORD = 7;

    private ConsoleSeatRules() {}

    // ---------------------------------------------------------------- Seats 表

    public static int indexOf(ListTag seats, int dx, int dy, int dz) {
        if (seats == null) return -1;
        for (int i = 0; i < seats.size(); i++) {
            CompoundTag t = seats.getCompound(i);
            if (t.getInt("DX") == dx && t.getInt("DY") == dy && t.getInt("DZ") == dz) return i;
        }
        return -1;
    }

    /** @return {@link #OK} 新登记 / {@link #DUP} 已在表里 / {@link #FULL} 满 4 席 */
    public static int add(ListTag seats, int dx, int dy, int dz) {
        if (indexOf(seats, dx, dy, dz) >= 0) return DUP;
        if (seats.size() >= MAX_SEATS) return FULL;
        CompoundTag t = new CompoundTag();
        t.putInt("DX", dx);
        t.putInt("DY", dy);
        t.putInt("DZ", dz);
        seats.add(t);
        return OK;
    }

    public static boolean remove(ListTag seats, int dx, int dy, int dz) {
        int i = indexOf(seats, dx, dy, dz);
        if (i < 0) return false;
        seats.remove(i);
        return true;
    }

    public static BlockPos seatAt(BlockPos core, CompoundTag entry) {
        return core.offset(entry.getInt("DX"), entry.getInt("DY"), entry.getInt("DZ"));
    }

    // ---------------------------------------------------------------- 找面板

    /** 候选偏移（相对椅子），按优先级：正前 1 格同高、1 格高 1、2 格同高、2 格高 1。facing2d = Direction.get2DDataValue。 */
    public static int[][] panelCandidates(int stepX, int stepZ) {
        return new int[][]{
                {stepX, 0, stepZ}, {stepX, 1, stepZ},
                {2 * stepX, 0, 2 * stepZ}, {2 * stepX, 1, 2 * stepZ}};
    }

    /**
     * 面板面是否朝着椅子：竖板/斜台法线 = 椅子朝向的反向；台面（法线朝上）只接受同高。
     * @param nx,ny,nz 面板面法线方向（Direction 步长）；sx,sz 椅子朝向步长
     */
    public static boolean faces(ConsolePanelKind kind, int nx, int ny, int nz, int sx, int sz, int dy) {
        if (kind == ConsolePanelKind.DESK) return ny == 1 && dy == 0;
        return ny == 0 && nx == -sx && nz == -sz;
    }

    // ---------------------------------------------------------------- 坐标（TK-004）

    public static boolean inWorld(double[] p) {
        return p != null && p.length == 3 && Double.isFinite(p[0]) && Double.isFinite(p[1]) && Double.isFinite(p[2])
                && Math.abs(p[0]) < SHIPYARD_EDGE && Math.abs(p[2]) < SHIPYARD_EDGE;
    }

    /** 椅子中心（方块绝对坐标 + 0.5/椅面/0.5）→ 世界坐标；{@code toWorld} = 该方块所在船的换算（不在船上就是恒等）。 */
    public static double[] seatCenterWorld(BlockPos seat, UnaryOperator<double[]> toWorld) {
        double[] local = {seat.getX() + 0.5, seat.getY() + SEAT_TOP, seat.getZ() + 0.5};
        double[] w = toWorld == null ? local : toWorld.apply(local);
        return inWorld(w) ? w : null;
    }

    /**
     * 入席判定（服务端）。坐标两点必须都已是世界坐标；任一不在世界内 → {@link #SIT_BAD_COORD}（不拿船坞坐标算距离）。
     */
    public static int sitCode(boolean alive, boolean spectator, double[] eyeWorld, double[] seatWorld, double range) {
        if (!alive || spectator) return SIT_DEAD;
        if (!inWorld(eyeWorld) || !inWorld(seatWorld)) return SIT_BAD_COORD;
        double dx = eyeWorld[0] - seatWorld[0], dy = eyeWorld[1] - seatWorld[1], dz = eyeWorld[2] - seatWorld[2];
        return dx * dx + dy * dy + dz * dz <= range * range ? SIT_OK : SIT_RANGE_FAR;
    }

    /** 坐着的人还算"在席"：活着、非旁观、未移除、骑的就是这把椅子。 */
    public static boolean counts(boolean alive, boolean spectator, boolean removed, boolean ridingThisSeat) {
        return alive && !spectator && !removed && ridingThisSeat;
    }

    public static String langKey(int code) {
        switch (code) {
            case SIT_RANGE_FAR: return "console.err.range";
            case SIT_NO_PANEL: return "console.err.no_panel";
            case SIT_FULL: return "console.err.seat_full";
            case SIT_TAKEN: return "console.err.seat_taken";
            case SIT_NOT_OWNER: return "console.err.not_owner";
            case SIT_BAD_COORD: return "console.err.range";
            default: return "console.err.unknown";
        }
    }

    // ---------------------------------------------------------------- 视角（椅子局部）

    /** 椅子朝向 → 基准 yaw（= Direction.toYRot：S 0、W 90、N 180、E 270）。 */
    public static float baseYaw(int facing2d) {
        return Math.floorMod(facing2d, 4) * 90f;
    }

    /** 眼睛看向目标点的 pitch（MC：正 = 向下）。两点同一坐标系（椅子与面板同船/同世界，局部坐标直接相减）。 */
    public static float pitchTo(double[] eye, double[] target) {
        double dx = target[0] - eye[0], dy = target[1] - eye[1], dz = target[2] - eye[2];
        double h = Math.sqrt(dx * dx + dz * dz);
        if (h < 1e-6 && Math.abs(dy) < 1e-6) return 0f;
        float p = (float) -Math.toDegrees(Math.atan2(dy, h));
        return Math.max(-90f, Math.min(90f, p));
    }

    static float wrap(float deg) {
        float d = deg % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    /** yaw 夹在 base±lim 内；保持输入的"圈数"（不跳 360°，免得插值时转一整圈）。 */
    public static float clampYaw(float base, float yaw, float lim) {
        float d = wrap(yaw - base);
        float c = Math.max(-lim, Math.min(lim, d));
        return yaw + (c - d);
    }

    public static float clampPitch(float base, float pitch, float up, float down) {
        float lo = Math.max(-90f, base + up), hi = Math.min(90f, base + down);
        return Math.max(lo, Math.min(hi, pitch));
    }

    public static float fov(float fov, boolean zoom) {
        return zoom ? fov / ZOOM : fov;
    }
}
