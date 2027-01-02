package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * PL-023 P1b: a right-click on a live block's stand-in in the turret part is the click on the real block: Create's own
 * contraption interaction (client ray, its packet) lands here on both sides; the server hands it to the real block's
 * {@code use} at its built position, then, when the block passed, to the held item's {@code useOn} if the item is in the {@code radaraddon:turret_live_use} tag - whatever that block does on a click (load, open its screen) happens as usual.
 * Registered through Create's interaction behaviour registry for every block in the live tag (no mixin).
 * Top-level class.
 */
public final class TurretLiveInteraction extends MovingInteractionBehaviour {
	public static final TurretLiveInteraction INSTANCE = new TurretLiveInteraction();

	private TurretLiveInteraction() {}

	@Override
	public boolean handlePlayerInteraction(Player player, InteractionHand activeHand, BlockPos localPos, AbstractContraptionEntity contraptionEntity) {
		if (!(contraptionEntity instanceof CranePartEntity part) || part.owner() == null) {
			return false;
		}
		Level level = part.level();
		if (!level.isLoaded(part.owner()) || !(level.getBlockEntity(part.owner()) instanceof TurretRingBlockEntity ring)) {
			return false;
		}
		BlockPos real = TurretAssembler.pivot(ring.getBlockPos()).offset(localPos);
		if (!ring.isLive(real)) {
			return false;
		}
		if (level.isClientSide()) {
			// true: Create sends its interaction packet and the server does the click
			return true;
		}
		BlockState state = level.getBlockState(real);
		if (!TurretRegistry.isLiveBlock(state)) {
			return false;
		}
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(real), Direction.UP, real, false);
		// vanilla's order: the block first, then - when the block did not take the click - the held item on the block
		// (CREW-P3T L2: a gun-sight item put on a trunnion works on an active turret as on a stowed one)
		// Only for items in the tag (review AH1): the turret's world cells are empty while it is active, so any other item's
		// useOn (a block placed, a bucket, flint and steel) would put something into the cells the turret is written back to.
		if (!state.use(level, player, activeHand, hit).consumesAction() && player.getItemInHand(activeHand).is(TurretRegistry.LIVE_USE)) {
			player.getItemInHand(activeHand).useOn(new net.minecraft.world.item.context.UseOnContext(player, activeHand, hit));
		}
		return true;
	}
}
