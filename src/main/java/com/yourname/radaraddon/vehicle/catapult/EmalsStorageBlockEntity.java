package com.yourname.radaraddon.vehicle.catapult;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 储能飞轮方块实体（EM-1 P2，新 ID {@code radaraddon:emals_storage}）。顶层类，继承 Create {@link KineticBlockEntity}。
 * <p>
 * 充能功率 = 应力（充能档 SU/RPM × |转速|）× {@link CatapultTuning#WATTS_PER_SU}；充满后只剩轴承摩擦的小应力。
 * 能量 E ≤ {@link CatapultTuning#STORE_J}；转子画面转速 ∝ √(E/E满)（飞轮 E ∝ ω²）。
 * 新 NBT 键：{@code EmalsEnergy}（J）、{@code EmalsCharge}（充能档下标）。
 */
public class EmalsStorageBlockEntity extends KineticBlockEntity {
	/** 充能档：应力 SU/RPM。256 RPM × 8 = 2048 SU ≈ 0.5 MW，充满约 4 分钟；× 32 ≈ 2 MW，约 1 分钟。 */
	public static final float[] CHARGE_LEVELS = {2f, 4f, 8f, 16f, 32f};
	private static final int DEFAULT_CHARGE = 2;
	/** 充满后的待机应力（轴承 / 风阻）。 */
	private static final float IDLE_STRESS = 0.25f;
	private static final double TICK = 0.05;
	private static final int SYNC_TICKS = 10;
	/** 画面转子满能量时每秒转几圈（真飞轮 6400 rpm 画不出来，按 √E 缩放成看得清的速度）。 */
	private static final double VIS_RPS_FULL = 3.0;

	private double energy;
	private int charge = DEFAULT_CHARGE;
	private float stress = CHARGE_LEVELS[DEFAULT_CHARGE];
	private double sentEnergy = -1;
	private int syncCooldown;
	// 客户端转子
	private double rotor, prevRotor;

	public EmalsStorageBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.EMALS_STORAGE_BE.get(), pos, state);
	}

	public double energy() { return energy; }

	public double fraction() { return CatapultTuning.clamp(energy / CatapultTuning.STORE_J, 0, 1); }

	/** 充能功率 W（当前转速、没过载才有）。 */
	public double chargePower() {
		if (energy >= CatapultTuning.STORE_J || isOverStressed()) return 0.0;
		return CHARGE_LEVELS[charge] * Math.abs(getSpeed()) * CatapultTuning.WATTS_PER_SU;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			prevRotor = rotor;
			rotor += Math.sqrt(fraction()) * VIS_RPS_FULL * 2 * Math.PI * TICK;
			if (rotor > 1e4) {
				rotor %= 2 * Math.PI;
				prevRotor = rotor;
			}
			return;
		}
		double p = chargePower();
		if (p > 0) {
			energy = Math.min(CatapultTuning.STORE_J, energy + p * TICK);
			setChanged();
		}
		refreshStress();
		if (--syncCooldown <= 0 && Math.abs(energy - sentEnergy) > 0.002 * CatapultTuning.STORE_J) {
			syncCooldown = SYNC_TICKS;
			sentEnergy = energy;
			sendData();
		}
	}

	/** 充满 → 只剩待机应力；不满 → 充能档应力（变了才通知网络）。 */
	private void refreshStress() {
		float next = energy >= CatapultTuning.STORE_J * 0.999 ? IDLE_STRESS : CHARGE_LEVELS[charge];
		if (next == stress) return;
		stress = next;
		lastStressApplied = next;
		if (hasNetwork()) getOrCreateNetwork().updateStressFor(this, next);
	}

	@Override
	public float calculateStressApplied() {
		lastStressApplied = stress;
		return stress;
	}

	/** 弹射用电：最多取走 {@code joules}，返回实际取走的量（服务端）。 */
	public double drain(double joules) {
		double take = Math.max(0.0, Math.min(energy, joules));
		if (take <= 0) return 0.0;
		energy -= take;
		setChanged();
		sendData();
		sentEnergy = energy;
		return take;
	}

	/** 空手右键：循环充能档（服务端）。 */
	public void cycleCharge(Player player) {
		charge = (charge + 1) % CHARGE_LEVELS.length;
		stress = -1f;  // 下一 tick 按新档通知网络
		refreshStress();
		setChanged();
		sendData();
		player.displayClientMessage(Component.translatable("radaraddon.emals.charge_set",
				fmt(CHARGE_LEVELS[charge]), fmt(CHARGE_LEVELS[charge] * 256 * CatapultTuning.WATTS_PER_SU / 1e6)), true);
	}

	/** 渲染用：转子角 rad（插值）。 */
	public double renderRotor(float partial) { return prevRotor + (rotor - prevRotor) * partial; }

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		super.addToGoggleTooltip(tooltip, sneaking);
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.emals.goggle.energy",
				fmt(energy / 1e6), fmt(CatapultTuning.STORE_J / 1e6), fmt(Math.sqrt(fraction()) * CatapultTuning.STORE_FULL_RPM))));
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.emals.goggle.charge",
				fmt(CHARGE_LEVELS[charge]), fmt(chargePower() / 1e6))));
		return true;
	}

	private static String fmt(double v) {
		return String.format(Locale.ROOT, v >= 100 ? "%.0f" : "%.1f", v);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putDouble("EmalsEnergy", energy);
		tag.putInt("EmalsCharge", charge);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		double e = tag.getDouble("EmalsEnergy");
		energy = Double.isFinite(e) ? CatapultTuning.clamp(e, 0, CatapultTuning.STORE_J) : 0.0;
		charge = tag.contains("EmalsCharge") ? Math.max(0, Math.min(CHARGE_LEVELS.length - 1, tag.getInt("EmalsCharge"))) : DEFAULT_CHARGE;
		if (!clientPacket) stress = energy >= CatapultTuning.STORE_J * 0.999 ? IDLE_STRESS : CHARGE_LEVELS[charge];
	}
}
