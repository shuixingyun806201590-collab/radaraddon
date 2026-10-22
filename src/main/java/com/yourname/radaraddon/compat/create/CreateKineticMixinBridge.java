package com.yourname.radaraddon.compat.create;

import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collection;

/**
 * Create mixin 织进 KineticBlockEntity / KineticNetwork / RotationPropagator 后
 * 禁止硬引用本包（Create 的 ModuleClassLoader 会 CNF）。入口只给反射调用。
 */
public final class CreateKineticMixinBridge {

	private CreateKineticMixinBridge() {}

	/** Axiom 给 Create #8700 的官方附属写法：坐标变了才 {@code wasMoved}。 */
	public static final String KINETIC_POS = "KineticPos";

	/**
	 * Create 官方贴蓝图：{@code warnOfMovement()} 后 {@code read()} 见 {@code wasMoved}
	 * 就跳过 {@code Network}/{@code Source}/{@code Speed}。Axiom #8700 给附属的补法是
	 * 存 {@code KineticPos}，坐标变了再 {@code wasMoved}，不要清全服虚空桶、也不要每次读盘剥网。
	 */
	public static void stripStaleNetwork(Object ke, CompoundTag tag, boolean clientPacket) {
		if (clientPacket || tag == null || !(ke instanceof KineticBlockEntity self)) {
			return;
		}
		if (CreateKineticLocal.shouldPreserveKineticIdentity(self)) {
			return;
		}
		if (CreateKineticRedeploy.isSchematicPaste()) {
			self.warnOfMovement();
			return;
		}
		if (!tag.contains(KINETIC_POS)) {
			return;
		}
		if (tag.getLong(KINETIC_POS) != self.getBlockPos().asLong()) {
			self.warnOfMovement();
		}
	}

	public static void writeKineticPos(Object ke, CompoundTag tag, boolean clientPacket) {
		if (clientPacket || tag == null || !(ke instanceof KineticBlockEntity self)) {
			return;
		}
		tag.putLong(KINETIC_POS, self.getBlockPos().asLong());
	}

	public static void forgetSavedShipNetwork(Object ke) {
		if (ke instanceof KineticBlockEntity self) {
			CreateKineticRedeploy.forgetSavedShipNetwork(self);
		}
	}

	public static void scrubUnloadedVoidTick(Object ke) {
		if (!(ke instanceof KineticBlockEntity self)) {
			return;
		}
		Level level = self.getLevel();
		if (level == null || level.isClientSide || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (!CreateKineticLocal.isOnShip(self)) {
			return;
		}
		if ((level.getGameTime() & 31L) != 0L) {
			return;
		}
		if (!self.hasNetwork()) {
			return;
		}
		if (CreateKineticLocal.isVirtualCannonMount(self)) {
			return;
		}
		CreateUnloadedStressFix.periodic(self.getOrCreateNetwork(), level.getGameTime());
	}

	static final int GHOST_PERIOD = 8;

	public static void clearIsolatedGhost(Object ke) {
		if (!(ke instanceof KineticBlockEntity self)) {
			return;
		}
		// A stale source is cut within GHOST_PERIOD ticks instead of every tick (0.8% of the server thread with many
		// kinetic blocks on ships, spark 10-21); staggered by position so the checks spread over the period.
		Level at = self.getLevel();
		if (at != null && Math.floorMod(at.getGameTime() + self.getBlockPos().hashCode(), GHOST_PERIOD) != 0) {
			return;
		}
		if (!CreateKineticLocal.isOnShip(self)) {
			return;
		}
		if (self.getTheoreticalSpeed() == 0.0F) {
			return;
		}
		if (self.isSource()) {
			return;
		}
		Level level = self.getLevel();
		if (level == null || level.isClientSide) {
			return;
		}
		if (CreateKineticLocal.isVirtualCannonMount(self)) {
			return;
		}
		if (self instanceof MechanicalBearingBlockEntity bearing && bearing.isRunning()) {
			return;
		}
		if (self.hasSource() && self.source != null) {
			if (!CreateKineticLocal.sourceOnSameShip(self)) {
				self.removeSource();
				self.detachKinetics();
				self.sendData();
				return;
			}
			if (!level.isLoaded(self.source)) {
				return;
			}
			BlockEntity be = CreateKineticLocal.existingBlockEntity(level, self.source);
			if (be instanceof KineticBlockEntity sourceKe
					&& CreateKineticLocal.physicallyLinked(sourceKe, self)) {
				return;
			}
			self.removeSource();
			self.detachKinetics();
			self.sendData();
			return;
		}
		if (self.hasSource()) {
			return;
		}
		self.removeSource();
		self.detachKinetics();
		self.sendData();
	}

	public static float filterRotationSpeedModifier(Object fromObj, Object toObj, float value) {
		if (value == 0.0F
				|| !(fromObj instanceof KineticBlockEntity from)
				|| !(toObj instanceof KineticBlockEntity to)) {
			return value;
		}
		if (!CreateKineticLocal.isOnShip(from) && !CreateKineticLocal.isOnShip(to)) {
			return value;
		}
		if (CreateKineticLocal.allowLongRangeModifier(from, to)) {
			return value;
		}
		return 0.0F;
	}

	public static boolean isOnShip(Object ke) {
		return ke instanceof KineticBlockEntity self && CreateKineticLocal.isOnShip(self);
	}

	public static boolean splitIfWifiMerged(Object members) {
		if (!(members instanceof Collection<?> c)) {
			return false;
		}
		@SuppressWarnings("unchecked")
		Collection<KineticBlockEntity> kes = (Collection<KineticBlockEntity>) c;
		return CreateKineticRedeploy.splitIfWifiMerged(kes);
	}

	public static void scrubNetwork(Object network, long gameTime) {
		if (network instanceof KineticNetwork kn) {
			CreateUnloadedStressFix.periodic(kn, gameTime);
		}
	}

	/** 船上/贴蓝图后按邻格重数蒸汽机，避免 NBT 里 Engines 虚高导致必须把锅炉拉满才有 SU。 */
	public static void refreshShipBoiler(Object be) {
		CreateKineticRedeploy.refreshBoilerIfController(be);
	}
}
