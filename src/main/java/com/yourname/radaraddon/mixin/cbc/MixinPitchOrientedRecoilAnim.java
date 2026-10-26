package com.yourname.radaraddon.mixin.cbc;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Method;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 巨炮炮管后坐复进（NG-D3，客户端渲染）：在 CBC 的俯仰/回转变换之后沿炮轴平移整个炮身 contraption，
 * 炮座方块不动。不改模型文件、不改实体坐标。
 * <p>
 * {@code applyLocalTransforms} 是 CBC 客户端 mixin 加进 POCE 的方法，所以本 mixin 优先级高于默认 1000、
 * 在它之后应用；require=0，找不到就不动画。织进 CBC 后禁止硬引用 radaraddon：只反射 {@code NavalCbcBridge}，
 * 失败 5 秒后重试。
 */
@Mixin(value = PitchOrientedContraptionEntity.class, priority = 1100, remap = false)
public abstract class MixinPitchOrientedRecoilAnim {

	@Unique
	private static volatile Method radar$recoil;
	@Unique
	private static volatile long radar$retryAt;

	@Inject(method = "applyLocalTransforms", at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$barrelRecoil(PoseStack stack, float partialTicks, CallbackInfo ci) {
		try {
			Method m = radar$resolve();
			if (m == null || stack == null) {
				return;
			}
			Object v = m.invoke(null, (Entity) (Object) this, partialTicks);
			if (!(v instanceof Number n)) {
				return;
			}
			double off = n.doubleValue();
			if (!(off > 1.0e-4) || off > 2.0) {
				return;
			}
			Direction muzzle = ((PitchOrientedContraptionEntity) (Object) this).getInitialOrientation();
			if (muzzle == null) {
				return;
			}
			stack.translate(-muzzle.getStepX() * off, -muzzle.getStepY() * off, -muzzle.getStepZ() * off);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static Method radar$resolve() {
		Method m = radar$recoil;
		if (m != null) {
			return m;
		}
		long now = System.nanoTime();
		if (now < radar$retryAt) {
			return null;
		}
		radar$retryAt = now + 5_000_000_000L;
		try {
			m = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCbcBridge", true, radar$cl())
					.getMethod("barrelRecoil", Entity.class, float.class);
			radar$recoil = m;
			return m;
		} catch (Throwable ignored) {
			return null;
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
