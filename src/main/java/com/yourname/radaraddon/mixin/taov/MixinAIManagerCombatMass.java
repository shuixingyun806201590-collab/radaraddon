package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovAISpawningUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 导弹/炸弹打 AI 时，HP 与沉没用「VS 质量 − 等效扣减」，不改 {@code updateBuoyancyFactor}。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = AIManagerBlockEntity.class, remap = false)
public abstract class MixinAIManagerCombatMass {

	@Shadow
	protected double initialMass;

	@Shadow
	public abstract double massDeadline();

	@Unique
	private boolean radar$massRedirected;
	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$hasDebit;
	@Unique
	private static Method radar$belowDeadline;
	@Unique
	private static Method radar$effectiveMass;
	@Unique
	private static Method radar$suppressExplode;
	@Unique
	private static Method radar$noteHpSpan;

	@Redirect(
			method = "discardOnCondition",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/taov/blocks/ai_manager/AIManagerBlockEntity;mass()D",
					remap = false
			),
			remap = false,
			require = 0
	)
	private double radar$effectiveMassSelf(AIManagerBlockEntity self) {
		return radar$wrapMass(self);
	}

	@Redirect(
			method = "discardOnCondition",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/controlcraft/content/blocks/OnShipBlockEntity;mass()D",
					remap = false
			),
			remap = false,
			require = 0
	)
	private double radar$effectiveMassParent(AIManagerBlockEntity self) {
		return radar$wrapMass(self);
	}

	@Redirect(
			method = "scheduleDiscardEvaluation",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/taov/blocks/ai_manager/AIManagerBlockEntity;mass()D",
					remap = false
			),
			remap = false,
			require = 0
	)
	private double radar$hpMassSelf(AIManagerBlockEntity self) {
		return radar$wrapMass(self);
	}

	@Redirect(
			method = "scheduleDiscardEvaluation",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/controlcraft/content/blocks/OnShipBlockEntity;mass()D",
					remap = false
			),
			remap = false,
			require = 0
	)
	private double radar$hpMassParent(AIManagerBlockEntity self) {
		return radar$wrapMass(self);
	}

	@Inject(method = "scheduleCrash", at = @At("HEAD"), remap = false, require = 0)
	private void radar$probeScheduleCrash(CallbackInfo ci) {
		// #region agent log
		try {
			AIManagerBlockEntity self = (AIManagerBlockEntity) (Object) this;
			long id = self.getShipOrGroundID();
			double vs = radar$inertiaMass(self);
			Class<?> probe = Class.forName("com.yourname.radaraddon.debug.SessionCrashProbe", true, radar$cl());
			probe.getMethod("emit", String.class, String.class, String.class, String.class)
					.invoke(null, "E", "AIManagerBlockEntity.scheduleCrash", "schedule-crash",
							"{\"id\":" + id + ",\"vsMass\":" + vs + ",\"initial\":" + this.initialMass
									+ ",\"deadline\":" + this.massDeadline() + "}");
		} catch (Throwable ignored) {
		}
		// #endregion
	}

	@Inject(method = "discardOnCondition", at = @At("HEAD"), remap = false)
	private void radar$beginMassRedirect(CallbackInfo ci) {
		this.radar$massRedirected = false;
	}

	@Inject(method = "discardOnCondition", at = @At("RETURN"), remap = false)
	private void radar$forceSinkIfNeeded(CallbackInfo ci) {
		try {
			if (this.radar$massRedirected) return;
			AIManagerBlockEntity self = (AIManagerBlockEntity) (Object) this;
			if (self.isRemoved()) return;
			long id = self.getShipOrGroundID();
			radar$resolve();
			if (radar$hasDebit == null || !Boolean.TRUE.equals(radar$hasDebit.invoke(null, id))) return;
			if (radar$belowDeadline == null
					|| !Boolean.TRUE.equals(radar$belowDeadline.invoke(null, id, radar$inertiaMass(self), this.initialMass, this.massDeadline()))) {
				return;
			}
			self.sendDestructionMessage(AIDestroyType.NO_MASS);
			try {
				var crash = self.getClass().getDeclaredMethod("scheduleCrash");
				crash.setAccessible(true);
				crash.invoke(self);
				// #region agent log
				try {
					Class<?> probe = Class.forName("com.yourname.radaraddon.debug.SessionCrashProbe", true, radar$cl());
					probe.getMethod("emit", String.class, String.class, String.class, String.class)
							.invoke(null, "E", "MixinAIManagerCombatMass.forceSink", "debit-schedule-crash",
									"{\"id\":" + id + "}");
				} catch (Throwable ignoredLog) {
				}
				// #endregion
			} catch (Throwable ignored2) {}
		} catch (Throwable ignored) {
		} finally {
			this.radar$massRedirected = false;
		}
	}

	@Inject(method = "scheduleDiscardEvaluation", at = @At("RETURN"), remap = false)
	private void radar$rewriteHpRemain(CallbackInfo ci) {
		radar$pushEffectiveHp();
	}

	@Inject(method = "tickAI", at = @At("RETURN"), remap = false)
	private void radar$tickHpRemain(CallbackInfo ci) {
		try {
			var level = ((AIManagerBlockEntity) (Object) this).getLevel();
			if (level != null && (level.getGameTime() & 3L) != 0L) return;
		} catch (Throwable ignored) {
		}
		radar$noteSpan();
		radar$pushEffectiveHp();
	}

	/** 把 TAOV 血条总量报给 AiCombatMass：武器按血条百分比扣（不管 TAOV 加了多少虚拟血量）。 */
	@Unique
	private void radar$noteSpan() {
		try {
			radar$resolve();
			if (radar$noteHpSpan == null) return;
			AIManagerBlockEntity self = (AIManagerBlockEntity) (Object) this;
			double initial = this.initialMass;
			radar$noteHpSpan.invoke(null, self.getShipOrGroundID(), initial - this.massDeadline() * initial);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private double radar$wrapMass(AIManagerBlockEntity self) {
		this.radar$massRedirected = true;
		try {
			radar$resolve();
			double vs = radar$inertiaMass(self);
			if (radar$effectiveMass != null) {
				Object raw = radar$effectiveMass.invoke(null, self.getShipOrGroundID(), vs);
				if (raw instanceof Number n) return n.doubleValue();
			}
			return vs;
		} catch (Throwable ignored) {
		}
		return radar$inertiaMass(self);
	}

	@Unique
	private double radar$inertiaMass(AIManagerBlockEntity self) {
		try {
			var ship = self.getLoadedServerShip();
			if (ship != null) {
				return ship.getInertiaData().getMass();
			}
		} catch (Throwable ignored) {
		}
		try {
			return self.readSelf().mass();
		} catch (Throwable ignored) {
			return 1.0;
		}
	}

	@Unique
	private void radar$pushEffectiveHp() {
		AIManagerBlockEntity self = (AIManagerBlockEntity) (Object) this;
		try {
			long id = self.getShipOrGroundID();
			radar$resolve();
			if (radar$hasDebit == null || !Boolean.TRUE.equals(radar$hasDebit.invoke(null, id))) return;
			double vs = radar$inertiaMass(self);
			double eff = vs;
			if (radar$effectiveMass != null) {
				Object raw = radar$effectiveMass.invoke(null, id, vs);
				if (raw instanceof Number n) eff = n.doubleValue();
			}
			double initial = this.initialMass;
			double deadline = this.massDeadline() * initial;
			if (initial - deadline <= 1.0e-6) return;
			double hp = (eff - deadline) / (initial - deadline);
			if (hp < 0.0) hp = 0.0;
			if (hp > 1.0) hp = 1.0;
			self.hpLeft = hp;
			final double remain = hp;
			self.aiNetwork().ifPresent(network -> {
				AIVehicleBlackboard data = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
				if (data != null) data.hpRemain = remain;
			});
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "selfExplode", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radar$skipNukeCrashExplode(CallbackInfo ci) {
		try {
			radar$resolve();
			if (radar$suppressExplode != null && Boolean.TRUE.equals(radar$suppressExplode.invoke(null))) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) return;
		radar$resolved = true;
		try {
			Class<?> mass = Class.forName("com.yourname.radaraddon.munitions.AiCombatMass", true, radar$cl());
			radar$hasDebit = mass.getMethod("hasDebit", long.class);
			radar$belowDeadline = mass.getMethod("belowDeadline", long.class, double.class, double.class, double.class);
			radar$effectiveMass = mass.getMethod("effectiveMass", long.class, double.class);
			radar$suppressExplode = mass.getMethod("suppressCrashExplode");
			radar$noteHpSpan = mass.getMethod("noteHpSpan", long.class, double.class);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return Thread.currentThread().getContextClassLoader();
	}
}
