package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.radar.AirTargetDiagnostic;
import net.minecraft.world.phys.Vec3;
import java.util.Locale;

/** One operator's sampled HUD request. Never retain a player, ship, or world in a completed sample. */
public final class IrProbeSample {
    private static final ThreadLocal<IrProbeSample> ACTIVE = new ThreadLocal<>();
    public final long wanted;
    public final String rack;
    public final int rail, sequence, epoch;
    public int kind = -1;
    public boolean scanned;
    public String reuse;
    public String ack;
    public long ackShip;
    private long selected, own;
    private int loaded, insideRange, insideCone, airborne, clear, confirmations;
    private double range, half, distance, angle, apparent, threshold, finalAngle, finalHalf, mountAngle;
    private Vec3 selectedDirection, mountDirection;
    private String stage, primary;
    private AirTargetDiagnostic classification;

    public IrProbeSample(long wanted, String rack, int rail, int sequence, int epoch) {
        this.wanted = wanted;
        this.rack = rack;
        this.rail = rail;
        this.sequence = sequence;
        this.epoch = epoch;
        angle = apparent = finalAngle = finalHalf = mountAngle = Double.NaN;
    }

    public static void open(IrProbeSample sample) { ACTIVE.set(sample); }
    public static IrProbeSample current() { return ACTIVE.get(); }
    public static void close() { ACTIVE.remove(); }

    public void mount(Vec3 bore, Vec3 aircraftNose) {
        mountDirection = bore;
        if (bore != null && aircraftNose != null) mountAngle = IrSeekerLogic.angleDeg(bore, aircraftNose);
    }

    public void scan(long carrier, int count, double limit, double halfAngle) {
        scanned = true;
        own = carrier;
        loaded = count;
        range = limit;
        half = halfAngle;
    }

    // In automatic mode show the in-range hull nearest to the search axis. If none is in range
    // show the nearest out-of-range hull. The chosen ID is always printed so it can be pinned.
    public void hull(long id, Vec3 direction, double d, double a, String reason) {
        if (id == 0 || (wanted != 0 && wanted != id)) return;
        if (wanted == 0) {
            if (id == own || direction == null || !Double.isFinite(d) || d <= 0) return;
            if (selected != 0) {
                boolean in = d <= range, previousIn = distance <= range;
                if (previousIn && !in) return;
                if (previousIn == in && (in ? a > angle || a == angle && d >= distance : d >= distance)) return;
            }
        }
        selected = id;
        selectedDirection = direction;
        distance = d;
        angle = a;
        apparent = Double.NaN;
        stage = reason;
        classification = null;
    }

    public void classification(long id, AirTargetDiagnostic result) {
        if (id == selected) classification = result;
    }

    public void countRange() { insideRange++; }
    public void countCone() { insideCone++; }
    public void countAir() { airborne++; }

    public void friendly(long shipId) {
        if (selected == shipId) stage = "友方后备，未轮到可见性检查";
    }

    public void visibility(IrHeatSource source, boolean visible) {
        if (source.kind != IrHeatSource.SHIP) return;
        if (visible) clear++;
        if (source.shipId == selected) {
            stage = visible ? (source.friendlyToRack ? "友方可见" : "已进入捕获判定") : "视线被遮挡";
            apparent = source.apparent;
        }
    }

    /** The current aircraft rack searches on the bore across the whole HUD circle. */
    public void searchWindow(Vec3 bore, IrSeekerSpec spec) {
        if (selectedDirection == null || !"已进入捕获判定".equals(stage)) return;
        double offset = IrSeekerLogic.angleDeg(bore, selectedDirection);
        if (offset > spec.searchHalfDeg || offset > spec.gimbalDeg) stage = "超出挂架捕获圈";
        else if (apparent < spec.lockApparent) stage = "低于初捕门限";
    }

    public void judged(Vec3 axis, double gate, double minimum, int count, String primaryKey) {
        if (selectedDirection != null && axis != null) finalAngle = IrSeekerLogic.angleDeg(axis, selectedDirection);
        finalHalf = gate;
        threshold = minimum;
        confirmations = count;
        primary = primaryKey;
    }

    public static void reply(String value, long ship) {
        IrProbeSample s = current();
        if (s != null) { s.ack = value; s.ackShip = ship; }
    }

    public String chat() {
        String reply = ack == null ? "未生成回执" : ack;
        if (!scanned) return "[IR] " + reply + (reuse == null ? "" : " · " + reuse);
        if (selected == 0) return "[IR] " + (wanted == 0 ? "无其他有坐标船体" : "#" + wanted + " 未在已加载船表") + " · " + reply;
        return "[IR] #" + selected + (Double.isFinite(distance) ? " " + Math.round(distance) + "m" : "")
                + " " + stage + (classification != null && !classification.airborne
                ? "（" + classification.source + "）" : "") + " · " + reply;
    }

    public String summary() {
        String prefix = "[IR] 架=" + rack + "/" + rail + " 型=" + kind + " 会话/序=" + epoch + "/" + sequence
                + " 回执=" + (ack == null ? "未生成" : ack) + (ackShip == 0 ? "" : " #" + ackShip);
        if (!scanned) return prefix + (reuse == null ? "" : " 复用=" + reuse);
        String target = selected == 0 ? (wanted == 0 ? "无其他有坐标船体" : "#" + wanted + " 未在本次已加载船表")
                : "#" + selected + " " + stage
                + (selectedDirection == null ? "" : String.format(Locale.ROOT," %.0fm 扫描角=%s/%s°",distance,number(angle),number(half)))
                + (mountDirection != null && selectedDirection != null ? " 架轴目标角=" + number(IrSeekerLogic.angleDeg(mountDirection, selectedDirection)) + "°" : "")
                + (Double.isNaN(apparent) ? "" : " 回执轴角/窗=" + number(finalAngle) + "/" + number(finalHalf)
                + "° 视在热/初捕阈值=" + number(apparent) + "/" + number(threshold));
        return prefix + " 自机=" + own + " 射程=" + number(range) + " 架/机夹角=" + number(mountAngle)
                + "° 船表/距内/圈内/空中/可见=" + loaded + "/" + insideRange + "/" + insideCone + "/" + airborne + "/" + clear
                + " " + target + classificationDetails()
                + " 跟踪键=" + (primary == null || primary.isEmpty() ? "-" : primary) + " 确认=" + confirmations;
    }

    private String classificationDetails() {
        if (classification == null) return "";
        return " 分类来源=" + classification.source + " 空中=" + classification.airborne
                + " TAOV类型=" + classification.taovType + " 战役类型=" + classification.campaignKind
                + " 船底/地表=" + number(classification.bottom) + "/" + number(classification.floor)
                + " 净空=" + number(classification.bottom - classification.floor)
                + " 原包围盒底=" + number(classification.reportedBottom)
                + " 地形已加载=" + classification.terrainLoaded;
    }

    private static String number(double n) {
        return Double.isFinite(n) ? String.format(Locale.ROOT, "%.2f", n) : "?";
    }
}
