package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.bread.procedures.FireBombexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.GroundMissileexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure;
import com.yourname.radaraddon.munitions.ClusterSubOps;
import com.yourname.radaraddon.munitions.EarthPenetratorOps;
import com.yourname.radaraddon.munitions.GasCloudTracker;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.munitions.TaovNukeStrike;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 弹头分发：只改 ordinance 爆炸路径，不碰 NukeSpectacleRenderer / FAR_MESH。
 */
public final class OrdinanceWarhead {

	private OrdinanceWarhead() {}

	public static OrdinanceKind noseOf(OrdinanceMissileEntity missile) {
		if (missile == null) {
			return OrdinanceKind.NOSE;
		}
		CompoundTag nbt = missile.getPersistentData();
		if (nbt.contains(OrdinanceBallisticFlight.NBT_NOSE)) {
			OrdinanceKind stamped = OrdinanceKind.fromCode(nbt.getByte(OrdinanceBallisticFlight.NBT_NOSE) & 0xFF);
			if (stamped.isNose()) {
				return stamped;
			}
		}
		return OrdinanceKind.noseFromLayout(missile.layout());
	}

	public static boolean tickPenetrator(OrdinanceMissileEntity missile) {
		if (missile == null || missile.level().isClientSide()) {
			return false;
		}
		if (noseOf(missile) != OrdinanceKind.NOSE_AP) {
			return false;
		}
		CompoundTag nbt = missile.getPersistentData();
		if (!nbt.contains(EarthPenetratorOps.NBT_BUDGET) && !missile.stuckInGround()) {
			return false;
		}
		EarthPenetratorOps.tick(missile);
		return !missile.isAlive();
	}

	public static boolean onBlockHit(OrdinanceMissileEntity missile, BlockHitResult hit) {
		if (noseOf(missile) != OrdinanceKind.NOSE_AP) {
			return false;
		}
		EarthPenetratorOps.onBlockHit(missile, hit);
		return true;
	}

	public static boolean onStuck(OrdinanceMissileEntity missile) {
		if (noseOf(missile) != OrdinanceKind.NOSE_AP) {
			return false;
		}
		EarthPenetratorOps.onStuck(missile);
		return true;
	}

	public static void detonate(OrdinanceMissileEntity missile) {
		if (missile == null || missile.level().isClientSide()) {
			return;
		}
		OrdinanceKind nose = noseOf(missile);
		double x = missile.getX();
		double y = missile.getY();
		double z = missile.getZ();
		float yield = OrdinanceLaunch.yieldOf(missile);
		switch (nose) {
			case NOSE_AP -> {
				EarthPenetratorOps.arm(missile);
				EarthPenetratorOps.detonate(missile, new Vec3(x, y, z));
			}
			case NOSE_GAS -> {
				if (missile.level() instanceof ServerLevel sl) {
					double r = GasCloudTracker.RADIUS * 2.5 * Math.max(0.4, yield);
					GasCloudTracker.start(sl, new Vec3(x, y, z), missile, r);
				}
				missile.discard();
			}
			case NOSE_NUKE -> {
				Nuke_dynamite_explodeProcedure.executeAirbomb(missile.level(), x, y, z, missile);
				TaovNukeStrike.onNuclearBomb(missile.level(), x, y, z, missile);
				if (missile.isAlive()) {
					missile.discard();
				}
			}
			case NOSE_CLUSTER -> {
				int bombs = Mth.clamp(Math.round(6.0F * Math.max(0.4F, yield)), 6, 14);
				float clusterHe = TaovHeBlast.CLUSTER_POWER * Math.max(0.4F, yield);
				ClusterSubOps.openCanister(missile.level(), x, y, z, missile, clusterHe, bombs);
				if (missile.isAlive()) {
					missile.discard();
				}
			}
			case NOSE_NAPALM -> {
				FireBombexplodeProcedure.execute(missile.level(), x, y, z, missile);
				if (missile.isAlive()) {
					missile.discard();
				}
			}
			default -> GroundMissileexplodeProcedure.execute(missile.level(), x, y, z, missile);
		}
		if (nose != OrdinanceKind.NOSE_AP && missile.isAlive() && !missile.level().isClientSide()) {
			missile.discard();
		}
	}
}
