package com.yourname.radaraddon.ai.tac;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 队友机（PL-014 R6）按机型分到三种驾驶员：{@link GaSupport#GA} 对地攻击（GaDriver）、{@link GaSupport#TAC} 战术空战（TacDriver）、
 * {@link GaSupport#HELI} 攻击直升机（HeliDriver）。电台侧只经这里调用。服务器线程。顶层类。
 */
public final class SupportDrivers {
	private SupportDrivers() {
	}

	public static void reserve(int driver, long sid) {
		switch (driver) {
			case GaSupport.TAC -> TacDriver.reserveSupport(sid);
			case GaSupport.HELI -> HeliDriver.reserveSupport(sid);
			default -> GaDriver.reserveSupport(sid);
		}
	}

	/** 接管：{@code blueprint} 是 AI_INFO 名（决定对地机挂载 / 直升机类型）。Null = 在飞。 */
	public static String support(ServerLevel l, int driver, long sid, String blueprint, Vec3 anchor) {
		return switch (driver) {
			case GaSupport.TAC -> TacDriver.support(l, sid, anchor);
			case GaSupport.HELI -> HeliDriver.support(l, sid, "ch53-lift".equals(blueprint)?HeliPilot.LIFT:HeliRoster.kind(blueprint), anchor);
			default -> GaDriver.support(l, sid, GaRoster.loadout(blueprint), anchor);
		};
	}

	/** Fixed-wing pilots command a direction each tick. They have no stored list of future nodes. */
	public static TacV heading(int driver,long sid){
		if(driver==GaSupport.TAC){
			TacPilot p=TacDriver.pilot(sid);
			return p==null || !p.steering || p.lastCmd==null?null:p.lastCmd.dir;
		}
		if(driver!=GaSupport.GA)return null;
		GaPilot p=GaDriver.pilot(sid);
		return p==null || !p.steering || p.lastCmd==null?null:p.lastCmd.dir;
	}

	public static GaSupport supportOf(int driver, long sid) {
		return switch (driver) {
			case GaSupport.TAC -> TacDriver.supportOf(sid);
			case GaSupport.HELI -> HeliDriver.supportOf(sid);
			default -> GaDriver.supportOf(sid);
		};
	}

	public static String strike(ServerLevel l, int driver, long sid, Vec3 point) {
		return strike(l, driver, sid, point, 0);
	}

	/** RW-3：{@code hour} = 进入方向钟点（1..12；其它 = 不指定），先交给这架的 GaSupport，再照常呼叫。 */
	public static String strike(ServerLevel l, int driver, long sid, Vec3 point, int hour) {
		GaSupport s = supportOf(driver, sid);
		if (s != null) s.nextIngress(hour);
		return switch (driver) {
			case GaSupport.TAC -> TacDriver.supportStrike(l, sid, point);
			case GaSupport.HELI -> HeliDriver.supportStrike(l, sid, point);
			default -> GaDriver.supportStrike(l, sid, point);
		};
	}

	public static void end(ServerLevel l, int driver, long sid, String why) {
		switch (driver) {
			case GaSupport.TAC -> TacDriver.endSupport(l, sid, why);
			case GaSupport.HELI -> HeliDriver.endSupport(l, sid, why);
			default -> GaDriver.endSupport(l, sid, why);
		}
	}

    /** Snapshot actual expenditure before end() releases the pilot. */
    public static java.util.Map<String,Integer> expenditure(int driver,long sid) {
        var out=new java.util.HashMap<String,Integer>();
        if(driver==GaSupport.HELI){
            var p=HeliDriver.pilot(sid);
            if(p==null || p.transport())return java.util.Map.of();
            if(p.stores.yard!=null && com.yourname.radaraddon.vs2.VsPhysics.shipById(p.stores.yard,sid)!=null)
                p.stores.verify(sid);
            out.putAll(p.mission.due(p.stores.cost()));
        }else if(driver==GaSupport.TAC){
            var p=TacDriver.pilot(sid);
            if(p!=null){
                debit(out,"radaraddon:far_missile_1",p.shotsFar);
                debit(out,"radaraddon:closemissile_1",p.shotsClose);
                debit(out,"createbigcannons:autocannon_cartridge",p.gunRounds);
            }
        }else if(driver==GaSupport.GA){
            var p=GaDriver.pilot(sid);
            if(p!=null){
                debit(out,"radaraddon:agmmissile_1",p.shotsAgm);
                debit(out,"radaraddon:rockets",p.rockets);
                if(p.jdam)debit(out,"radaraddon:jdam_2",p.jdamShots);
                if(p.cbu)debit(out,"radaraddon:cluster500_bomb",p.bombShots);
                debit(out,"createbigcannons:autocannon_cartridge",p.gunRounds);
            }
        }
        return java.util.Map.copyOf(out);
    }
    private static void debit(java.util.Map<String,Integer> out,String key,long count){
        if(count>0)out.put(key,(int)Math.min(Integer.MAX_VALUE,count));
    }

	/** 地面高度（已加载区块），与驾驶员看到的一样。 */
	public static double groundAt(ServerLevel l, double x, double z) {
		return TacSense.ground(l, x, z);
	}
}
