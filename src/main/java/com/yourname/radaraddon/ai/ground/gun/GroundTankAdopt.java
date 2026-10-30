package com.yourname.radaraddon.ai.ground.gun;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.body.GroundTurretProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * GV-9 {@code /radar_gv3 adopt}: hands an existing hull with a CBC cannon mount (e.g. {@code /cai spawn default T72}, which nobody drives)
 * to GV-3: assembles the mount if it is not, then registers the gun ({@link GroundGunRegistry#attach}). The answer starts with "!" on
 * failure. Server thread. Top-level class.
 */
final class GroundTankAdopt {
	private GroundTankAdopt() {
	}

	static String adopt(ServerLevel level, Vec3 at, double radius) {
		Object best = null;
		double bd = radius;
		for (Object ship : VsPhysics.allShips(level)) {
			AABB box = VsPhysics.worldBounds(ship);
			if (box == null) continue;
			double d = Math.sqrt(box.distanceToSqr(at));
			if (d <= bd) {
				bd = d;
				best = ship;
			}
		}
		if (best == null) return "!" + (int) radius + " 格内没有船体";
		long sid = VsPhysics.shipId(best);
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(best, level);
		if (yard == null) yard = level;
		BlockPos mount = GroundTankBuild.findMountPublic(yard, best);
		if (mount == null) return "!船 " + sid + " 里没有 CBC 炮座";
		BlockEntity be = ExistingBlockEntities.get(yard, mount);
		if (!(be instanceof ICannonAccess acc)) return "!炮座方块实体没加载";
		if (!acc.taov$isAssembled()) acc.taov$assemble();
		if (!acc.taov$isAssembled() || GroundTurretProbe.mountGun(acc) == null) {
			return "!炮座没组装起来：" + GroundTurretProbe.mountWhyPublic(be, yard, mount);
		}
		GroundGunRegistry.attach(level, sid, mount, GroundTankSpawner.blueprint(level, "t72"));
		return "GV-9：船 " + sid + " 的炮交给 GV-3（炮座 " + mount.toShortString() + "）；/radar_gv3 target me 试瞄，/radar_ai ground goto 开车";
	}
}
