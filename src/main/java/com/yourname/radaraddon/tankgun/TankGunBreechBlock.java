package com.yourname.radaraddon.tankgun;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

/**
 * TKG-1 tank gun breech: CBC's quick-firing breech (opens, loads while assembled, CBC's sliding-wedge animation) of
 * material {@link TankGunMaterial}. Loading, firing and failure are all CBC's. The one change: the wrench does nothing.
 * CBC's wrench turns a quick-firing breech into its sliding breech and hands out a quick-firing mechanism each time; the
 * tank breech has no sliding form, so it would turn into itself and mint a mechanism per click (same as the grapple
 * breech, GRP-1 review r1 item 8). Top-level class.
 */
public class TankGunBreechBlock extends QuickfiringBreechBlock {
	public TankGunBreechBlock(BlockBehaviour.Properties properties) {
		super(properties, TankGunMaterial.get(), () -> RadarAddonMod.TANK_GUN_BREECH_BLOCK.get());
	}

	@Override
	public BlockEntityType<? extends QuickfiringBreechBlockEntity> getBlockEntityType() {
		return RadarAddonMod.TANK_GUN_BREECH_BE.get();
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}

	@Override
	public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}
}
