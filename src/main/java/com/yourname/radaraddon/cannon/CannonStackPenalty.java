package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption;
import com.yourname.radaraddon.bread.cannon.MountedFlameLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 叠炮惩罚：每门已组装火炮看自己 5×5×5（切比雪夫半径 2）里的其它火炮数 n，
 * 装填时间和射击散布各叠 n 次。单独一门不罚。
 * <p>
 * 沿用 CBC 快射闩 {@code quickfiringBreechLoadingCooldown}，没有现成邻炮机制。
 */
public final class CannonStackPenalty {

	/** 5×5×5 含自身，邻格半径 2。 */
	public static final int CHEBYSHEV = 2;
	/** 每多一门邻炮：装填时间 ×(1 + n×此值)。2 门约 +18%，5 门约 +72%。 */
	public static final float RELOAD_PER = 0.18f;
	/** 每多一门邻炮加到 Entity.shoot 散布上。5 门约 +1.28，远距会明显散。 */
	public static final float SPREAD_PER = 0.32f;

	private static final ThreadLocal<PitchOrientedContraptionEntity> POCE = new ThreadLocal<>();

	private CannonStackPenalty() {}

	public static void pushPoce(@Nullable PitchOrientedContraptionEntity poce) {
		POCE.set(poce);
	}

	public static void popPoce() {
		POCE.remove();
	}

	@Nullable
	public static PitchOrientedContraptionEntity peekPoce() {
		return POCE.get();
	}

	@Nullable
	public static BlockPos mountPosOf(@Nullable PitchOrientedContraptionEntity poce) {
		if (poce == null) {
			return null;
		}
		ControlPitchContraption ctrl = poce.getController();
		if (ctrl instanceof ControlPitchContraption.Block block) {
			return block.getControllerBlockPos();
		}
		if (ctrl instanceof BlockEntity be) {
			return be.getBlockPos();
		}
		return null;
	}

	public static boolean isCountedMount(@Nullable BlockEntity be) {
		if (!CannonScopeAim.isMount(be)) {
			return false;
		}
		PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
		if (poce == null || !poce.isAlive() || poce.getContraption() == null) {
			return false;
		}
		Object c = poce.getContraption();
		if (c instanceof MountedRackContraption
				|| c instanceof MountedFlameLauncherContraption
				|| c instanceof MountedAntiairLauncherContraption
				|| c instanceof MountedFarRocketContraption
				|| c instanceof MountedOrdinanceContraption) {
			return false;
		}
		if (c instanceof MountedBigCannonContraption || c instanceof MountedAutocannonContraption) {
			return true;
		}
		String n = c.getClass().getName();
		return n.contains("MountedDualCannon")
				|| n.contains("MountedProjectileRack")
				|| n.contains("MountedTorpedoTube");
	}

	/** 不含自己。 */
	public static int neighborCount(@Nullable Level level, @Nullable BlockPos mountPos) {
		if (level == null || mountPos == null) {
			return 0;
		}
		int[] n = {0};
		ExistingBlockEntities.forEach(level, mountPos, CHEBYSHEV, CHEBYSHEV, CHEBYSHEV, be -> {
			if (be.getBlockPos().equals(mountPos)) {
				return;
			}
			if (isCountedMount(be)) {
				n[0]++;
			}
		});
		return n[0];
	}

	public static int neighborCountFromPoce(@Nullable PitchOrientedContraptionEntity poce) {
		if (poce == null) {
			return 0;
		}
		return neighborCount(poce.level(), mountPosOf(poce));
	}

	public static int scaleReload(int ticks, int neighbors) {
		if (ticks <= 0 || neighbors <= 0) {
			return ticks;
		}
		return Mth.ceil(ticks * (1.0f + RELOAD_PER * neighbors));
	}

	public static int scaleReloadFromPoce(@Nullable PitchOrientedContraptionEntity poce, int ticks) {
		return scaleReload(ticks, neighborCountFromPoce(poce));
	}

	public static float extraSpread(int neighbors) {
		if (neighbors <= 0) {
			return 0.0f;
		}
		return SPREAD_PER * neighbors;
	}

	public static float extraSpreadFromPoce(@Nullable PitchOrientedContraptionEntity poce) {
		return extraSpread(neighborCountFromPoce(poce));
	}
}
