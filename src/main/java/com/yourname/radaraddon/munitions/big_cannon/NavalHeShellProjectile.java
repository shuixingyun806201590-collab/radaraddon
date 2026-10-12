package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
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

public class NavalHeShellProjectile extends NavalFuzedShellProjectile {

	public NavalHeShellProjectile(EntityType<? extends NavalHeShellProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	protected Block renderBlock() {
		return RadarAddonMod.NAVAL_HE_SHELL_BLOCK.get();
	}

	@Override
	protected boolean onImpact(HitResult hitResult, AbstractCannonProjectile.ImpactResult impactResult,
			ProjectileContext projectileContext) {
		// CBC 延时碰炸在 shatter/shouldRemove 时直接不激活；HE 对着硬块几乎必 shatter。
		AbstractCannonProjectile.ImpactResult forFuze =
				new AbstractCannonProjectile.ImpactResult(impactResult.kinematics(), false);
		return super.onImpact(hitResult, forFuze, projectileContext);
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
		if (this.level() instanceof ServerLevel sl) {
			NavalBurst.he(sl, this, position);
		}
	}
}
