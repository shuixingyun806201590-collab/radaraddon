package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

/**
 * 僚机电量：CCA 模块化蓄电池 + 尾桨/推进器。顶层类，禁止塞进 Entity。
 */
public final class WingmanPower {

	public static final int FLAG_BATT = 1;
	public static final int FLAG_DRIVE = 2;
	public static final int FLAG_LIVE = 4;

	private static final ResourceLocation ACCUM = new ResourceLocation("createaddition", "modular_accumulator");
	private static final ResourceLocation TAIL = new ResourceLocation("radaraddon", "tail_rotor");
	private static final ResourceLocation THRUSTER = new ResourceLocation("createpropulsion", "thruster");
	private static final ResourceLocation THRUSTER_CREATIVE = new ResourceLocation("createpropulsion", "creative_thruster");

	private WingmanPower() {}

	@Nullable
	public static String preflight(Level level, List<BlockPos> blocks) {
		if (level == null || blocks == null || blocks.isEmpty()) return "机体为空";
		boolean batt = false;
		boolean drive = false;
		int energy = 0;
		boolean energyKnown = false;
		for (BlockPos p : blocks) {
			if (p == null) continue;
			BlockState st = level.getBlockState(p);
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
			if (isAccum(id)) {
				batt = true;
				BlockEntity be = ExistingBlockEntities.get(level, p);
				int fe = readEnergy(be, null);
				if (fe >= 0) {
					energyKnown = true;
					energy += fe;
				}
			}
			if (isDrive(id)) drive = true;
		}
		if (!batt) return "需要 createaddition 模块化蓄电池";
		if (!drive) return "需要尾桨或 createpropulsion 推进器";
		if (energyKnown && energy <= 0) return "蓄电池没电";
		return null;
	}

	public static void capture(LoyalWingmanEntity wm) {
		if (wm == null || wm.getContraption() == null) return;
		int stored = 0;
		int cap = 0;
		boolean any = false;
		var present = wm.getContraption().presentBlockEntities;
		var blocks = wm.getContraption().getBlocks();
		if (present != null) {
			for (Map.Entry<BlockPos, BlockEntity> e : present.entrySet()) {
				BlockEntity be = e.getValue();
				if (be == null) continue;
				CompoundTag nbt = infoNbt(blocks, e.getKey());
				int fe = readEnergy(be, nbt);
				int mx = readCapacity(be, nbt);
				if (fe >= 0 || mx > 0 || isAccumBe(be)) {
					any = true;
					if (fe > 0) stored += fe;
					if (mx > 0) cap += mx;
				}
			}
		}
		if (blocks != null) {
			for (Map.Entry<BlockPos, StructureBlockInfo> e : blocks.entrySet()) {
				StructureBlockInfo info = e.getValue();
				if (info == null || info.state() == null) continue;
				if (!isAccum(BuiltInRegistries.BLOCK.getKey(info.state().getBlock()))) continue;
				any = true;
				if (present != null && present.containsKey(e.getKey())) continue;
				int fe = nbtEnergy(info.nbt());
				int mx = nbtCapacity(info.nbt());
				if (fe > 0) stored += fe;
				if (mx > 0) cap += mx;
			}
		}
		if (cap <= 0 && stored > 0) cap = stored;
		wm.powerStored = Math.max(0, stored);
		wm.powerCap = Math.max(0, cap);
		wm.powerCaptured = any || stored > 0 || cap > 0;
	}

	public static void tick(LoyalWingmanEntity wm) {
		if (wm == null || wm.getContraption() == null) return;
		boolean batt = false;
		boolean drive = false;
		var present = wm.getContraption().presentBlockEntities;
		var blocks = wm.getContraption().getBlocks();
		if (blocks != null) {
			for (StructureBlockInfo info : blocks.values()) {
				if (info == null || info.state() == null) continue;
				ResourceLocation id = BuiltInRegistries.BLOCK.getKey(info.state().getBlock());
				if (isAccum(id)) batt = true;
				if (isDrive(id)) drive = true;
			}
		}
		if (present != null) {
			for (BlockEntity be : present.values()) {
				if (be == null) continue;
				if (isAccumBe(be)) batt = true;
				ResourceLocation id = BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock());
				if (isDrive(id) || (be instanceof HeliRotorBlockEntity rotor && rotor.kind().isTail())) {
					drive = true;
				}
			}
		}
		if (!wm.level().isClientSide && !wm.powerCaptured) {
			capture(wm);
		}
		if (!wm.level().isClientSide && batt && wm.powerCaptured
				&& !wm.isCrashing() && wm.landLerp <= 0) {
			int demand = drainFe(wm);
			wm.powerStored = Math.max(0, wm.powerStored - demand);
			writeEnergy(wm, wm.powerStored);
		}
		boolean live = drive && batt && (!wm.powerCaptured || wm.powerStored > 0 || wm.powerCap <= 0);
		if (!wm.level().isClientSide && wm.powerCaptured && wm.powerCap > 0 && wm.powerStored <= 0) {
			live = false;
		}
		int pct;
		if (wm.powerCap > 0) {
			pct = (int) Math.round(100.0 * wm.powerStored / (double) wm.powerCap);
		} else if (!wm.level().isClientSide && wm.powerCaptured) {
			pct = wm.powerStored > 0 ? 100 : 0;
		} else {
			pct = wm.lastEnergyPct;
		}
		if (pct > 100) pct = 100;
		if (pct < 0) pct = 0;
		int flags = 0;
		if (batt) flags |= FLAG_BATT;
		if (drive) flags |= FLAG_DRIVE;
		if (live) flags |= FLAG_LIVE;
		wm.lastEnergyPct = pct;
		wm.lastPowerFlags = flags;
		if (!wm.level().isClientSide && wm.tickCount > 40 && wm.crashTicks <= 0
				&& wm.landLerp <= 0 && wm.launchTicks <= 0) {
			if (!drive) {
				wm.beginCrash("无动力源");
			} else if (!batt) {
				wm.beginCrash("无蓄电池");
			} else if (!live) {
				wm.beginCrash("电量耗尽");
			} else if (pct <= 12 && !wm.powerLowTold) {
				wm.powerLowTold = true;
				wm.tellCrew("§e电量低 " + pct + "%");
			}
		}
		float spin = live ? 1.0f : 0f;
		if (wm.isCrashing()) spin = 0.35f;
		driveVisuals(wm, present, blocks, spin);
	}

	public static boolean canFly(LoyalWingmanEntity wm) {
		return wm != null && (wm.lastPowerFlags & FLAG_LIVE) != 0;
	}

	private static int drainFe(LoyalWingmanEntity wm) {
		int cap = Math.max(0, wm.powerCap);
		int demand = cap > 0 ? Math.max(120, cap / 8000) : 200;
		if (wm.getDeltaMovement().horizontalDistance() > 0.03) {
			demand = (int) (demand * 1.8);
		}
		if (wm.podProfile() == WingmanPodProfile.STRIKE) {
			demand = (int) (demand * 1.4);
		}
		if (anyLasing(wm.getContraption().presentBlockEntities)) {
			demand += demand / 4;
		}
		return Math.max(40, demand);
	}

	private static boolean anyLasing(@Nullable Map<BlockPos, BlockEntity> present) {
		if (present == null) return false;
		for (BlockEntity be : present.values()) {
			if (be instanceof com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity pod
					&& pod.isLasing()) {
				return true;
			}
		}
		return false;
	}

	private static void driveVisuals(LoyalWingmanEntity wm,
			@Nullable Map<BlockPos, BlockEntity> present,
			@Nullable Map<BlockPos, StructureBlockInfo> blocks, float spin) {
		if (present != null) {
			for (Map.Entry<BlockPos, BlockEntity> e : present.entrySet()) {
				BlockEntity be = e.getValue();
				if (be instanceof HeliRotorBlockEntity rotor && rotor.kind().isTail()) {
					rotor.setWingmanSpin(spin);
					rotor.tickWingmanVisual();
				}
			}
		}
		if (!wm.level().isClientSide || spin <= 0.2f) return;
		boolean anyThruster = false;
		if (present != null) {
			for (Map.Entry<BlockPos, BlockEntity> e : present.entrySet()) {
				BlockEntity be = e.getValue();
				if (!isThrusterBe(be)) continue;
				anyThruster = true;
				BlockState st = be.getBlockState();
				if ((st == null || st.isAir()) && blocks != null) {
					StructureBlockInfo info = blocks.get(e.getKey());
					if (info != null) st = info.state();
				}
				WingmanThrusterFx.pulse(wm, e.getKey(), be, st);
			}
		}
		if (anyThruster || blocks == null) return;
		for (Map.Entry<BlockPos, StructureBlockInfo> e : blocks.entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) continue;
			if (!isThrusterId(BuiltInRegistries.BLOCK.getKey(info.state().getBlock()))) continue;
			WingmanThrusterFx.pulse(wm, e.getKey(), null, info.state());
		}
	}

	private static void writeEnergy(LoyalWingmanEntity wm, int stored) {
		var present = wm.getContraption().presentBlockEntities;
		var blocks = wm.getContraption().getBlocks();
		if (present == null) return;
		int left = Math.max(0, stored);
		boolean first = true;
		for (Map.Entry<BlockPos, BlockEntity> e : present.entrySet()) {
			BlockEntity be = e.getValue();
			if (be == null || !isAccumBe(be)) continue;
			int cap = Math.max(0, readCapacity(be, infoNbt(blocks, e.getKey())));
			int put;
			if (first) {
				put = cap > 0 ? Math.min(left, cap) : left;
				first = false;
			} else {
				put = 0;
			}
			left -= put;
			setEnergy(be, put);
			CompoundTag nbt = infoNbt(blocks, e.getKey());
			if (nbt == null && blocks != null) {
				StructureBlockInfo info = blocks.get(e.getKey());
				if (info != null && info.nbt() != null) nbt = info.nbt();
			}
			putEnergyNbt(nbt, put, cap);
		}
	}

	private static int readEnergy(@Nullable BlockEntity be, @Nullable CompoundTag nbt) {
		IEnergyStorage es = energyStorage(be);
		if (es != null) {
			int v = es.getEnergyStored();
			if (v > 0) return v;
		}
		int fromNbt = nbtEnergy(nbt);
		if (fromNbt >= 0) return fromNbt;
		if (be != null) {
			try {
				return nbtEnergy(be.saveWithoutMetadata());
			} catch (Throwable ignored) {}
		}
		return es != null ? Math.max(0, es.getEnergyStored()) : -1;
	}

	private static int readCapacity(@Nullable BlockEntity be, @Nullable CompoundTag nbt) {
		IEnergyStorage es = energyStorage(be);
		if (es != null) {
			int mx = es.getMaxEnergyStored();
			if (mx > 0) return mx;
		}
		int fromNbt = nbtCapacity(nbt);
		if (fromNbt > 0) return fromNbt;
		return 0;
	}

	@Nullable
	private static IEnergyStorage energyStorage(@Nullable BlockEntity be) {
		if (be == null) return null;
		try {
			Method m = be.getClass().getMethod("getEnergy");
			Object o = m.invoke(be);
			if (o instanceof IEnergyStorage es) return es;
		} catch (Throwable ignored) {}
		try {
			IEnergyStorage es = be.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
			if (es != null) return es;
			return be.getCapability(ForgeCapabilities.ENERGY).orElse(null);
		} catch (Throwable t) {
			return null;
		}
	}

	private static void setEnergy(@Nullable BlockEntity be, int energy) {
		if (be == null) return;
		IEnergyStorage es = energyStorage(be);
		if (es == null) return;
		energy = Math.max(0, energy);
		try {
			Method set = es.getClass().getMethod("setEnergy", int.class);
			set.invoke(es, energy);
			return;
		} catch (Throwable ignored) {}
		try {
			Method consume = es.getClass().getMethod("internalConsumeEnergy", int.class);
			int have = Math.max(0, es.getEnergyStored());
			if (have > energy) consume.invoke(es, have - energy);
			else if (have < energy) {
				Method prod = es.getClass().getMethod("internalProduceEnergy", int.class);
				prod.invoke(es, energy - have);
			}
		} catch (Throwable ignored) {}
	}

	private static int nbtEnergy(@Nullable CompoundTag nbt) {
		if (nbt == null) return -1;
		if (nbt.contains("EnergyContent", Tag.TAG_COMPOUND)) {
			CompoundTag inner = nbt.getCompound("EnergyContent");
			if (inner.contains("energy")) return Math.max(0, inner.getInt("energy"));
			if (inner.contains("Energy")) return Math.max(0, inner.getInt("Energy"));
		}
		if (nbt.contains("energy")) return Math.max(0, nbt.getInt("energy"));
		if (nbt.contains("Energy")) return Math.max(0, nbt.getInt("Energy"));
		return -1;
	}

	private static int nbtCapacity(@Nullable CompoundTag nbt) {
		if (nbt == null) return 0;
		if (nbt.contains("EnergyCapacity")) return Math.max(0, nbt.getInt("EnergyCapacity"));
		if (nbt.contains("EnergyContent", Tag.TAG_COMPOUND)) {
			CompoundTag inner = nbt.getCompound("EnergyContent");
			if (inner.contains("capacity")) return Math.max(0, inner.getInt("capacity"));
		}
		return 0;
	}

	private static void putEnergyNbt(@Nullable CompoundTag nbt, int energy, int cap) {
		if (nbt == null) return;
		CompoundTag inner = nbt.contains("EnergyContent", Tag.TAG_COMPOUND)
				? nbt.getCompound("EnergyContent")
				: new CompoundTag();
		inner.putInt("energy", Math.max(0, energy));
		nbt.put("EnergyContent", inner);
		if (cap > 0) nbt.putInt("EnergyCapacity", cap);
	}

	@Nullable
	private static CompoundTag infoNbt(@Nullable Map<BlockPos, StructureBlockInfo> blocks, BlockPos local) {
		if (blocks == null || local == null) return null;
		StructureBlockInfo info = blocks.get(local);
		return info == null ? null : info.nbt();
	}

	private static boolean isAccumBe(@Nullable BlockEntity be) {
		if (be == null) return false;
		if (isAccum(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()))) return true;
		String n = be.getClass().getName();
		return n.contains("ModularAccumulator");
	}

	private static boolean isAccum(@Nullable ResourceLocation id) {
		if (id == null) return false;
		if (ACCUM.equals(id)) return true;
		return "createaddition".equals(id.getNamespace()) && id.getPath().contains("modular_accumulator");
	}

	private static boolean isDrive(@Nullable ResourceLocation id) {
		if (id == null) return false;
		return TAIL.equals(id) || isThrusterId(id);
	}

	private static boolean isThrusterId(@Nullable ResourceLocation id) {
		if (id == null) return false;
		if (THRUSTER.equals(id) || THRUSTER_CREATIVE.equals(id)) return true;
		return "createpropulsion".equals(id.getNamespace()) && id.getPath().contains("thruster");
	}

	private static boolean isThrusterBe(@Nullable BlockEntity be) {
		if (be == null) return false;
		if (isThrusterId(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()))) return true;
		return be.getClass().getName().contains("ThrusterBlockEntity");
	}
}
