package com.yourname.radaraddon.network;

import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.munition.MunitionLoadHud;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * 机载雷达 S2C 挂架快照。必须是普通顶层类：record 走 BE tick 会被 Forge ModuleClassLoader CNF。
 */
public final class AirbornePylonSnap {
    public static final int MAX = LaserPodRackScan.FCR_MAX_SLOTS;

    public final byte kind;
    public final byte count;
    public final int rail;
    public final boolean loaded;
    public final BlockPos pos;
    public final byte armingPct;
    public final byte readyCount;
    public final byte tubeMax;
    public final byte fuelPct;
    public final byte fuelTgt;
    public final String call;
    /** Fleet launcher cells / launch sequence / tracked rounds (FCR-W1, main protocol 365); NONE for other racks. */
    public final com.yourname.radaraddon.fleet.FleetCellState cells;

    public AirbornePylonSnap(byte kind, byte count, boolean loaded, BlockPos pos,
                             byte armingPct, byte readyCount, byte tubeMax, byte fuelPct, byte fuelTgt,
                             String call) {
        this(kind, count, loaded, pos, armingPct, readyCount, tubeMax, fuelPct, fuelTgt, call, null);
    }

    public AirbornePylonSnap(byte kind, byte count, boolean loaded, BlockPos pos,
                             byte armingPct, byte readyCount, byte tubeMax, byte fuelPct, byte fuelTgt,
                             String call, com.yourname.radaraddon.fleet.FleetCellState cells) {
        this(kind, count, loaded, pos, armingPct, readyCount, tubeMax, fuelPct, fuelTgt, call, cells, 0);
    }

    public AirbornePylonSnap(byte kind, byte count, boolean loaded, BlockPos pos,
                             byte armingPct, byte readyCount, byte tubeMax, byte fuelPct, byte fuelTgt,
                             String call, com.yourname.radaraddon.fleet.FleetCellState cells, int rail) {
        this.rail = rail;
        this.kind = kind;
        this.count = count;
        this.loaded = loaded;
        this.pos = pos;
        this.armingPct = armingPct;
        this.readyCount = readyCount;
        this.tubeMax = tubeMax;
        this.fuelPct = fuelPct;
        this.fuelTgt = fuelTgt;
        this.call = call == null ? "" : call;
        this.cells = cells == null ? com.yourname.radaraddon.fleet.FleetCellState.NONE : cells;
    }

    public byte kind() { return kind; }
    public byte count() { return count; }
    public boolean loaded() { return loaded; }
    public BlockPos pos() { return pos; }
    public byte armingPct() { return armingPct; }
    public byte readyCount() { return readyCount; }
    public byte tubeMax() { return tubeMax; }
    public byte fuelPct() { return fuelPct; }
    public byte fuelTgt() { return fuelTgt; }
    public String call() { return call == null ? "" : call; }
    public com.yourname.radaraddon.fleet.FleetCellState cells() { return cells; }

    public static void write(FriendlyByteBuf buf, AirbornePylonSnap s) {
        if (buf == null || s == null || s.pos == null) {
            throw new IllegalArgumentException("pylon");
        }
        buf.writeByte(s.kind);
        buf.writeByte(s.count);
        buf.writeBoolean(s.loaded);
        buf.writeBlockPos(s.pos);
        buf.writeByte(s.armingPct);
        buf.writeByte(s.readyCount);
        buf.writeByte(s.tubeMax);
        buf.writeByte(s.fuelPct);
        buf.writeByte(s.fuelTgt);
        buf.writeUtf(capCall(s.call()), com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX);
        FleetCellWire.write(buf, s.cells);
        buf.writeByte(s.rail);
    }

    /** writeUtf(max) 超长会 EncoderException，把整份机载雷达包丢掉。 */
    private static String capCall(String call) {
        String s = com.yourname.radaraddon.aam.AamRackSettings.sanitizeCall(call);
        int max = com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX;
        if (s.length() > max) s = s.substring(0, max);
        byte[] utf = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int cap = max * 3;
        if (utf.length <= cap) return s;
        int n = s.length();
        while (n > 0 && s.substring(0, n).getBytes(java.nio.charset.StandardCharsets.UTF_8).length > cap) n--;
        return n <= 0 ? "" : s.substring(0, n);
    }

    public static AirbornePylonSnap read(FriendlyByteBuf buf) {
        return new AirbornePylonSnap(buf.readByte(), buf.readByte(), buf.readBoolean(), buf.readBlockPos(),
                buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readUtf(com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX), FleetCellWire.read(buf), buf.readUnsignedByte());
    }

    public static void skip(FriendlyByteBuf buf) {
        read(buf);
    }

    public static List<AirbornePylonSnap> fromScan(List<LaserPodRackScan.Slot> slots) {
        return fromScan(null, slots);
    }

    public static List<AirbornePylonSnap> fromScan(Level level, List<LaserPodRackScan.Slot> slots) {
        List<AirbornePylonSnap> out = new ArrayList<>();
        if (slots == null || slots.isEmpty()) return out;
        int n = Math.min(MAX, slots.size());
        for (int i = 0; i < n && out.size() < MAX; i++) {
            try {
                LaserPodRackScan.Slot s = slots.get(i);
                if (s == null || s.pos() == null) continue;
                if (s.rails() != 0) {
                    String call = level == null ? "" : com.yourname.radaraddon.aam.AamRackSettings.readCallLoaded(level, s.pos());
                    for (int rail = 1; rail <= 4 && out.size() < MAX; rail++) {
                        byte kind = s.railKind(rail);
                        if (kind == 0) break;
                        boolean full = kind != 2;
                        byte count = (byte)(full ? 1 : 0);
                        var hud = level == null ? MunitionLoadHud.NONE : MunitionLoad.hud(level, s.pos(), kind, count);
                        out.add(new AirbornePylonSnap(kind, count, full, s.pos(), hud.armingPct(), hud.ready(),
                                hud.tubes(), hud.fuelPct(), hud.fuelTgt(), call, null, rail));
                    }
                    continue;
                }
                MunitionLoadHud h = MunitionLoadHud.NONE;
                if (level != null) {
                    try {
                        h = MunitionLoad.hud(level, s.pos(), s.kind(), s.count());
                    } catch (Throwable ignored) {
                        h = MunitionLoadHud.NONE;
                    }
                    if (h == null) h = MunitionLoadHud.NONE;
                }
                out.add(new AirbornePylonSnap(
                        s.kind(),
                        (byte) Mth.clamp(s.count(), 0, 127),
                        s.loaded(),
                        s.pos().immutable(),
                        h.armingPct(),
                        h.ready(),
                        h.tubes(),
                        h.fuelPct(),
                        h.fuelTgt(),
                        level != null ? com.yourname.radaraddon.aam.AamRackSettings.readCallLoaded(level, s.pos()) : "",
                        level instanceof net.minecraft.server.level.ServerLevel sl ? FcrWeaponActionPacket.cellState(sl, s) : null));
            } catch (Throwable ignored) {
                // 一个挂架炸了不能把整份清单和雷达包一起丢掉
            }
        }
        return out;
    }

    public boolean fireReady() {
        return new MunitionLoadHud(armingPct, readyCount, tubeMax, fuelPct, fuelTgt).fireReady(kind, loaded);
    }

    public String hudTag() {
        return hudTag(kind);
    }

    /** The TV view can have a rack inventory without a radar pylon snapshot. */
    public static String hudTag(byte kind) {
        String fleet = com.yourname.radaraddon.fleet.FleetRackKinds.tag(kind);
        if (fleet != null) return fleet;
        return switch (kind) {
            case 0 -> "LGB";
            case 3 -> "JDM";
            case 1 -> "MIX";
            case 2 -> "空";
            case 4 -> "GBU";
            case 5 -> "CRU";
            case 6 -> "PEN";
            case 7 -> "AGM";
            case 8 -> "AGM+";
            case 9 -> "AGMx";
            case 10 -> "VLS-H";
            case 11 -> "VLS-C";
            case 12 -> "VLS-K";
            case 13 -> "AAM-C";
            case 14 -> "AAM-L";
            case 15 -> "ARM";
            case 16 -> "AAM-C2";
            case LaserPodRackScan.KIND_CLOSE_3 -> "AAM-C3";
            case 17 -> "AAM-L2";
            case 18 -> "AGM2";
            case 19 -> "AGM2+";
            case 20 -> "AAM-M";
            case 21 -> "SAM";
            case 22 -> "NUKE";
            case 23 -> "BOMB";
            case 24 -> "CLB";
            case 25 -> "INC";
            case 45 -> "GAS";
            case LaserPodRackScan.KIND_LMUR -> "305";
            case LaserPodRackScan.KIND_LMUR_QUAD -> "305-Q";
            case 46 -> "KH38";
            case 47 -> "VKHR";
            case 48 -> "S25O";
            case 26 -> "MBB";
            case 27 -> "DRG";
            case 28 -> "NCR";
            case 29 -> "MIXB";
            case 30 -> "GLD";
            case 31 -> "RKT";
            case 32 -> "MRKT";
            case 33 -> "TVG";
            case 34 -> "CM";
            case 35 -> "SAMH";
            case 36 -> "MAP";
            case 37 -> "MAT";
            case 38 -> "MFI";
            case 39 -> "FR-HE";
            case 40 -> "FR-FI";
            case 41 -> "FR-CL";
            case 42 -> "FR-LS";
            case 43 -> "FR-WP";
            case 44 -> "LBMB";
            default -> "MSL";
        };
    }

    public String label() {
        return LaserPodRackScan.zhName(kind, count & 0xFF) + (rail == 0 ? "" : " #" + rail);
    }

    public boolean aamFamily() {
        byte kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(this.kind);
        return com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(kind) || kind == 14 || kind == 17 || kind == 20;
    }

    public boolean irAam() {
        byte kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(this.kind);
        return com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(kind);
    }

    public boolean radarAam() {
        byte kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(this.kind);
        return kind == 14 || kind == 17 || kind == 20;
    }

    public AamKind aamKind() {
        if (kind == FleetRackKinds.MEDIUM_RADAR_A) return AamKind.ARH_FOX3_MED;
        if (kind == FleetRackKinds.MEDIUM_RADAR_D) return AamKind.ARH_FOX3_MED_2;
        if (irAam()) return AamKind.IR_FOX2;
        return switch (FleetRackKinds.base(this.kind)) {
            case 20 -> AamKind.SARH_FOX1;
            case 14, 17 -> AamKind.ARH_FOX3_FAR;
            default -> AamKind.NONE;
        };
    }

    public boolean jdam() {
        return LaserPodRackScan.isJdamKind(kind);
    }

    public boolean agm() {
        return LaserPodRackScan.isAgmKind(kind);
    }

    public boolean arm() {
        return LaserPodRackScan.isArmKind(kind);
    }

    public boolean pgWeapon() {
        return LaserPodRackScan.isPgWeaponKind(kind);
    }
}
