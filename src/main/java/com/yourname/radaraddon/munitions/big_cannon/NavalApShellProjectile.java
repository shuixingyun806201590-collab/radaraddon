package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

public class NavalApShellProjectile extends NavalFuzedShellProjectile {

	public NavalApShellProjectile(EntityType<? extends NavalApShellProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	protected Block renderBlock() {
		return RadarAddonMod.NAVAL_AP_SHELL_BLOCK.get();
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(
			ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult) {
		if (NavalApImpact.tryMagazine(this, state, blockHitResult)) {
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		}
		AbstractCannonProjectile.ImpactResult raw = NavalApImpact.apply(
				this,
				this.getForces(this.position(), this.getDeltaMovement()),
				this.canHitSurface(),
				this.getBallisticProperties(),
				projectileContext,
				state,
				blockHitResult);
		boolean extra = this.onImpact(blockHitResult, raw, projectileContext);
		return new AbstractCannonProjectile.ImpactResult(raw.kinematics(), raw.shouldRemove() || extra);
	}

	@Override
	protected void detonate(Position position) {
		if (this.level() instanceof ServerLevel sl) {
			NavalBurst.apCabin(sl, this, position);
		}
	}
}
