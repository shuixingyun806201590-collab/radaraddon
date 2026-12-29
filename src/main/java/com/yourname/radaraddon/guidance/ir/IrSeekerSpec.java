package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.AamKind;
import java.util.Locale;

/**
 * 红外导引头参数（每弹种一份，首版估计值，待专责验收调参）。
 * 搜索半角：未锁定时导引头视场；跟踪门：锁定后瞬时视场；偏转角：导引头相对弹体最大转角；
 * 跟踪速率：导引头每 tick 最多转多少度；迎头系数：从正面看喷口热度的比例（全向弹大、尾追弹小）；
 * 抗干扰：干扰弹在跟踪门内的权重折扣；视在热门限：低于它不锁（锁定后半门限内保持）。
 */
public final class IrSeekerSpec {
    public final double searchHalfDeg,gateHalfDeg,gimbalDeg,trackRateDegPerTick,range,frontAspect,ccm,fuseRadius,lockApparent;
    public final int memoryTicks;
    /** 机载游戏锁定规则：已通过空中分类的 VS 机体保留基础热，不依赖其模组是否登记引擎。 */
    public final boolean aircraftHullHeat;
    private final boolean aircraftRack;

    /** 飞行阶段保留机体热底，但不能用挂架视轴代替已偏转的导引头。 */
    public boolean isAircraftRack() { return aircraftRack; }

    public IrSeekerSpec(double searchHalfDeg,double gateHalfDeg,double gimbalDeg,double trackRateDegPerTick,double range,double frontAspect,double ccm,double fuseRadius,double lockApparent,int memoryTicks){
        this(searchHalfDeg,gateHalfDeg,gimbalDeg,trackRateDegPerTick,range,frontAspect,ccm,fuseRadius,lockApparent,memoryTicks,false,false);
    }
    private IrSeekerSpec(double searchHalfDeg,double gateHalfDeg,double gimbalDeg,double trackRateDegPerTick,double range,double frontAspect,double ccm,double fuseRadius,double lockApparent,int memoryTicks,boolean aircraftHullHeat,boolean aircraftRack){
        this.searchHalfDeg=searchHalfDeg;this.gateHalfDeg=gateHalfDeg;this.gimbalDeg=gimbalDeg;this.trackRateDegPerTick=trackRateDegPerTick;this.range=range;
        this.frontAspect=frontAspect;this.ccm=ccm;this.fuseRadius=fuseRadius;this.lockApparent=lockApparent;this.memoryTicks=memoryTicks;
        this.aircraftHullHeat=aircraftHullHeat;
        this.aircraftRack=aircraftRack;
    }
    /** 近距空空（全向，中等抗干扰）：1 台喷口尾后约 900 格可锁，迎头约 450 格。 */
    public static final IrSeekerSpec AAM=new IrSeekerSpec(12,2.5,40,1.5,1200,.25,.35,5,.37,10);
    public static final IrSeekerSpec AIRCRAFT_RACK_1 = new IrSeekerSpec(24, 5, 32, 2.2, 1000, .10, .20, 5, .16, 8, true, true);
    public static final IrSeekerSpec AIRCRAFT_RACK_2 = new IrSeekerSpec(42, 4.5, 50, 4, 1400, .28, .48, 5, .10, 10, true, true);
    public static final IrSeekerSpec AIRCRAFT_RACK_3 = new IrSeekerSpec(55, 2.2, 80, 7.5, 1600, .42, .82, 5.5, .08, 15, true, true);
    public static final IrSeekerSpec AIRCRAFT_FLIGHT_1 = AIRCRAFT_RACK_1.copy(1, false);
    public static final IrSeekerSpec AIRCRAFT_FLIGHT_2 = AIRCRAFT_RACK_2.copy(1, false);
    public static final IrSeekerSpec AIRCRAFT_FLIGHT_3 = AIRCRAFT_RACK_3.copy(1, false);

    public static final IrSeekerSpec SHIP_AA=new IrSeekerSpec(12,3.5,40,1.8,1000,.18,.25,5,.45,10);
    public static final IrSeekerSpec MANPADS=new IrSeekerSpec(8,3,35,1.2,700,.06,.15,4,.60,8);
    public static final IrSeekerSpec DUAL=new IrSeekerSpec(10,3,48,2.6,2400,.32,.58,6,.25,12);

    /**
     * IR-1: line-of-sight rates grow with the missile's speed; under /radarmissile speed k (world default 2.5 since 10-25) the head
     * tracks k times faster, so the endgame does not drop into MEMORY. k <= 1 keeps the authored spec.
     */
    public IrSeekerSpec trackScaled(double k){
        if(!(k>1.0)||!Double.isFinite(k))return this;
        return copy(k, aircraftRack);
    }

    private IrSeekerSpec copy(double k, boolean rack) {
        return new IrSeekerSpec(searchHalfDeg, gateHalfDeg, gimbalDeg, trackRateDegPerTick*k,
                range, frontAspect, ccm, fuseRadius, lockApparent, memoryTicks, aircraftHullHeat, rack);
    }

    public static IrSeekerSpec forMissile(AamKind kind, String className, boolean manpads) {
        return forMissile(kind, className, manpads, true);
    }

    /** 双模、舰空和单兵弹不接续机载挂架的热源规则。 */
    public static IrSeekerSpec forMissile(AamKind kind, String className, boolean manpads, boolean airOnly) {
        if (kind == AamKind.AA_IR_RADAR) return DUAL;
        if (airOnly && !manpads && kind == AamKind.IR_FOX2) {
            switch (aircraftKind(className)) {
                case 13: return AIRCRAFT_FLIGHT_1;
                case 16: return AIRCRAFT_FLIGHT_2;
                case 88: return AIRCRAFT_FLIGHT_3;
            }
        }
        return forAirframe(className, manpads);
    }

    /** Accept both the projectile class name and the item/entity registry path. */
    public static int aircraftKind(String className) {
        if (className == null) return 0;
        String n = className.toLowerCase(Locale.ROOT);
        int at = n.indexOf("closemissile");
        if (at < 0) return 0;
        at += "closemissile".length();
        if (at < n.length() && n.charAt(at) == '_') at++;
        if (at >= n.length() || at + 1 < n.length() && Character.isDigit(n.charAt(at + 1))) return 0;
        return switch (n.charAt(at)) {
            case '1' -> 13;
            case '2' -> 16;
            case '3' -> 88;
            default -> 0;
        };
    }

    public static IrSeekerSpec forRack(int rackKind) {
        return switch (rackKind) {
            case 13, 80 -> AIRCRAFT_RACK_1;
            case 16, 81, 82 -> AIRCRAFT_RACK_2;
            case 88 -> AIRCRAFT_RACK_3;
            default -> AAM;
        };
    }

    public static IrSeekerSpec forAirframe(String className,boolean manpads){
        String n=className==null?"":className.toLowerCase(Locale.ROOT);
        if(n.contains("portableantiairmissile_2") || n.contains("portableantiairmissile2"))return DUAL;
        if(manpads||n.contains("portableantiair"))return MANPADS;
        if(n.contains("antiairmissiletanshe"))return SHIP_AA;
        return AAM;
    }
}
