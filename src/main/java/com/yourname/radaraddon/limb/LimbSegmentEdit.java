package com.yourname.radaraddon.limb;

import com.simibubi.create.AllInteractionBehaviours;
import com.simibubi.create.AllItems;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.RegistryObject;

/**
 * LIMB-8 (user 11-18: 「关节自己单独组装」, so a player can change one segment's decoration): one segment of an assembled leg
 * goes back into blocks and comes back on by itself, the rest of the leg staying assembled.
 * <ul>
 *   <li>Out: a wrench on a joint of the leg (LimbJointInteraction) - the leg straightens and that segment is blocks again.</li>
 *   <li>In: a wrench on that joint in the world ({@link #fromJoint}), or a click on the base (every segment out).</li>
 * </ul>
 * Mod-bus setup and the joint block's wrench. Top-level class.
 */
public final class LimbSegmentEdit {
	/** How far behind a joint its base may stand (cells): the longest limb of 5x5 hinges and a few fixed cells. */
	static final int SCAN = LimbChain.MAX_CELLS * 5 + 8;

	private LimbSegmentEdit() {}

	/** Mod bus: every limb hinge block answers a wrench on the moving leg. */
	public static void commonSetup(FMLCommonSetupEvent event) {
		event.enqueueWork(() -> {
			LimbJointInteraction b = new LimbJointInteraction();
			for (RegistryObject<Block> r : List.of(LimbRegistry.JOINT, LimbRegistry.JOINT_2, LimbRegistry.JOINT_3, LimbRegistry.JOINT_5,
					LimbRegistry.JOINT_WIDE)) {
				AllInteractionBehaviours.registerBehaviour(r.get(), b);
			}
		});
	}

	/**
	 * A wrench (not sneaking: that is Create's pick-up) on a joint in the world: if it is the hinge of a segment out being
	 * edited, that segment goes back on. PASS otherwise (the joint's other wrench uses are untouched).
	 */
	public static InteractionResult fromJoint(Level level, BlockPos pos, BlockState state, Player player, InteractionHand hand) {
		if (player.isShiftKeyDown() || !AllItems.WRENCH.isIn(player.getItemInHand(hand))) {
			return InteractionResult.PASS;
		}
		LimbBaseBlockEntity be = baseOf(level, pos, state);
		if (be == null) {
			return InteractionResult.PASS;
		}
		int j = be.outAt(pos);
		if (j < 0) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			be.editIn(j, player instanceof ServerPlayer sp ? sp : null);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	/**
	 * The base of the leg whose segment out has a hinge cell at {@code pos}: back along the hinge's facing from each cell of
	 * its cross-section the base's line could pass through (the base faces the same way). Null: none.
	 */
	@Nullable
	static LimbBaseBlockEntity baseOf(Level level, BlockPos pos, BlockState state) {
		int[] h = LimbHingeBlock.hingeOf(state);
		if (h == null) {
			return null;
		}
		Direction f = LimbHingeBlock.facing(state);
		Direction r = f.getClockWise();
		int n = h[0], ia = h[2], ib = h[3];
		for (int ja = 0; ja < n; ja++) {
			for (int jb = 0; jb < n; jb++) {
				BlockPos line = pos.relative(r, ja - ia).above(jb - ib);
				for (int d = 1; d <= SCAN; d++) {
					BlockPos c = line.relative(f, -d);
					if (!level.isLoaded(c)) {
						break;
					}
					if (level.getBlockState(c).getBlock() instanceof LimbBaseBlock) {
						if (level.getBlockEntity(c) instanceof LimbBaseBlockEntity be && be.outAt(pos) >= 0) {
							return be;
						}
						break;
					}
				}
			}
		}
		return null;
	}
}
