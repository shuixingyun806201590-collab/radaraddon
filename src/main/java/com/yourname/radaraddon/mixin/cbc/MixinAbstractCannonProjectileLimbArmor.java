package com.yourname.radaraddon.mixin.cbc;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

import java.lang.reflect.Method;

/**
 * LIMB-4：CBC 炮弹打得到步行机组装后的腿（部件实体，不是方块）。{@code onClip} 每段飞行都调，命中由
 * {@code com.yourname.radaraddon.limb.damage.LimbArmor#tryHitClip} 判定（穿甲扣血、照常穿过，恒 false）。
 * 同 {@code MixinAbstractCannonProjectileTorpedoNet}：织进 CBC，禁止硬引用 radaraddon，反射一次。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinAbstractCannonProjectileLimbArmor {

	@Unique
	private static boolean radar$limbArmorResolved;
	@Unique
	private static Method radar$limbArmorHit;

	@Inject(method = "onClip", at = @At("HEAD"), cancellable = true, remap = false)
	private void radaraddon$limbArmorClip(ProjectileContext ctx, Vec3 start, Vec3 end, CallbackInfoReturnable<Boolean> cir) {
		try {
			radar$limbArmorResolve();
			if (radar$limbArmorHit != null && Boolean.TRUE.equals(radar$limbArmorHit.invoke(null, (Entity) (Object) this, start, end))) {
				cir.setReturnValue(true);
			}
		} catch (Throwable t) {
			radar$limbArmorWarn("hit test failed", t);
		}
	}

	/** First failure only (a broken bridge would otherwise log every flight segment). */
	@Unique
	private static boolean radar$limbArmorWarned;

	@Unique
	private static void radar$limbArmorWarn(String what, Throwable t) {
		if (!radar$limbArmorWarned) {
			radar$limbArmorWarned = true;
			org.slf4j.LoggerFactory.getLogger("radaraddon").error("[LIMB-4] CBC leg armour bridge: {} (legs take no hits from CBC rounds)", what, t);
		}
	}

	@Unique
	private static void radar$limbArmorResolve() {
		if (radar$limbArmorResolved) {
			return;
		}
		radar$limbArmorResolved = true;
		try {
			Class<?> ops = Class.forName("com.yourname.radaraddon.limb.damage.LimbArmor", true, radar$limbArmorCl());
			radar$limbArmorHit = ops.getMethod("tryHitClip", Entity.class, Vec3.class, Vec3.class);
		} catch (Throwable t) {
			radar$limbArmorWarn("LimbArmor.tryHitClip not found", t);
		}
	}

	@Unique
	private static ClassLoader radar$limbArmorCl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable t) {
			org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[LIMB-4] radaraddon mod container not found, using the context class loader", t);
		}
		return Thread.currentThread().getContextClassLoader();
	}
}
