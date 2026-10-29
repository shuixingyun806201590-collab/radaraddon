package com.yourname.radaraddon.radar;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.function.IntUnaryOperator;
import java.util.function.UnaryOperator;

/**
 * 雷达机状态（PL-008 D3a，TK-007 4.3）。搜索雷达方块和操作台核心各持一份。
 * 只放数据和纯状态转移；扫描/驱天线在 {@link RadarSetScan}，端口→setter 在 {@link RadarSetDriver}。
 * 搜索雷达只走 {@link #saveLegacy}/{@link #loadLegacy}（旧键原样）；核心走 {@link #save}/{@link #load}（新键 RadarSet）。
 */
public final class RadarSetState {

    public static final int WARM_UP_TOTAL = 60;
    public static final int COOL_DOWN_TOTAL = 100;
    /** 旧搜索雷达 TWS 半角；端口 set.sector_w 可在 10..75 调。 */
    public static final float DEFAULT_SECTOR_HALF = 75.0f;
    public static final float MIN_SECTOR_HALF = 10.0f;
    public static final float MAX_SECTOR_HALF = 75.0f;
    /** set.range 档位 0..5。 */
    public static final int[] RANGE_STEPS = {75, 500, 1500, 3500, 5000, 9000};
    public static final String KEY = "RadarSet";

    public boolean powered = true;
    public boolean warmingUp;
    public int warmUpTicks;
    public boolean coolingDown;
    public int coolDownTicks;
    /** false = 开机不辐射（核心 set.tx）；旧搜索雷达恒 true。 */
    public boolean tx = true;
    public int searchRadius = 100;
    public boolean tws;
    public float sectorCtr;
    public float sectorHalf = DEFAULT_SECTOR_HALF;
    public int iffCode;
    public String callsign = "";
    @Nullable
    public BlockPos boundAnt;
    public boolean antennaExclusive;
    /** 数据链开关（核心 set.dlink）；旧搜索雷达恒 true。 */
    public boolean dlink = true;
    /** 当前标记目标 shipId，0 = 无。 */
    public long selected;
    public float azMark;
    public float rngMark;
    public float gain;
    public float bright;
    public boolean mti;
    /** IFF 询问显示截止 gameTime。 */
    public long iffUntil;

    /** 开机完成、可扫描。 */
    public boolean active() {
        return powered && !warmingUp && !coolingDown;
    }

    /** 开始预热；已开机或预热中返回 false（什么都不改）。 */
    public boolean powerOn() {
        if (warmingUp || powered) return false;
        coolingDown = false;
        coolDownTicks = 0;
        warmingUp = true;
        warmUpTicks = WARM_UP_TOTAL;
        return true;
    }

    /** 关机；开机或预热中才进冷却。返回关之前是否在开。 */
    public boolean powerOff() {
        boolean wasOn = powered || warmingUp;
        powered = false;
        warmingUp = false;
        if (wasOn) {
            coolingDown = true;
            coolDownTicks = COOL_DOWN_TOTAL;
        }
        return wasOn;
    }

    /** 预热一拍；到点转开机并返回 true。 */
    public boolean stepWarmUp() {
        warmUpTicks--;
        if (warmUpTicks <= 0) {
            warmingUp = false;
            powered = true;
            return true;
        }
        return false;
    }

    /** 冷却一拍；结束返回 true。 */
    public boolean stepCoolDown() {
        coolDownTicks--;
        if (coolDownTicks <= 0) {
            coolingDown = false;
            coolDownTicks = 0;
            return true;
        }
        return false;
    }

    public void setSectorHalf(float half) {
        if (Float.isNaN(half)) return;
        sectorHalf = Math.max(MIN_SECTOR_HALF, Math.min(MAX_SECTOR_HALF, half));
    }

    public static int rangeForStep(int step) {
        return RANGE_STEPS[Math.max(0, Math.min(RANGE_STEPS.length - 1, step))];
    }

    public static boolean parseTws(String mode) {
        // 与旧 RadarMode.valueOf 同：未知字串抛 IllegalArgumentException。
        if ("TWS".equals(mode)) return true;
        if ("SCAN".equals(mode)) return false;
        throw new IllegalArgumentException("No enum constant RadarMode." + mode);
    }

    public static String modeName(boolean tws) {
        return tws ? "TWS" : "SCAN";
    }

    /**
     * 旧搜索雷达键，写入次序同 D3a 前 {@code SearchRadarBlockEntity.saveAdditional}。
     * 波段与换频冷却不属于雷达机状态（由馈源决定），由 BE 传入原样写在原位置。
     */
    public void saveLegacy(CompoundTag tag, String bandName, int bandCd) {
        tag.putInt("radius", searchRadius);
        tag.putBoolean("powered", powered);
        tag.putBoolean("warming_up", warmingUp);
        tag.putInt("warm_up_ticks", warmUpTicks);
        tag.putBoolean("cooling_down", coolingDown);
        tag.putInt("cool_down_ticks", coolDownTicks);
        tag.putString("radar_band", bandName);
        tag.putString("radar_mode", modeName(tws));
        tag.putFloat("manual_scan_angle", sectorCtr);
        tag.putInt("band_cd", bandCd);
        tag.putInt("iff_code", iffCode);
        tag.putString("dl_callsign", callsign == null ? "" : callsign);
        tag.putBoolean("ant_bound", boundAnt != null);
        if (boundAnt != null) {
            tag.putInt("ant_x", boundAnt.getX());
            tag.putInt("ant_y", boundAnt.getY());
            tag.putInt("ant_z", boundAnt.getZ());
        }
        tag.putBoolean("ant_excl", antennaExclusive);
    }

    /** 旧键读回；缺键保持现值（ant_bound / ant_excl 除外，同旧逻辑无条件读）。波段与 band_cd 由 BE 自读。 */
    public void loadLegacy(CompoundTag tag, IntUnaryOperator iffClamp, UnaryOperator<String> callsignSanitizer) {
        if (tag.contains("radius")) searchRadius = tag.getInt("radius");
        if (tag.contains("powered")) powered = tag.getBoolean("powered");
        if (tag.contains("warming_up")) warmingUp = tag.getBoolean("warming_up");
        if (tag.contains("warm_up_ticks")) warmUpTicks = tag.getInt("warm_up_ticks");
        if (tag.contains("cooling_down")) coolingDown = tag.getBoolean("cooling_down");
        if (tag.contains("cool_down_ticks")) coolDownTicks = tag.getInt("cool_down_ticks");
        if (tag.contains("radar_mode")) tws = parseTws(tag.getString("radar_mode"));
        if (tag.contains("manual_scan_angle")) sectorCtr = tag.getFloat("manual_scan_angle");
        if (tag.contains("iff_code")) iffCode = iffClamp.applyAsInt(tag.getInt("iff_code"));
        if (tag.contains("dl_callsign")) callsign = callsignSanitizer.apply(tag.getString("dl_callsign"));
        if (tag.getBoolean("ant_bound")) {
            boundAnt = new BlockPos(tag.getInt("ant_x"), tag.getInt("ant_y"), tag.getInt("ant_z"));
        } else {
            boundAnt = null;
        }
        antennaExclusive = tag.getBoolean("ant_excl");
    }

    /** 新键（操作台核心用）：{@code RadarSet{...}}。 */
    public void save(CompoundTag tag) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("Pwr", powered);
        t.putBoolean("Warm", warmingUp);
        t.putInt("WarmT", warmUpTicks);
        t.putBoolean("Cool", coolingDown);
        t.putInt("CoolT", coolDownTicks);
        t.putBoolean("Tx", tx);
        t.putInt("Range", searchRadius);
        t.putBoolean("Tws", tws);
        t.putFloat("SecC", sectorCtr);
        t.putFloat("SecW", sectorHalf);
        t.putInt("Iff", iffCode);
        t.putString("Call", callsign == null ? "" : callsign);
        if (boundAnt != null) {
            t.putInt("AntX", boundAnt.getX());
            t.putInt("AntY", boundAnt.getY());
            t.putInt("AntZ", boundAnt.getZ());
        }
        t.putBoolean("AntEx", antennaExclusive);
        t.putBoolean("DLink", dlink);
        t.putLong("Sel", selected);
        t.putFloat("AzM", azMark);
        t.putFloat("RngM", rngMark);
        t.putFloat("Gain", gain);
        t.putFloat("Bright", bright);
        t.putBoolean("Mti", mti);
        t.putLong("IffU", iffUntil);
        tag.put(KEY, t);
    }

    /** 读新键；没有 RadarSet 键时不动。 */
    public void load(CompoundTag tag, IntUnaryOperator iffClamp, UnaryOperator<String> callsignSanitizer) {
        if (!tag.contains(KEY)) return;
        CompoundTag t = tag.getCompound(KEY);
        powered = t.getBoolean("Pwr");
        warmingUp = t.getBoolean("Warm");
        warmUpTicks = t.getInt("WarmT");
        coolingDown = t.getBoolean("Cool");
        coolDownTicks = t.getInt("CoolT");
        tx = t.getBoolean("Tx");
        searchRadius = t.getInt("Range");
        tws = t.getBoolean("Tws");
        sectorCtr = t.getFloat("SecC");
        sectorHalf = DEFAULT_SECTOR_HALF;
        if (t.contains("SecW")) setSectorHalf(t.getFloat("SecW"));
        iffCode = iffClamp.applyAsInt(t.getInt("Iff"));
        callsign = callsignSanitizer.apply(t.getString("Call"));
        boundAnt = t.contains("AntX") ? new BlockPos(t.getInt("AntX"), t.getInt("AntY"), t.getInt("AntZ")) : null;
        antennaExclusive = boundAnt != null && t.getBoolean("AntEx");
        dlink = t.getBoolean("DLink");
        selected = t.getLong("Sel");
        azMark = t.getFloat("AzM");
        rngMark = t.getFloat("RngM");
        gain = t.getFloat("Gain");
        bright = t.getFloat("Bright");
        mti = t.getBoolean("Mti");
        iffUntil = t.getLong("IffU");
    }
}
