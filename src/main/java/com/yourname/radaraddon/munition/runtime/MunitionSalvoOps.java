package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import com.yourname.radaraddon.ordnance.OrdinanceBuild;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * G1 压测入口：在玩家视线前批量刷已登记 kind。顶层类。
 */
public final class MunitionSalvoOps {

	private MunitionSalvoOps() {
	}

	public static String fire(ServerLevel level, ServerPlayer player, int kind, int count, double spread) {
		if (level == null || player == null) {
			return "需要玩家";
		}
		MunitionDefinition def = MunitionTypes.CATALOG.byKind(kind);
		if (def == null) {
			return "未知 kind " + kind + "（已接 0/1/2/3/4/5）";
		}
		MunitionRuntime.get(level).enabled(true);
		Vec3 look = player.getLookAngle();
		Vec3 eye = player.getEyePosition();
		Vec3 right = new Vec3(-look.z, 0.0, look.x);
		if (right.lengthSqr() < 1.0e-8) {
			right = new Vec3(1.0, 0.0, 0.0);
		} else {
			right = right.normalize();
		}
		float spd = (kind == 0 || kind == 2 || kind == 4) ? 0.55f : 2.2f;
		int n = 0;
		for (int i = 0; i < count; i++) {
			try {
				Entity e = def.create(level);
				stampKind5(e, kind);
				double side = (i - (count - 1) * 0.5) * spread;
				Vec3 pos = eye.add(look.scale(5.0)).add(right.scale(side)).add(0.0, 0.25, 0.0);
				e.setPos(pos.x, pos.y, pos.z);
				if (e instanceof Projectile projectile) {
					projectile.setOwner(player);
					if (e instanceof AbstractArrow arrow) {
						arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
					}
					projectile.shoot(look.x, look.y, look.z, spd, 0.35f);
				}
				if (level.addFreshEntity(e)) {
					n++;
				}
			} catch (Throwable ignored) {
			}
		}
		return "salvo kind=" + kind + " id=" + def.id() + " spawned=" + n + "/" + count
				+ " proto=on  接着 /radar_munition status";
	}

	/** G4 首批 HE：MOTOR+CHARGE+NOSE 且带油。裸 create 是 CORE、无油，进不了运行时。 */
	private static void stampKind5(Entity e, int kind) {
		if (kind != 5 || !(e instanceof OrdinanceMissileEntity missile)) {
			return;
		}
		missile.setLayout(new byte[]{
				(byte) OrdinanceKind.MOTOR.ordinal(),
				(byte) OrdinanceKind.CHARGE.ordinal(),
				(byte) OrdinanceKind.NOSE.ordinal()
		});
		CompoundTag nbt = missile.getPersistentData();
		nbt.putInt(OrdinanceBallisticFlight.NBT_FUEL_LEFT, 1000);
		nbt.putInt(OrdinanceBallisticFlight.NBT_FUEL, 1000);
		nbt.putFloat(OrdinanceBallisticFlight.NBT_MID, OrdinanceBuild.DEFAULT_ACCEL);
		nbt.putFloat(OrdinanceBallisticFlight.NBT_TERM, OrdinanceBuild.DEFAULT_ACCEL);
		missile.setEngineLit(true);
	}
}
