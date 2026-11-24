package com.yourname.radaraddon.tankgun;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;

/**
 * TKG-1 the fired APFSDS round: CBC's own armour-piercing shot (no explosion, no fuze; CBC's penetration, entity damage
 * and every hook the project already has for CBC big-cannon shells), only drawn with the tank round's model. Its
 * numbers come from the INERT big-cannon handler by this entity type, i.e. from tank_apfsds_round.json. Top-level class.
 */
public class TankApfsdsProjectile extends APShotProjectile {
	public TankApfsdsProjectile(EntityType<? extends APShotProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	public BlockState getRenderedBlockState() {
		BlockState state = RadarAddonMod.TANK_APFSDS_BLOCK.get().defaultBlockState();
		return state.hasProperty(BlockStateProperties.FACING) ? state.setValue(BlockStateProperties.FACING, Direction.NORTH) : state;
	}
}
