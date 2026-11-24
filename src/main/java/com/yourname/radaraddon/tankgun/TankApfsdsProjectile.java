package com.yourname.radaraddon.tankgun;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;

/**
 * TKG-1 the fired APFSDS round: CBC's own armour-piercing shot (no explosion, no fuze; CBC's penetration, entity damage
 * and every hook the project already has for CBC big-cannon shells), only drawn with the tank round's model. Its
 * numbers come from the INERT big-cannon handler by this entity type, i.e. from tank_apfsds_round.json. On the server
 * it leaves the world silently at the limits of {@link TankRoundLimits} (no chunk loading beyond loaded ground; range /
 * lifetime cap) - the stop-gap until TKG-2. Top-level class.
 */
public class TankApfsdsProjectile extends APShotProjectile {
	/** Where this round started on the server (null until its first tick; not saved: a reload restarts the count). */
	private Vec3 launch;
	private int flown;

	public TankApfsdsProjectile(EntityType<? extends APShotProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	public void tick() {
		if (this.level() instanceof ServerLevel sl && !this.isRemoved()) {
			if (this.launch == null) this.launch = this.position();
			String why = TankRoundLimits.reason(sl, this.launch, this.position(), this.getDeltaMovement(), this.flown++);
			if (why != null) {
				this.discard();
				return;
			}
		}
		super.tick();
	}

	@Override
	public BlockState getRenderedBlockState() {
		BlockState state = RadarAddonMod.TANK_APFSDS_BLOCK.get().defaultBlockState();
		return state.hasProperty(BlockStateProperties.FACING) ? state.setValue(BlockStateProperties.FACING, Direction.NORTH) : state;
	}
}
