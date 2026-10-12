package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * Create 官方锅炉效率：{@code attachedEngines <= actualHeat ? 1 : heat/engines}。
 * VS 组船 / 贴蓝图不走 {@code notifyMultiUpdated}，NBT 里 Engines 虚高时
 * 必须把锅炉烧到满级才有可用 SU。初始化后按邻格重数。
 * <p>
 * 织进 Create 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = FluidTankBlockEntity.class, remap = false)
public abstract class MixinFluidTankBoilerRecount {

	@Unique
	private static Method radar$boiler;

	@Inject(method = "initialize", at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$recountEngines(CallbackInfo ci) {
		try {
			if (radar$boiler == null) {
				radar$boiler = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("refreshShipBoiler", Object.class);
			}
			radar$boiler.invoke(null, (FluidTankBlockEntity) (Object) this);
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
