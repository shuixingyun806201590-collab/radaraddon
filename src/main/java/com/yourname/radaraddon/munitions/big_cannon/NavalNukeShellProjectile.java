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
import rbasamoyai.createbigcannons.config.CBCCfgMunitions;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/**
 * 巨炮核炮弹：撞击即走核炸弹起爆，不依赖面包航弹名字。
 */
public class NavalNukeShellProjectile extends NavalFuzedShellProjectile {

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
			this.detonate(this.position());
			return true;
		}
		return fuze;
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(
			ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult) {
		AbstractCannonProjectile.ImpactResult result =
				super.calculateBlockPenetration(projectileContext, state, blockHitResult);
		if (result.kinematics() == AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE
				&& projectileContext.griefState() != CBCCfgMunitions.GriefState.NO_DAMAGE) {
			NavalShellBreach.punchLayer(this.level(), blockHitResult.getBlockPos(), blockHitResult.getDirection());
		}
		return result;
	}

	@Override
	protected void detonate(Position position) {
		if (this.detonated || position == null) {
			return;
		}
		this.detonated = true;
		if (this.level() instanceof ServerLevel sl) {
			NukeDetonationGuard.ensureBlastChunks(sl, position.x(), position.z());
			Nuke_dynamite_explodeProcedure.execute(sl, position.x(), position.y(), position.z());
			TaovNukeStrike.onNuclearBomb(sl, position.x(), position.y(), position.z(), this);
		}
	}
}
