package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.network.ScanDataPacket;
import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.sensor.SensorQuality;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.UnaryOperator;

/**
 * D3a 回归（tools/ai/test_radar_set_state.py 调度）。编译真实 RadarSetState / RadarSetAntennaCmd / RadarSetEmit /
 * ScanDataPacket / SensorFieldWire / sensor 包；MC 类用记录型替身。stdout 只打一个 JSON。
 */
public final class RadarSetStateCheck {

    /** 与生产 IffRegistry.clamp / DataLinkRegistry.sanitizeCallsign 无关：只证明"有键才调、调了就用返回值"。 */
    static final IntUnaryOperator CLAMP = v -> v + 1;
    static final UnaryOperator<String> SAN = v -> "<" + v + ">";

    private static final StringBuilder OUT = new StringBuilder();
    private static boolean firstSection = true;

    public static void main(String[] args) {
        OUT.append('{');
        legacySave();
        legacyLoad();
        newKeys();
        powerTrace();
        sector();
        antenna();
        packet();
        OUT.append('}');
        System.out.println(OUT);
    }

    // ---------- fixtures ----------

    /** 每个字段一个互不相同的非默认值（旧档可能出现的组合不重要，只要能看出串位）。 */
    static RadarSetState fixture(boolean bound) {
        RadarSetState s = new RadarSetState();
        s.searchRadius = 3456;
        s.powered = false;
        s.warmingUp = true;
        s.warmUpTicks = 37;
        s.coolingDown = true;
        s.coolDownTicks = 81;
        s.tws = true;
        s.sectorCtr = 123.25f;
        s.iffCode = 4321;
        s.callsign = "ALPHA-7";
        s.boundAnt = bound ? new BlockPos(-17, 70, 2048) : null;
        s.antennaExclusive = true;
        return s;
    }

    // ---------- sections ----------

    static void legacySave() {
        CompoundTag a = new CompoundTag();
        fixture(true).saveLegacy(a, "KU", 59);
        CompoundTag b = new CompoundTag();
        RadarSetState s = fixture(false);
        s.callsign = null;
        s.tws = false;
        b.putString("pre", "keep");
        s.saveLegacy(b, "S", 0);
        CompoundTag d = new CompoundTag();
        new RadarSetState().saveLegacy(d, "S", 0);
        section("legacy_save", "{\"bound\":" + a.dump() + ",\"unbound\":" + b.dump() + ",\"defaults\":" + d.dump() + "}");
    }

    static void legacyLoad() {
        List<String> rows = new ArrayList<>();
        // 1 旧档往返：旧 BE 写出的 tag → 读 → 写，逐键一致（clamp/sanitize 用恒等，看是否原样回来）
        CompoundTag old = new CompoundTag();
        fixture(true).saveLegacy(old, "X", 12);
        RadarSetState r = new RadarSetState();
        r.loadLegacy(old, v -> v, v -> v);
        CompoundTag again = new CompoundTag();
        r.saveLegacy(again, "X", 12);
        rows.add(kv("roundtrip_equal", String.valueOf(old.dump().equals(again.dump()))));
        // 2 有键才调 clamp/sanitize，并用其返回值
        RadarSetState c = new RadarSetState();
        c.loadLegacy(old, CLAMP, SAN);
        rows.add(kv("clamped_iff", String.valueOf(c.iffCode)));
        rows.add(kv("sanitized_call", q(c.callsign)));
        // 3 空 tag：全部保持现值，只有 ant_bound / ant_excl 无条件清掉（旧 load 就是这样）
        RadarSetState e = fixture(true);
        e.loadLegacy(new CompoundTag(), CLAMP, SAN);
        CompoundTag ed = new CompoundTag();
        e.saveLegacy(ed, "S", 0);
        rows.add(kv("empty_tag", ed.dump()));
        // 4 radar_mode 未知字串：同 RadarMode.valueOf 抛 IllegalArgumentException
        CompoundTag bad = new CompoundTag();
        bad.putString("radar_mode", "PULSE");
        String thrown = "none";
        try {
            new RadarSetState().loadLegacy(bad, CLAMP, SAN);
        } catch (IllegalArgumentException ex) {
            thrown = "IllegalArgumentException";
        }
        rows.add(kv("bad_mode", q(thrown)));
        // 5 SCAN / TWS 字串
        CompoundTag scan = new CompoundTag();
        scan.putString("radar_mode", "SCAN");
        RadarSetState ss = fixture(true);
        ss.loadLegacy(scan, CLAMP, SAN);
        rows.add(kv("scan_tws", String.valueOf(ss.tws)));
        // 6 旧档里不会有新键
        rows.add(kv("legacy_has_RadarSet", String.valueOf(old.contains(RadarSetState.KEY))));
        section("legacy_load", "{" + String.join(",", rows) + "}");
    }

    static void newKeys() {
        RadarSetState s = fixture(true);
        s.tx = false;
        s.sectorHalf = 33.5f;
        s.dlink = false;
        s.selected = 9_000_000_123L;
        s.azMark = 271.5f;
        s.rngMark = 0.625f;
        s.gain = 0.25f;
        s.bright = 0.75f;
        s.mti = true;
        s.iffUntil = 123456789L;
        CompoundTag t = new CompoundTag();
        s.save(t);
        RadarSetState r = new RadarSetState();
        r.load(t, v -> v, v -> v);
        CompoundTag t2 = new CompoundTag();
        r.save(t2);
        RadarSetState none = fixture(true);
        none.load(new CompoundTag(), CLAMP, SAN);
        CompoundTag n2 = new CompoundTag();
        none.saveLegacy(n2, "S", 0);
        CompoundTag f0 = new CompoundTag();
        fixture(true).saveLegacy(f0, "S", 0);
        section("new_keys", "{\"tag\":" + t.dump() + ",\"roundtrip_equal\":" + t.dump().equals(t2.dump())
                + ",\"no_key_untouched\":" + n2.dump().equals(f0.dump()) + "}");
    }

    static void powerTrace() {
        List<String> ev = new ArrayList<>();
        RadarSetState s = new RadarSetState();
        ev.add(q("init " + st(s)));
        ev.add(q("on " + s.powerOn() + " " + st(s)));
        ev.add(q("off " + s.powerOff() + " " + st(s)));
        int n = 0;
        while (!s.stepCoolDown()) n++;
        ev.add(q("cool_steps " + (n + 1) + " " + st(s)));
        ev.add(q("off_again " + s.powerOff() + " " + st(s)));
        ev.add(q("on " + s.powerOn() + " " + st(s)));
        ev.add(q("on_again " + s.powerOn() + " " + st(s)));
        n = 0;
        while (!s.stepWarmUp()) n++;
        ev.add(q("warm_steps " + (n + 1) + " " + st(s)));
        ev.add(q("active " + s.active()));
        ev.add(q("off_mid " + s.powerOff() + " " + st(s)));
        ev.add(q("on_while_cooling " + s.powerOn() + " " + st(s)));
        ev.add(q("off_while_warming " + s.powerOff() + " " + st(s)));
        section("power", "[" + String.join(",", ev) + "]");
    }

    static void sector() {
        RadarSetState s = new RadarSetState();
        List<String> rows = new ArrayList<>();
        rows.add(kv("default_half", String.valueOf(s.sectorHalf)));
        rows.add(kv("const_half", String.valueOf(RadarSetState.DEFAULT_SECTOR_HALF)));
        s.setSectorHalf(5f);
        rows.add(kv("clamp_lo", String.valueOf(s.sectorHalf)));
        s.setSectorHalf(200f);
        rows.add(kv("clamp_hi", String.valueOf(s.sectorHalf)));
        s.setSectorHalf(Float.NaN);
        rows.add(kv("nan_keeps", String.valueOf(s.sectorHalf)));
        StringBuilder r = new StringBuilder();
        for (int i = -1; i <= 6; i++) r.append(i == -1 ? "" : ",").append(RadarSetState.rangeForStep(i));
        rows.add(kv("range_steps", "[" + r + "]"));
        section("sector", "{" + String.join(",", rows) + "}");
    }

    static void antenna() {
        List<String> rows = new ArrayList<>();
        for (int m = 0; m < 64; m++) {
            boolean active = (m & 1) != 0, ant = (m & 2) != 0, owner = (m & 4) != 0,
                    locked = (m & 8) != 0, stare = (m & 16) != 0, tws = (m & 32) != 0;
            StringBuilder asked = new StringBuilder();
            RadarSetAntennaCmd c = RadarSetAntennaCmd.decide(active, ant, owner,
                    () -> { asked.append('L'); return locked; },
                    () -> { asked.append('S'); return stare; }, tws);
            rows.add(q(m + ":" + c.name() + ":" + asked + ":" + c.endStare() + c.sector() + c.spin()));
        }
        section("antenna", "[" + String.join(",", rows) + "]");
    }

    static void packet() {
        List<String> rows = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            RadarSetState s = fixture(true);
            if (k == 1) {
                s.tws = false;
                s.powered = true;
                s.warmingUp = false;
                s.coolingDown = false;
            }
            BlockPos pos = new BlockPos(11, 64, -5);
            Vec3 origin = new Vec3(11.5, 70.25, -4.5);
            List<ShipScanResult> res = List.of(
                    new ShipScanResult(77L, new Vec3(500, 63, 20), new Vec3(1, 0, -2), 30, 8, 9, 1500, 30, 489.5, "中型目标", false),
                    new ShipScanResult(78L, new Vec3(-90, 80, 40), new Vec3(0, 0, 0), 5, 4, 6, 120, 6, 99.0, "小型目标", true));
            RadarFrame frame = k == 0 ? null : new RadarFrame(
                    List.of(new RadarSpan(77L, 10f, 12f, 480f, 500f, 3f, 9f, 500, 63, 20, 1, 0, -2, 30, 8, 9,
                            1500, "中型目标", false, true, false)),
                    List.of(new ClutterSample(3, 4, 200)),
                    new SensorQuality(true, 40, 48, 0.5f, true, true, false, true),
                    List.<IlluminatePulse>of());
            int radius = RadarSetEmit.radius(s, k == 0 ? 2500.4 : 99999.0);
            float sweep = RadarSetEmit.sweepHeading(s, 211.5f);
            String call = "ALPHA-7";
            RadarBand band = k == 0 ? RadarBand.X : RadarBand.L;
            int bandCd = 19;
            boolean feedOk = true;
            int aperture = 9;
            float half = 2.75f;
            float ghz = 9.4f, hpbw = 3.5f;
            int apW = 7, apH = 3;
            // 新：经 RadarSetEmit 由状态组包
            ScanDataPacket now = RadarSetEmit.packet(pos, origin, res, radius, k == 1, s, call, band, sweep, bandCd,
                    feedOk, aperture, half, frame, ghz, hpbw, apW, apH);
            // 旧：D3a 前 SearchRadarBlockEntity.emitScan 的实参次序（baseline 8ff6eba5 :703-707），字段直接读
            SearchRadarBlockEntity.RadarMode mode = s.tws ? SearchRadarBlockEntity.RadarMode.TWS
                    : SearchRadarBlockEntity.RadarMode.SCAN;
            ScanDataPacket old = ScanDataPacket.create(pos, origin, res, radius, k == 1,
                    s.powered, s.warmingUp, s.warmUpTicks, s.coolingDown, s.coolDownTicks, call,
                    band, mode, sweep, bandCd, s.iffCode,
                    feedOk, aperture, half, frame,
                    ghz, hpbw, apW, apH);
            FriendlyByteBuf a = new FriendlyByteBuf();
            ScanDataPacket.encode(now, a);
            FriendlyByteBuf b = new FriendlyByteBuf();
            ScanDataPacket.encode(old, b);
            FriendlyByteBuf c = new FriendlyByteBuf();
            ScanDataPacket.encode(ScanDataPacket.decode(new FriendlyByteBuf(a)), c);
            rows.add("{\"case\":" + k + ",\"radius\":" + radius + ",\"sweep\":" + sweep
                    + ",\"same_as_old\":" + a.dump().equals(b.dump())
                    + ",\"decode_reencode_equal\":" + a.dump().equals(c.dump())
                    + ",\"writes\":" + a.dump() + "}");
        }
        section("packet", "[" + String.join(",", rows) + "]");
    }

    // ---------- json ----------

    static String st(RadarSetState s) {
        return "pwr=" + s.powered + ",warm=" + s.warmingUp + "/" + s.warmUpTicks
                + ",cool=" + s.coolingDown + "/" + s.coolDownTicks;
    }

    static void section(String name, String json) {
        if (!firstSection) OUT.append(',');
        firstSection = false;
        OUT.append(q(name)).append(':').append(json);
    }

    static String kv(String k, String v) {
        return q(k) + ":" + v;
    }

    static String q(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            if (ch == '"' || ch == '\\') b.append('\\');
            b.append(ch);
        }
        return b.append('"').toString();
    }
}
