package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure;
import com.yourname.radaraddon.munitions.NukeDetonationGuard;
import com.yourname.radaraddon.munitions.TaovNukeStrike;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/**
 * 巨炮核炮弹：撞击即走核炸弹起爆，不依赖面包航弹名字。
 */
public class NavalNukeShellProjectile extends NavalFuzedShellProjectile {

	/** 交给 ExplosionEvent.Start 监听者（领地/本舰安全）的爆炸半径：核弹 1000 伤害圈直径 200。 */
	static final float NUKE_START_POWER = 100.0F;

	private boolean detonated;

	public NavalNukeShellProjectile(EntityType<? extends NavalNukeShellProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	protected Block renderBlock() {
		return RadarAddonMod.NAVAL_NUKE_SHELL_BLOCK.get();
	}

	@Override
	protected boolean onImpact(HitResult hitResult, AbstractCannonProjectile.ImpactResult impactResult,
			ProjectileContext projectileContext) {
		AbstractCannonProjectile.ImpactResult forFuze =
				new AbstractCannonProjectile.ImpactResult(impactResult.kinematics(), false);
		boolean fuze = super.onImpact(hitResult, forFuze, projectileContext);
		if (!this.level().isClientSide() && !fuze) {
			Vec3 at = hitResult != null ? hitResult.getLocation() : null;
			this.detonate(at != null ? at : this.position());
			return true;
		}
		return fuze;
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(
			ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult) {
		// 核弹碰块只触发引信、不开穿甲通道；跟 CBC AbstractBigCannonProjectile 一样把撞击交给 onImpact。
		AbstractCannonProjectile.ImpactResult stop = new AbstractCannonProjectile.ImpactResult(
				AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		boolean remove = this.onImpact(blockHitResult, stop, projectileContext);
		return new AbstractCannonProjectile.ImpactResult(
				AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, remove);
	}

	@Override
	protected void detonate(Position position) {
		if (this.detonated || position == null) {
			return;
		}
		this.detonated = true;
		if (this.level() instanceof ServerLevel sl) {
			Vec3 blast = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(sl,
					new Vec3(position.x(), position.y(), position.z()));
			// 与其它巨炮弹同一入口：领地/本舰安全等 ExplosionEvent.Start 监听者可以否决；没有世界坐标就放弃。
			if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(this, blast, NUKE_START_POWER)) {
				return;
			}
			NukeDetonationGuard.ensureBlastChunks(sl, blast.x, blast.z);
			Nuke_dynamite_explodeProcedure.execute(sl, blast.x, blast.y, blast.z, this);
			TaovNukeStrike.onNuclearBomb(sl, blast.x, blast.y, blast.z, this);
		}
	}
}
