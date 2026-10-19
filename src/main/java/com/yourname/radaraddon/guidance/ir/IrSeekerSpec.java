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
    public IrSeekerSpec(double searchHalfDeg,double gateHalfDeg,double gimbalDeg,double trackRateDegPerTick,double range,double frontAspect,double ccm,double fuseRadius,double lockApparent,int memoryTicks){
        this.searchHalfDeg=searchHalfDeg;this.gateHalfDeg=gateHalfDeg;this.gimbalDeg=gimbalDeg;this.trackRateDegPerTick=trackRateDegPerTick;this.range=range;
        this.frontAspect=frontAspect;this.ccm=ccm;this.fuseRadius=fuseRadius;this.lockApparent=lockApparent;this.memoryTicks=memoryTicks;
    }
    /** 近距空空（全向，中等抗干扰）：1 台喷口尾后约 900 格可锁，迎头约 450 格。 */
    public static final IrSeekerSpec AAM=new IrSeekerSpec(12,2.5,40,1.5,1200,.25,.35,5,.37,10);
    /** 舰载红外防空。 */
    public static final IrSeekerSpec SHIP_AA=new IrSeekerSpec(14,3,45,1.8,900,.25,.30,5,.45,10);
    /** 单兵防空（尾追为主，抗干扰差）：鞘翅玩家约 120 格可锁。 */
    public static final IrSeekerSpec MANPADS=new IrSeekerSpec(8,3,35,1.2,700,.06,.15,4,.60,8);

    public static IrSeekerSpec forAirframe(String className,boolean manpads){
        String n=className==null?"":className.toLowerCase();
        if(manpads||n.contains("portableantiair"))return MANPADS;
        if(n.contains("antiairmissiletanshe"))return SHIP_AA;
        return AAM;
    }
}
