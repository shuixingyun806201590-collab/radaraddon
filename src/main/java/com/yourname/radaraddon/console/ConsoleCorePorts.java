package com.yourname.radaraddon.console;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * 核心端口座（TK-007 §4.1 / §4.2，<b>唯一真相</b>）：四个侧面各 4×4，面 0..3 = FACING 起自上看顺时针：前 / 右 / 后 / 左。
 * {@code (face, cell)} ↔ 端口 ID 写死在这张表；端口 ID 是存档接口（不变量 3）。
 * 未接线的 IN 端口取 {@code dflt}（全部关 / 0，不变量 2）。OUT 端口在 D2b 只有常量值（{@code dflt}），D3b 接雷达机。
 * 左面（3）整面预留 {@code ext.*}，第二期外部设备。
 */
public final class ConsoleCorePorts {

    public static final int FACES = 4;
    public static final int CELLS = ConsoleFaceFrame.CELLS * ConsoleFaceFrame.CELLS;
    public static final int CODES = FACES * CELLS;
    public static final int FACE_IN = 0, FACE_OUT = 1, FACE_VIDEO = 2, FACE_EXT = 3;

    /** 视频句柄的 kind 值（V 端口 OUT 常量；CRT 状态 {@code Video}）。 */
    public static final int VIDEO_NONE = 0, VIDEO_PPI = 1, VIDEO_A = 2, VIDEO_B = 3, VIDEO_E = 4, VIDEO_FC = 5;

    /** 量程档位数（{@code set.range} 0..5 → {75,500,1500,3500,5000,9000}）。 */
    public static final int RANGE_STEPS = 6;

    public record Spec(int face, int cell, String id, boolean output, ConsoleSignal type, float min, float max, float dflt) {
        public int code() {
            return ConsoleCorePorts.code(face, cell);
        }

        public ConsolePort port() {
            return new ConsolePort(ConsoleCableEnd.core(face, cell, id), "core", id, output, type, min, max, dflt);
        }
    }

    private static final Spec[] BY_CODE = new Spec[CODES];
    private static final Map<String, Spec> BY_ID = new LinkedHashMap<>();
    private static final List<Spec> ALL;

    static {
        // 前 0..15：IN
        in(0, "set.pwr", ConsoleSignal.B, 0, 1);
        in(1, "set.tx", ConsoleSignal.B, 0, 1);
        in(2, "set.range", ConsoleSignal.N, 0, RANGE_STEPS - 1);
        in(3, "set.gain", ConsoleSignal.N, 0, 1);
        in(4, "set.mti", ConsoleSignal.B, 0, 1);
        in(5, "set.tws", ConsoleSignal.B, 0, 1);
        in(6, "set.sector_ctr", ConsoleSignal.N, 0, 360);
        in(7, "set.sector_w", ConsoleSignal.N, 10, 75);
        in(8, "set.az_mark", ConsoleSignal.N, 0, 360);
        in(9, "set.rng_mark", ConsoleSignal.N, 0, 1);
        in(10, "set.iff_int", ConsoleSignal.E, 0, 1);
        in(11, "set.mark", ConsoleSignal.E, 0, 1);
        in(12, "set.send_fcr", ConsoleSignal.E, 0, 1);
        in(13, "set.dlink", ConsoleSignal.B, 0, 1);
        in(14, "set.bright", ConsoleSignal.N, 0, 1);
        in(15, "set.freq", ConsoleSignal.N, 0, 1);
        // 右 0..10：OUT
        out(0, "out.pwr_ok", ConsoleSignal.B, 0, 1, 0);
        out(1, "out.warming", ConsoleSignal.B, 0, 1, 0);
        out(2, "out.tx_on", ConsoleSignal.B, 0, 1, 0);
        out(3, "out.ant_ok", ConsoleSignal.B, 0, 1, 0);
        out(4, "out.ant_az", ConsoleSignal.N, 0, 360, 0);
        out(5, "out.jammed", ConsoleSignal.B, 0, 1, 0);
        out(6, "out.contacts", ConsoleSignal.N, 0, 1024, 0);
        out(7, "out.range_m", ConsoleSignal.N, 0, 9000, 0);
        out(8, "out.dlink_ok", ConsoleSignal.B, 0, 1, 0);
        out(9, "out.iff_reply", ConsoleSignal.E, 0, 1, 0);
        out(10, "out.tgt_sel", ConsoleSignal.T, 0, 1, 0);
        // FC-3 火控席敌我识别（右面 11..14；左 / 后面已满）
        reg(new Spec(FACE_OUT, 11, "ext.fc_iff", false, ConsoleSignal.E, 0, 1, 0));
        reg(new Spec(FACE_OUT, 12, "ext.fc_iff_code", false, ConsoleSignal.N, 0, 9999, 0));
        reg(new Spec(FACE_OUT, 13, "ext.fc_iff_friend", true, ConsoleSignal.B, 0, 1, 0));
        reg(new Spec(FACE_OUT, 14, "ext.fc_iff_unknown", true, ConsoleSignal.B, 0, 1, 0));
        // FC-3 视线随动：手动跟踪时炮座 / 发射架跟火控视线（右面最后一格；四面至此全满）
        reg(new Spec(FACE_OUT, 15, "ext.fc_slave", false, ConsoleSignal.B, 0, 1, 0));
        // 后 0..2：视频
        reg(new Spec(FACE_VIDEO, 0, "out.video_ppi", true, ConsoleSignal.V, 0, 3, VIDEO_PPI));
        reg(new Spec(FACE_VIDEO, 1, "out.video_a", true, ConsoleSignal.V, 0, 3, VIDEO_A));
        reg(new Spec(FACE_VIDEO, 2, "out.video_b", true, ConsoleSignal.V, 0, 3, VIDEO_B));
        // A4 追加：E 显（仰角–距离）
        reg(new Spec(FACE_VIDEO, 3, "out.video_e", true, ConsoleSignal.V, 0, 4, VIDEO_E));
        // FC-2 手动跟踪 / 打击结果 / 火控画面 / 选火控（后面 4..15；左面 ext 已满）
        reg(new Spec(FACE_VIDEO, 4, "ext.fc_man", false, ConsoleSignal.B, 0, 1, 0));
        reg(new Spec(FACE_VIDEO, 5, "ext.fc_az_rate", false, ConsoleSignal.N, -1, 1, 0));
        reg(new Spec(FACE_VIDEO, 6, "ext.fc_el_rate", false, ConsoleSignal.N, -1, 1, 0));
        reg(new Spec(FACE_VIDEO, 7, "ext.fc_gate", false, ConsoleSignal.N, 0, 1, 0));
        reg(new Spec(FACE_VIDEO, 8, "ext.fc_sel", false, ConsoleSignal.N, 0, 7, 0));
        reg(new Spec(FACE_VIDEO, 9, "ext.fc_ttg", true, ConsoleSignal.N, 0, 600, 0));
        reg(new Spec(FACE_VIDEO, 10, "ext.fc_hit", true, ConsoleSignal.B, 0, 1, 0));
        reg(new Spec(FACE_VIDEO, 11, "ext.fc_miss", true, ConsoleSignal.B, 0, 1, 0));
        reg(new Spec(FACE_VIDEO, 12, "ext.fc_in_gate", true, ConsoleSignal.B, 0, 1, 0));
        reg(new Spec(FACE_VIDEO, 13, "ext.fc_az", true, ConsoleSignal.N, 0, 360, 0));
        reg(new Spec(FACE_VIDEO, 14, "ext.fc_el", true, ConsoleSignal.N, -10, 90, 0));
        reg(new Spec(FACE_VIDEO, 15, "out.video_fc", true, ConsoleSignal.V, 0, 5, VIDEO_FC));
        // FC-1 火控席（PL-008 第二期）：左面 = ext 外部设备座，绑定同船 48 格内最近的火控雷达
        ext(0, "ext.fc_pwr", false, ConsoleSignal.B, 0, 1);
        ext(1, "ext.fc_lock", false, ConsoleSignal.E, 0, 1);
        ext(2, "ext.fc_unlock", false, ConsoleSignal.E, 0, 1);
        ext(3, "ext.fc_tws", false, ConsoleSignal.B, 0, 1);
        ext(4, "ext.fc_guid", false, ConsoleSignal.N, 0, 2);
        ext(5, "ext.fc_wpn", false, ConsoleSignal.N, 0, 15);
        ext(6, "ext.fc_arm", false, ConsoleSignal.B, 0, 1);
        ext(7, "ext.fc_fire", false, ConsoleSignal.E, 0, 1);
        ext(8, "ext.fc_on", true, ConsoleSignal.B, 0, 1);
        ext(9, "ext.fc_locked", true, ConsoleSignal.B, 0, 1);
        ext(10, "ext.fc_track", true, ConsoleSignal.B, 0, 1);
        ext(11, "ext.fc_quality", true, ConsoleSignal.N, 0, 1);
        ext(12, "ext.fc_range", true, ConsoleSignal.N, 0, 20000);
        ext(13, "ext.fc_hold", true, ConsoleSignal.B, 0, 1);
        ext(14, "ext.fc_ready", true, ConsoleSignal.N, 0, 64);
        ext(15, "ext.fc_away", true, ConsoleSignal.B, 0, 1);
        ALL = Collections.unmodifiableList(List.copyOf(BY_ID.values()));
    }

    private ConsoleCorePorts() {}

    private static void in(int cell, String id, ConsoleSignal type, float min, float max) {
        reg(new Spec(FACE_IN, cell, id, false, type, min, max, 0));
    }

    private static void out(int cell, String id, ConsoleSignal type, float min, float max, float dflt) {
        reg(new Spec(FACE_OUT, cell, id, true, type, min, max, dflt));
    }

    private static void ext(int cell, String id, boolean output, ConsoleSignal type, float min, float max) {
        reg(new Spec(FACE_EXT, cell, id, output, type, min, max, 0));
    }

    private static void reg(Spec s) {
        if (BY_CODE[s.code()] != null) throw new IllegalStateException("console core port cell taken " + s);
        if (BY_ID.put(s.id, s) != null) throw new IllegalStateException("console core port id duplicate " + s.id);
        BY_CODE[s.code()] = s;
    }

    public static List<Spec> all() {
        return ALL;
    }

    public static int count() {
        return ALL.size();
    }

    @Nullable
    public static Spec byId(@Nullable String id) {
        return id == null ? null : BY_ID.get(id);
    }

    @Nullable
    public static Spec at(int face, int cell) {
        return validCode(code(face, cell)) ? BY_CODE[code(face, cell)] : null;
    }

    @Nullable
    public static Spec byCode(int code) {
        return validCode(code) ? BY_CODE[code] : null;
    }

    /** 端点是否对上表（code 与 id 都要一致）。 */
    @Nullable
    public static Spec of(ConsoleCableEnd end) {
        if (end == null || !end.core()) return null;
        Spec s = byCode(end.code());
        return s != null && s.id.equals(end.port()) ? s : null;
    }

    public static int code(int face, int cell) {
        return face * CELLS + cell;
    }

    public static int faceOf(int code) {
        return code / CELLS;
    }

    public static int cellOf(int code) {
        return code % CELLS;
    }

    public static boolean validCode(int code) {
        return code >= 0 && code < CODES;
    }

    /** 面 i 的朝向：0 = FACING，之后自上看顺时针。 */
    public static Direction faceDirection(Direction facing, int face) {
        Direction d = facing == null || !facing.getAxis().isHorizontal() ? Direction.NORTH : facing;
        for (int i = 0; i < (face & 3); i++) d = d.getClockWise();
        return d;
    }

    /** 命中面 → 面序号（0..3）；顶/底或非水平 → -1。 */
    public static int faceOf(Direction facing, @Nullable Direction side) {
        if (side == null || !side.getAxis().isHorizontal()) return -1;
        for (int i = 0; i < FACES; i++) if (faceDirection(facing, i) == side) return i;
        return -1;
    }

    /** 端口座的面坐标系：把每个侧面当成一块朝向该面的竖板（原点 = 面向它时左下）。 */
    public static ConsoleFaceFrame frame(Direction facing, int face) {
        Direction d = faceDirection(facing, face);
        return ConsoleFaceFrame.of(ConsolePanelKind.WALL, d, d);
    }

    /**
     * 点击核心 → 端口（TK-007 §4.1 "核心端口座命中"）。
     *
     * @param lx,ly,lz 命中点的方块局部坐标
     * @return 命中的端口规格；预留面 / 空格 / 顶底面 → null
     */
    @Nullable
    public static Spec hit(Direction facing, @Nullable Direction side, double lx, double ly, double lz) {
        int face = faceOf(facing, side);
        if (face < 0) return null;
        ConsoleHit h = ConsoleHit.of(frame(facing, face), side, lx, ly, lz);
        return h == null ? null : at(face, h.cell());
    }
}
