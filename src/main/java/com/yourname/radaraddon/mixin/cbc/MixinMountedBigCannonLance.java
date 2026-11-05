package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * LANCE-1 光矛：只旁听、不取消 CBC 方法（不与 {@link MixinMountedBigCannonFire} 的 push/pop 配对冲突）。
 * <ul>
 * <li>tick RETURN → 状态机/光束/伤害；</li>
 * <li>onRedstoneUpdate HEAD → 开火面红石保持即按住扳机；</li>
 * <li>fireShot HEAD → AI/TAOV 等 tryFiringShot 当作按住 10 tick（光矛炮内无弹药，CBC 原 fireShot 空跑 return）。</li>
 * </ul>
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）：只反射 {@code cannon.lance.LanceCbcBridge}，解析失败 5 秒后重试。
 */
@Mixin(value = MountedBigCannonContraption.class, remap = false)
public abstract class MixinMountedBigCannonLance {

	@Unique
	private static volatile boolean radar$lanceResolved;
	@Unique
	private static volatile long radar$lanceRetryAt;
	@Unique
	private static volatile Method radar$lanceTick;
	@Unique
	private static volatile Method radar$lanceRedstone;
	@Unique
	private static volatile Method radar$lancePulse;

	@Inject(method = "tick", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$lanceTick(Level level, PitchOrientedContraptionEntity entity, CallbackInfo ci) {
		if (level == null || level.isClientSide) {
			return;
		}
		try {
			radar$lanceResolve();
			if (radar$lanceTick != null) {
				radar$lanceTick.invoke(null, this, level, entity);
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "onRedstoneUpdate", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$lanceRedstone(ServerLevel level, PitchOrientedContraptionEntity entity, boolean togglePower,
			int firePower, ControlPitchContraption controller, CallbackInfo ci) {
		try {
			radar$lanceResolve();
			if (radar$lanceRedstone != null) {
				radar$lanceRedstone.invoke(null, this, entity, firePower);
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "fireShot", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$lancePulse(ServerLevel level, PitchOrientedContraptionEntity entity, CallbackInfo ci) {
		try {
			radar$lanceResolve();
			if (radar$lancePulse != null) {
				radar$lancePulse.invoke(null, this, entity);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$lanceResolve() {
		if (radar$lanceResolved) {
			return;
		}
		long now = System.nanoTime();
		if (now < radar$lanceRetryAt) {
			return;
		}
		radar$lanceRetryAt = now + 5_000_000_000L;
		try {
			Class<?> bridge = Class.forName("com.yourname.radaraddon.cannon.lance.LanceCbcBridge", true, radar$lanceCl());
			radar$lanceTick = bridge.getMethod("tick", Object.class, Level.class, Entity.class);
			radar$lanceRedstone = bridge.getMethod("redstone", Object.class, Entity.class, int.class);
			radar$lancePulse = bridge.getMethod("pulse", Object.class, Entity.class);
			radar$lanceResolved = true;
		} catch (Throwable ignored) {
			radar$lanceResolved = false;
		}
	}

	@Unique
	private static ClassLoader radar$lanceCl() {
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
