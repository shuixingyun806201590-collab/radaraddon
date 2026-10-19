package com.yourname.radaraddon.guidance.ir;

import net.minecraft.world.phys.Vec3;

/**
 * 红外热度模型（单位 JET = 一台满推喷口，与 IrHeatIndex.JET_UNIT 一致）。
 * 视在热 = 热度 × 角度系数 / 距离²：导引头比较的是这个数，不知道热源是什么。
 */
public final class IrSignature {
    public static final double JET=300_000.0;
    public static final double FLARE_PEAK=2.5*JET;
    /** 干扰弹有效燃烧时长（tick），之后热度归零。 */
    public static final int FLARE_BURN=140;
    public static final double PLAYER=.010*JET,PLAYER_FLYING=.030*JET,MOB_PER_M3=.004*JET,BURNING=.25*JET;
    /** 太阳视在热：任何目标都盖不过。 */
    public static final double SUN_APPARENT=50.0;
    /** 太阳视半径：太阳盘边缘进入导引头视场就会被吸走。 */
    public static final double SUN_DISK_DEG=0.5;
    /** 低空下视：地面热背景把对比度压到这个比例。 */
    public static final double GROUND_CLUTTER=.6;
    private IrSignature(){}

    public static double apparent(double heat,double dist){double d=Math.max(8.0,dist);return heat/(d*d);}

    /**
     * 喷口角度系数：从尾后看（视线与目标航向同向）为 1，迎头降到 front。
     * @param losToTarget 导弹→目标的视线（不必单位化）
     * @param heading 目标航向（速度方向）；静止或太慢传 null，按侧面算
     */
    public static double aspect(Vec3 losToTarget,Vec3 heading,double front){
        if(heading==null||heading.lengthSqr()<1e-6||losToTarget.lengthSqr()<1e-9)return front+(1-front)*.25;
        double c=Math.max(-1,Math.min(1,heading.normalize().dot(losToTarget.normalize())));
        double rear=(1+c)/2;return front+(1-front)*rear*rear;
    }
    /** 气动加热（与角度无关）：60 格/秒约 0.12 台喷口，封顶 0.4。 */
    public static double aero(double speedBps){double s=speedBps/60.0;return Math.min(.4,.12*s*s)*JET;}

    /** VS 船/飞机：推进热按角度 + 气动加热。 */
    public static double ship(double engineHeat,Vec3 velBps,Vec3 losToTarget,double front){
        double speed=velBps==null?0:velBps.length();Vec3 heading=speed>2?velBps:null;
        return Math.max(0,engineHeat)*aspect(losToTarget,heading,front)+aero(speed);
    }
    /** 玩家/生物：体温小热源；着火大增；飞行（鞘翅/创造飞行/离地高速）略增。 */
    public static double living(boolean player,boolean flying,boolean onFire,double volumeM3){
        double base=player?(flying?PLAYER_FLYING:PLAYER):Math.max(.2,volumeM3)*MOB_PER_M3;
        return base+(onFire?BURNING:0);
    }
    /** 干扰弹：点燃后 3 tick 升到峰值，然后线性衰减到 FLARE_BURN 归零。 */
    public static double flare(int ageTicks){
        if(ageTicks<0)return 0;if(ageTicks<3)return FLARE_PEAK*(ageTicks+1)/3.0;
        return ageTicks>=FLARE_BURN?0:FLARE_PEAK*(1-(ageTicks-3)/(double)(FLARE_BURN-3));
    }
    /** 战役虚拟单位：战斗机 1 台喷口，轰炸机 1.6 台，舰艇 2 台（舰艇不算尾焰角度）。 */
    public static double campaign(String kind,Vec3 velBps,Vec3 losToTarget,double front){
        double engines="BOMBER".equals(kind)?1.6:"SHIP".equals(kind)?2.0:1.0;
        if("SHIP".equals(kind))return engines*JET*.35;
        return ship(engines*JET,velBps,losToTarget,front);
    }
}
