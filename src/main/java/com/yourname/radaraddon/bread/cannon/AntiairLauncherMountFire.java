package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Shared AA missile spawn used by world blocks and CBC-mounted contraptions.
 */
public final class AntiairLauncherMountFire {
	public static final String AMMO_KEY = "missileammo";
	public static final String CHANNEL_MODE_KEY = "\u9891\u9053\u6A21\u5F0F";
	public static final String CHANNEL_KEY = "\u9891\u9053";

	private AntiairLauncherMountFire() {}

	/** World launchers may be on a moving VS hull; their block position/direction is not a world pose. */
	public static boolean fireWorld(ServerLevel level,BlockEntity be,net.minecraft.core.Direction facing) {
		if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) || be==null || facing==null) return false;
		var pos=be.getBlockPos();
		if (com.yourname.radaraddon.world.ExistingBlockEntities.get(level,pos)!=be || be.isRemoved()) return false;
		Vec3 look=new Vec3(facing.getStepX(),facing.getStepY()+0.05,facing.getStepZ()).normalize();
		Vec3 from=Vec3.atCenterOf(pos).add(look.scale(AntiairLauncherTriad.MUZZLE_ALONG));
		var ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,pos);
		if(ship!=null) {
			from=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,from,false);
			look=com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,look,false);
		}
		return tryFire(level,be,from,look,pos);
	}

	public static boolean tryFire(ServerLevel level, BlockEntity be, Vec3 from, Vec3 look) {
		return tryFire(level, be, from, look, null);
	}

	public static boolean tryFire(ServerLevel level, BlockEntity be, Vec3 from, Vec3 look, @Nullable BlockPos bindPos) {
		if (level == null || be == null || from == null || look == null) {
			return false;
		}
		BlockPos bindAt = bindPos != null ? bindPos : be.getBlockPos();
		if (com.yourname.radaraddon.world.ExistingBlockEntities.get(level,bindAt)==be && RackNativeFire.blocked(level,bindAt)) return false;
		if (look.lengthSqr() < 1.0E-8) {
			return false;
		}
		if (!com.yourname.radaraddon.munition.MunitionLoad.aaReadyToFire(be)) {
			return false;
		}
		int variant = AaLauncherAmmo.popVariant(be);
		if (variant <= 0) {
			return false;
		}

		Vec3 dir = look.normalize();
		AbstractArrow arrow = new AntiairmissiletansheEntity(MianbaosModernwarfareModEntities.ANTIAIRMISSILETANSHE.get(), level);
		arrow.setBaseDamage(20.0);
		arrow.setKnockback(5);
		arrow.setSilent(true);
		arrow.setPos(from.x, from.y, from.z);
		arrow.shoot(dir.x, dir.y, dir.z, 2.0F, 0.0F);
		arrow.getPersistentData().putBoolean(CHANNEL_MODE_KEY, be.getPersistentData().getBoolean(CHANNEL_MODE_KEY));
		arrow.getPersistentData().putString(CHANNEL_KEY, be.getPersistentData().getString(CHANNEL_KEY));
		AaLauncherAmmo.tagMissile(arrow, variant);
		long lockId = 0L;
		if (bindAt != null) {
			lockId = com.yourname.radaraddon.cannon.TurretRadarBind.lockedShip(level, bindAt);
		}
		if (lockId != 0L) {
			arrow.getPersistentData().putLong("target_ship", lockId);
		}
		com.yourname.radaraddon.AamDropSafe.markFromRack(arrow, level, be.getBlockPos(), dir);
		com.yourname.radaraddon.bread.procedures.RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, level, be.getBlockPos());
		if (!RackNativeFire.add(level,bindAt,arrow)) {
			AaLauncherAmmo.restoreFront(be, variant);
			return false;
		}
		level.sendParticles((SimpleParticleType) MianbaosModernwarfareModParticleTypes.SPARK.get(),
				from.x, from.y, from.z, 5, 0.5, 0.5, 0.5, 0.1);
		level.sendParticles(ParticleTypes.POOF, from.x, from.y, from.z, 5, 0.5, 0.5, 0.5, 0.1);
		BlockPos soundPos = BlockPos.containing(from);
		level.playSound(null, soundPos,
				ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "missile_launcher")),
				SoundSource.NEUTRAL, 3.0F, 0.8F);
		com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(arrow);
		com.yourname.radaraddon.munition.MunitionLoad.onAaFiredBe(be, be.getBlockPos());
		return true;
	}
}
