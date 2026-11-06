package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * CL-OWN（用户 11-06："集束炸弹全炸自己身上了"，日志：jh17-cbu 每个罐开罐都是威力 10 的高爆，`ships=[224] shipBroken=31`、
 * `ai-combat-mass ship=224 fraction=0.220`）：集束罐离机 1.5 s 开罐时，投弹机就在它上方 / 前方 10~20 m（低空加速通场、平飞轰炸都一样）。
 * 罐挨着自己的载机（发射船包围盒外扩 {@link #clearance} 米内）开罐 = 只是抛撒：子弹、闪光、声音照旧，不炸载机、不扣它的 TAOV 血条、
 * 不伤机上的人。别的船、离载机远的开罐不变。服务端主线程。顶层类。
 */
public final class ClusterCarrier {
	private ClusterCarrier() {
	}

	/** 离载机包围盒多近算"挨着"（m）：至少 16，威力每点 3 m（500 kg 罐威力 10 → 30 m，罐开罐的爆炸够不着更远）。 */
	public static double clearance(float power) {
		return Math.max(16.0, 3.0 * power);
	}

	/** 纯规则：开罐点在载机包围盒外扩 {@link #clearance} 内。 */
	public static boolean nearBox(@Nullable AABB carrier, @Nullable Vec3 at, float power) {
		return carrier != null && at != null && carrier.inflate(clearance(power)).contains(at);
	}

	/** 这个罐（{@code src}）是不是挨着投下它的船开罐（发射船号由挂架 / AI 投放时打的标）。 */
	public static boolean near(@Nullable ServerLevel sl, @Nullable Entity src, @Nullable Vec3 at, float power) {
		if (sl == null || src == null || at == null) return false;
		long launch = BreadMissileVsSafety.launchShipId(src);
		if (launch <= 0L) return false;
		Object ship = VS2ReflectionHelper.getShipById(sl, launch);
		return ship != null && nearBox(VS2ReflectionHelper.getShipAABB(ship), at, power);
	}
}
