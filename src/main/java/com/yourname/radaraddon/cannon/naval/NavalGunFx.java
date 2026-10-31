package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.NavalGunFxPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 巨炮表现的服务端出口（NG-D2）：只发一个包，声音分层/延迟、抖屏衰减、粒子都在客户端算。顶层类。
 * 旧版服务端三遍放同一 ogg（48/64 音量 + 32 格 notify）、WEATHER 类别、96 格一刀切抖屏 + 面包抖屏，全部删除。
 */
public final class NavalGunFx {

	private NavalGunFx() {}

	/** FIRE packets of this and the previous game tick (world points): NavalFireFxFallback skips shells whose cannon sent one. */
	private static final java.util.List<Vec3> RECENT_FIRES = new java.util.ArrayList<>();
	private static long recentTick = -100L;

	static void noteFire(ServerLevel level, Vec3 world) {
		long now = level.getGameTime();
		if (now - recentTick > 1) {
			RECENT_FIRES.clear();
		}
		recentTick = now;
		if (RECENT_FIRES.size() < 256) {
			RECENT_FIRES.add(world);
		}
	}

	static boolean firedNear(ServerLevel level, Vec3 world, double radius) {
		if (level.getGameTime() - recentTick > 1) {
			return false;
		}
		for (Vec3 at : RECENT_FIRES) {
			if (at.distanceToSqr(world) <= radius * radius) {
				return true;
			}
		}
		return false;
	}

	public static void send(ServerLevel level, byte kind, @Nullable Vec3 at, @Nullable Vec3 dir, float power) {
		send(level, kind, 0, at, dir, power);
	}

	/** @param entity 开火时炮座 contraption 实体 id（客户端炮管后坐动画），其余 0 */
	public static void send(ServerLevel level, byte kind, int entity, @Nullable Vec3 at, @Nullable Vec3 dir,
			float power) {
		if (level == null || at == null || !Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z)
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		// 船上的炮/弹在船坞坐标里：点和方向都换回世界，远处玩家按世界距离收包、算声延迟。
		Object ship = VsPhysics.shipAt(level, BlockPos.containing(at));
		Vec3 world = BlastWorldPoint.worldOrNull(level, at);
		if (world == null) {
			return;
		}
		if (ship != null && dir != null && dir.lengthSqr() > 1.0e-8) {
			Vec3 wd = VsPhysics.directionToWorld(ship, dir, false);
			dir = wd != null ? wd : dir;
		}
		at = world;
		Vec3 d = dir == null || dir.lengthSqr() < 1.0e-8 ? new Vec3(0.0, 1.0, 0.0) : dir.normalize();
		double range = kind == NavalGunFxKinds.FIRE ? NavalGunFxKinds.FIRE_RANGE : NavalGunFxKinds.IMPACT_RANGE;
		double r2 = range * range;
		NavalGunFxPacket pkt = new NavalGunFxPacket(kind, entity, at.x, at.y, at.z, (float) d.x, (float) d.y, (float) d.z, power);
		if (kind == NavalGunFxKinds.FIRE) {
			noteFire(level, at);
		}
		for (ServerPlayer player : level.players()) {
			if (player.level() == level && player.distanceToSqr(at) <= r2) {
				ExtNetwork.sendToClient(player, pkt);
			}
		}
	}

	/** 弹第一次入水（CBC onImpactFluid）：AP 细高、其余粗矮水柱。只认水。 */
	public static void splash(net.minecraft.world.level.Level level, @Nullable Entity shell, Vec3 at,
			net.minecraft.world.level.material.FluidState fluid, boolean ap) {
		if (!(level instanceof ServerLevel sl) || fluid == null || !fluid.is(net.minecraft.tags.FluidTags.WATER)) {
			return;
		}
		send(sl, ap ? NavalGunFxKinds.SPLASH_AP : NavalGunFxKinds.SPLASH_HE, at,
				shell != null ? shell.getDeltaMovement() : null, 1.0F);
	}
}
