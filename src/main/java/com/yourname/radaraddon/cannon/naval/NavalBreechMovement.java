package com.yourname.radaraddon.cannon.naval;

import com.simibubi.create.content.contraptions.BlockMovementChecks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 巨炮螺闩可被活塞/强力胶收进结构。顶层类，禁止内部类型。
 * TAOV 对 {@code PushReaction.BLOCK} 直接 FAIL；CBC 的 SUCCESS 若后注册就救不了。
 */
public final class NavalBreechMovement {

	private static boolean checks;

	private NavalBreechMovement() {}

	public static void boot() {
		if (checks) {
			return;
		}
		checks = true;
		BlockMovementChecks.registerMovementAllowedCheck((state, world, pos) -> {
			if (state.getBlock() instanceof NavalScrewBreechBlock) {
				return BlockMovementChecks.CheckResult.SUCCESS;
			}
			return BlockMovementChecks.CheckResult.PASS;
		});
		BlockMovementChecks.registerAttachedCheck((state, world, pos, attached) -> {
			if (!(state.getBlock() instanceof NavalScrewBreechBlock)) {
				return BlockMovementChecks.CheckResult.PASS;
			}
			Direction facing = state.getValue(BlockStateProperties.FACING);
			return attached == facing
					? BlockMovementChecks.CheckResult.SUCCESS
					: BlockMovementChecks.CheckResult.PASS;
		});
		BlockMovementChecks.registerNotSupportiveCheck((state, facing) -> {
			if (state.getBlock() instanceof NavalScrewBreechBlock) {
				return BlockMovementChecks.CheckResult.FAIL;
			}
			return BlockMovementChecks.CheckResult.PASS;
		});
	}
}
