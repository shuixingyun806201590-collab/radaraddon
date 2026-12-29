package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.LaserPodRackScan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 挂架冷发射：炸弹看引信安全时间，导弹看点火延迟。无 BE 时写入 SavedData。
 * 禁止引用 {@code LaserPodRackScan.Slot}（内部 record，Forge ModuleClassLoader 会 CNF）。
 */
public final class RackTune {

	private RackTune() {}

	public static boolean isBombKind(byte kind) {
		kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
		return LaserPodRackScan.isBombKind(kind) || kind == 5 || kind == 28 || kind == 29;
	}

	/** 轻型/中型火箭巢（不含远程火箭挂架）。 */
	public static boolean isPodRocketKind(byte kind) {
		int k = kind & 0xFF;
		return k == 31 || k == 32;
	}

	public static boolean isPodRocketBlock(BlockState state) {
		return state != null && isPodRocketKind(LaserPodRackScan.kindOf(state));
	}

	/** FOX-2 近距红外挂架（含换装弹）。 */
	public static boolean isIrCloseKind(byte kind) {
		return com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(kind);
	}

	public static boolean isIrCloseBlock(BlockState state) {
		if (state != null && state.getBlock() instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack) {
            for (int i = 1; i <= rack.capacity(); i++) if (isIrCloseKind(rack.round(state, i).kind)) return true;
        }
        return state != null && isIrCloseKind(LaserPodRackScan.kindOf(state));
	}

	/** 空手可开 GUI：已挂载，或空的炸弹复合挂架 / 火箭巢。 */
	public static boolean canTuneEmptyHand(BlockState state) {
		byte k = LaserPodRackScan.kindOf(state);
		if (k < 0 || k == 21) {
			return false;
		}
		if (isPodRocketKind(k) || isIrCloseKind(k)) {
			return true;
		}
		if (LaserPodRackScan.slotLoaded(state)) {
			return true;
		}
		return k == 29;
	}

	public static boolean isBombBlock(BlockState state) {
		byte k = LaserPodRackScan.kindOf(state);
		return k >= 0 && isBombKind(k);
	}

	public static boolean isMineBlock(BlockState state) {
		return LaserPodRackScan.isAirMineKind(LaserPodRackScan.kindOf(state));
	}

	public static AamRackSettings.Data read(LevelAccessor world, BlockPos pos) {
		AamRackSettings.Data fromBe = AamRackSettings.readFromBlock(world, pos);
		if (world instanceof ServerLevel sl) {
			AamRackSettings.Data stored = RackTuneStorage.get(sl).get(pos);
			if (stored != null) {
				return stored;
			}
		}
		return fromBe;
	}

	/** 火箭巢：从未调过时用 0.4s，不要落到炸弹默认 2.0s。 */
	public static AamRackSettings.Data readRocket(LevelAccessor world, BlockPos pos) {
		if (world instanceof ServerLevel sl) {
			AamRackSettings.Data stored = RackTuneStorage.get(sl).get(pos);
			if (stored != null) {
				return stored;
			}
		}
		if (world != null && pos != null) {
			BlockEntity be = world.getBlockEntity(pos);
			if (be != null) {
				var pd = be.getPersistentData();
				if (pd.contains(AamRackSettings.TAG)) {
					var t = pd.getCompound(AamRackSettings.TAG);
					if (t.contains(AamRackSettings.KEY_FUSE)) {
						return AamRackSettings.readTagPublic(t);
					}
				}
			}
		}
		return AamRackSettings.rocketDefaults();
	}

	public static void write(LevelAccessor world, BlockPos pos, AamRackSettings.Data data) {
		if (world == null || pos == null || data == null) {
			return;
		}
		AamRackSettings.Data s = data.sanitized();
		BlockState state = world.getBlockState(pos);
		if (state.getBlock() instanceof com.yourname.radaraddon.minefield.MineDispenserRackBlock) {
			world.setBlock(pos, com.yourname.radaraddon.minefield.MineDispenserRackBlock.withAgl(state, s.scatterAgl()), 3);
		}
		BlockEntity be = world.getBlockEntity(pos);
		if (be != null) {
			AamRackSettings.writeToBlock(be, s);
		}
		if (be instanceof com.yourname.radaraddon.minefield.MineDispenserRackBlockEntity mineBe) {
			mineBe.setScatterAgl(s.scatterAgl());
		}
		if (world instanceof ServerLevel sl) {
			RackTuneStorage.get(sl).put(pos, s);
		}
	}

	public static String title(boolean bomb) {
		return title(bomb, false);
	}

	public static String title(boolean bomb, boolean rocket) {
		return title(bomb, rocket, false);
	}

	public static String title(boolean bomb, boolean rocket, boolean ir) {
		if (ir) {
			return "红外挂架 · 缩圈";
		}
		if (rocket) {
			return "火箭巢 · 引信";
		}
		return bomb ? "炸弹挂架 · 冷发射" : "空空挂架 · 冷发射";
	}
}
