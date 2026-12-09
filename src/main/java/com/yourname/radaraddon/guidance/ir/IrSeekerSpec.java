package com.yourname.radaraddon.guidance.ir;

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
    public IrSeekerSpec(double searchHalfDeg,double gateHalfDeg,double gimbalDeg,double trackRateDegPerTick,double range,double frontAspect,double ccm,double fuseRadius,double lockApparent,int memoryTicks){
        this(searchHalfDeg,gateHalfDeg,gimbalDeg,trackRateDegPerTick,range,frontAspect,ccm,fuseRadius,lockApparent,memoryTicks,false);
    }
    private IrSeekerSpec(double searchHalfDeg,double gateHalfDeg,double gimbalDeg,double trackRateDegPerTick,double range,double frontAspect,double ccm,double fuseRadius,double lockApparent,int memoryTicks,boolean aircraftHullHeat){
        this.searchHalfDeg=searchHalfDeg;this.gateHalfDeg=gateHalfDeg;this.gimbalDeg=gimbalDeg;this.trackRateDegPerTick=trackRateDegPerTick;this.range=range;
        this.frontAspect=frontAspect;this.ccm=ccm;this.fuseRadius=fuseRadius;this.lockApparent=lockApparent;this.memoryTicks=memoryTicks;
        this.aircraftHullHeat=aircraftHullHeat;
    }
    /** 近距空空（全向，中等抗干扰）：1 台喷口尾后约 900 格可锁，迎头约 450 格。 */
    public static final IrSeekerSpec AAM=new IrSeekerSpec(12,2.5,40,1.5,1200,.25,.35,5,.37,10);
    /** 机载挂架 13/16 与在飞近距空空弹使用一致的游戏锁定范围、门限和机体基础热。 */
    public static final IrSeekerSpec AIRCRAFT_RACK = aircraftAam();
    public static final IrSeekerSpec AIRCRAFT_FLIGHT = aircraftAam();
    private static IrSeekerSpec aircraftAam(){
        return new IrSeekerSpec(45,7,45,3.5,1200,AAM.frontAspect,AAM.ccm,AAM.fuseRadius,.10,AAM.memoryTicks,true);
    }
    /** 舰载红外防空。 */
    public static final IrSeekerSpec SHIP_AA=new IrSeekerSpec(14,3,45,1.8,900,.25,.30,5,.45,10);
    /** 单兵防空（尾追为主，抗干扰差）：鞘翅玩家约 120 格可锁。 */
    public static final IrSeekerSpec MANPADS=new IrSeekerSpec(8,3,35,1.2,700,.06,.15,4,.60,8);

    /** 舰载红外/雷达双模防空（portableantiairmissile_2）：作用距离更远、抗干扰更好，雷达只负责中制导把光轴带过去。 */
    public static final IrSeekerSpec DUAL=new IrSeekerSpec(10,3,45,2.0,2400,.30,.45,6,.25,12);

    /**
     * IR-1: line-of-sight rates grow with the missile's speed; under /radarmissile speed k (world default 2.5 since 10-25) the head
     * tracks k times faster, so the endgame does not drop into MEMORY. k <= 1 keeps the authored spec.
     */
    public IrSeekerSpec trackScaled(double k){
        if(!(k>1.0)||!Double.isFinite(k))return this;
        return new IrSeekerSpec(searchHalfDeg,gateHalfDeg,gimbalDeg,trackRateDegPerTick*k,range,frontAspect,ccm,fuseRadius,lockApparent,memoryTicks,aircraftHullHeat);
    }

    /** 按弹种选导引头：双模弹 DUAL，其余按弹体。 */
    public static IrSeekerSpec forMissile(com.yourname.radaraddon.guidance.aam.AamKind kind,String className,boolean manpads){
        if(kind==com.yourname.radaraddon.guidance.aam.AamKind.AA_IR_RADAR)return DUAL;
        return forAirframe(className,manpads);
    }
    /** 仅机载纯红外弹接续挂架规则；舰载、单兵和双模弹保留各自规格。 */
    public static IrSeekerSpec forMissile(com.yourname.radaraddon.guidance.aam.AamKind kind,String className,boolean manpads,boolean airOnly){
        IrSeekerSpec spec=forMissile(kind,className,manpads);
        return airOnly&&kind==com.yourname.radaraddon.guidance.aam.AamKind.IR_FOX2&&spec==AAM?AIRCRAFT_FLIGHT:spec;
    }
    /** 挂架 13（近距红外）与 16（近距红外二型）发射的都是近距空空弹体，用同一导引头（修 16 号曾按双模 4000 格算的不一致）。 */
    public static IrSeekerSpec forRack(int rackKind) {
        return rackKind == 13 || rackKind == 16 ? AIRCRAFT_RACK : AAM;
    }

    public static IrSeekerSpec forAirframe(String className,boolean manpads){
        String n=className==null?"":className.toLowerCase();
        if(manpads||n.contains("portableantiair"))return MANPADS;
        if(n.contains("antiairmissiletanshe"))return SHIP_AA;
        return AAM;
    }
}
