package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.AntiairLauncherTriad;
import com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption;
import com.yourname.radaraddon.bread.cannon.MountedFlameLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 火控雷达把一级 {@code ordinance_tel} 当 CBC 炮座用：扫嵌套防空/弹道/二级挂架、锁后拧、座姿开火。
 * 必须顶层类，禁止内部 record。
 */
public final class OrdinanceTelFcr {

	private OrdinanceTelFcr() {}

	public static boolean isPrimary(@Nullable BlockEntity be) {
		return be instanceof OrdinanceTelBlockEntity tel && tel.yawAxis();
	}

	public static boolean isAssembledPrimary(@Nullable BlockEntity be) {
		return isPrimary(be) && ((OrdinanceTelBlockEntity) be).taov$isAssembled();
	}

	public static boolean isAssembledTel(@Nullable BlockEntity be) {
		return be instanceof OrdinanceTelBlockEntity tel && tel.taov$isAssembled();
	}

	@Nullable
	public static PitchOrientedContraptionEntity firstAa(@Nullable BlockEntity be) {
		return firstPoce(be, true, false);
	}

	@Nullable
	public static PitchOrientedContraptionEntity firstOrdinance(@Nullable BlockEntity be) {
		return firstPoce(be, false, true);
	}

	public static boolean hasAa(@Nullable BlockEntity be) {
		if (firstAa(be) != null) {
			return true;
		}
		return hasLauncherOnMoved(be);
	}

	public static boolean fire(ServerLevel sl, BlockPos pos) {
		if (sl == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		BlockEntity be = ExistingBlockEntities.get(sl, pos);
		if (!isAssembledPrimary(be)) {
			return false;
		}
		OrdinanceTelBlockEntity tel = (OrdinanceTelBlockEntity) be;
		tel.taov$fire(15, true);
		tel.taov$fire(0, true);
		return true;
	}

	/**
	 * 一级/二级已组装：世界格是空气，挂架在 {@code moved()} 及乘客 Contraption 里。
	 * 按原格写入 FCR 清单，避免只在转台格报一份。
	 */
	public static void collectSlots(@Nullable BlockEntity be, List<LaserPodRackScan.Slot> out) {
		if (!(be instanceof OrdinanceTelBlockEntity tel) || out == null || !tel.taov$isAssembled()) {
			return;
		}
		AbstractContraptionEntity moved = tel.moved();
		if (moved == null || !moved.isAlive()) {
			return;
		}
		Set<Integer> walked = new HashSet<>();
		walkAce(moved, out, walked);
		if (moved.getContraption() instanceof OrdinanceTelContraption oc) {
			for (AbstractContraptionEntity nested : oc.keptNests) {
				walkAce(nested, out, walked);
			}
		}
	}

	@Nullable
	private static PitchOrientedContraptionEntity firstPoce(@Nullable BlockEntity be, boolean aa, boolean ordinance) {
		if (!(be instanceof OrdinanceTelBlockEntity tel) || !tel.yawAxis()) {
			return null;
		}
		AbstractContraptionEntity moved = tel.moved();
		if (moved == null || !moved.isAlive()) {
			return null;
		}
		PitchOrientedContraptionEntity hit = match(moved, aa, ordinance);
		if (hit != null) {
			return hit;
		}
		for (Entity p : moved.getPassengers()) {
			if (!(p instanceof AbstractContraptionEntity ace) || !ace.isAlive()) {
				continue;
			}
			hit = match(ace, aa, ordinance);
			if (hit != null) {
				return hit;
			}
			for (Entity n : ace.getPassengers()) {
				if (!(n instanceof AbstractContraptionEntity nested) || !nested.isAlive()) {
					continue;
				}
				hit = match(nested, aa, ordinance);
				if (hit != null) {
					return hit;
				}
			}
		}
		return null;
	}

	@Nullable
	private static PitchOrientedContraptionEntity match(AbstractContraptionEntity ace, boolean aa, boolean ordinance) {
		if (!(ace instanceof PitchOrientedContraptionEntity poce) || !poce.isAlive()) {
			return null;
		}
		Object c = poce.getContraption();
		if (aa && c instanceof MountedAntiairLauncherContraption) {
			return poce;
		}
		if (ordinance && c instanceof MountedOrdinanceContraption) {
			return poce;
		}
		return null;
	}

	private static boolean hasLauncherOnMoved(@Nullable BlockEntity be) {
		if (!(be instanceof OrdinanceTelBlockEntity tel) || !tel.taov$isAssembled()) {
			return false;
		}
		AbstractContraptionEntity moved = tel.moved();
		if (moved == null || !moved.isAlive()) {
			return false;
		}
		Set<Integer> walked = new HashSet<>();
		if (aceHasLauncher(moved, walked)) {
			return true;
		}
		if (moved.getContraption() instanceof OrdinanceTelContraption oc) {
			for (AbstractContraptionEntity nested : oc.keptNests) {
				if (aceHasLauncher(nested, walked)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean aceHasLauncher(@Nullable AbstractContraptionEntity ace, Set<Integer> walked) {
		if (ace == null || !ace.isAlive() || !walked.add(ace.getId())) {
			return false;
		}
		Contraption c = ace.getContraption();
		if (c instanceof MountedAntiairLauncherContraption) {
			return true;
		}
		if (c != null && c.presentBlockEntities != null) {
			for (BlockEntity launcher : c.presentBlockEntities.values()) {
				if (AntiairLauncherTriad.isLauncherBe(launcher)) {
					return true;
				}
			}
		}
		if (c != null && c.getBlocks() != null) {
			for (StructureBlockInfo info : c.getBlocks().values()) {
				if (info != null && info.state() != null && LaserPodRackScan.kindOf(info.state()) == 21) {
					return true;
				}
			}
		}
		for (Entity p : ace.getPassengers()) {
			if (p instanceof AbstractContraptionEntity nested && aceHasLauncher(nested, walked)) {
				return true;
			}
		}
		return false;
	}

	private static void walkAce(@Nullable AbstractContraptionEntity ace, List<LaserPodRackScan.Slot> out,
			Set<Integer> walked) {
		if (ace == null || !ace.isAlive() || out == null || !walked.add(ace.getId())) {
			return;
		}
		Contraption c = ace.getContraption();
		boolean dedicated = c instanceof MountedAntiairLauncherContraption
				|| c instanceof MountedFlameLauncherContraption
				|| c instanceof MountedFarRocketContraption
				|| c instanceof MountedOrdinanceContraption;
		if (!dedicated && c != null && c.getBlocks() != null && !c.getBlocks().isEmpty() && c.anchor != null) {
			for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
				StructureBlockInfo info = e.getValue();
				if (info == null || info.state() == null) {
					continue;
				}
				BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
				BlockPos original = c.anchor.offset(local);
				BlockEntity be = c.presentBlockEntities.get(local);
				LaserPodRackScan.Slot slot = LaserPodRackScan.classify(info.state(), original, be);
				if (slot == null) {
					continue;
				}
				out.add(new LaserPodRackScan.Slot(original.immutable(), slot.loaded(), slot.count(), slot.kind()));
			}
		}
		for (Entity p : ace.getPassengers()) {
			if (p instanceof AbstractContraptionEntity nested) {
				walkAce(nested, out, walked);
			}
		}
	}
}
