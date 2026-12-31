package com.yourname.radaraddon.mixin.taov;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.reflect.Method;

/**
 * Let TAOV AI / magazine / mechanical-arm reload talk to our pylons and AA launchers
 * sitting on CBC {@code cannon_mount}. Also stop {@code prepareFireSpread} from
 * disassembling the battery because we are not a dual cannon.
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = CannonMountBlockEntity.class, remap = false)
public abstract class MixinCannonMountRackControl {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$naval;
	@Unique
	private static Method radar$insert;
	@Unique
	private static java.lang.invoke.MethodHandle radar$airSpread;
	@Unique
	private static Class<?>[] radar$ourKinds;
	@Unique
	private static int radar$farLife = 1000;

	@Inject(method = "taov$reloadCannon", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radar$reloadRack(ItemStack stack, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
		if (isNavalBigCannon()) {
			cir.setReturnValue(stack == null ? ItemStack.EMPTY : stack);
			return;
		}
		if (!isOurContraption()) {
			return;
		}
		if (stack == null || stack.isEmpty()) {
			cir.setReturnValue(ItemStack.EMPTY);
			return;
		}
		try {
			radar$resolve();
			if (radar$insert == null) return;
			Object left = radar$insert.invoke(null, (BlockEntity) (Object) this, stack, simulate);
			cir.setReturnValue(left instanceof ItemStack s ? s : stack);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "taov$setExtraSpread", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radar$rackSpreadOk(float extra, CallbackInfoReturnable<Boolean> cir) {
		if (!isOurContraption()) return;
		Object c = ((CannonMountBlockEntity) (Object) this).getContraption().getContraption();
		if (radar$isKind(c, "com.yourname.radaraddon.cannon.MountedAircraftCannonContraption")) {
			if (radar$airSpread == null) {
				cir.setReturnValue(false);
				return;
			}
			try {
				radar$airSpread.invokeExact(c, extra);
			} catch (Throwable error) {
				throw new IllegalStateException("Unable to apply mounted spread", error);
			}
		}
		cir.setReturnValue(true);
	}

	@Inject(method = "taov$canAutoControl", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radar$rackAuto(CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue() != null && cir.getReturnValue()) {
			return;
		}
		if (isOurContraption()) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "taov$getCannonAddedLifetime", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radar$rackRange(CallbackInfoReturnable<Double> cir) {
		if (!isOurContraption()) {
			return;
		}
		CannonMountBlockEntity self = (CannonMountBlockEntity) (Object) this;
		PitchOrientedContraptionEntity poce = self.getContraption();
		Object contraption = poce == null ? null : poce.getContraption();
		if (radar$isKind(contraption, "com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption")) {
			radar$resolve();
			cir.setReturnValue((double) radar$farLife);
			return;
		}
		cir.setReturnValue(400.0);
	}

	private boolean isNavalBigCannon() {
		CannonMountBlockEntity self = (CannonMountBlockEntity) (Object) this;
		PitchOrientedContraptionEntity poce = self.getContraption();
		if (poce == null || !(poce.getContraption() instanceof MountedBigCannonContraption cannon)) {
			return false;
		}
		try {
			radar$resolve();
			if (radar$naval == null) return false;
			return Boolean.TRUE.equals(radar$naval.invoke(null, cannon));
		} catch (Throwable ignored) {
			return false;
		}
	}

	private boolean isOurContraption() {
		CannonMountBlockEntity self = (CannonMountBlockEntity) (Object) this;
		PitchOrientedContraptionEntity poce = self.getContraption();
		if (poce == null || poce.getContraption() == null) {
			return false;
		}
		Object c = poce.getContraption();
		radar$resolve();
		if (radar$ourKinds == null) return false;
		for (Class<?> kind : radar$ourKinds) {
			if (kind != null && kind.isInstance(c)) {
				return true;
			}
		}
		return false;
	}

	@Unique
	private static boolean radar$isKind(Object obj, String name) {
		if (obj == null) return false;
		radar$resolve();
		if (radar$ourKinds == null) return false;
		for (Class<?> kind : radar$ourKinds) {
			if (kind != null && kind.getName().equals(name) && kind.isInstance(obj)) {
				return true;
			}
		}
		return false;
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) return;
		radar$resolved = true;
		try {
			ClassLoader cl = radar$cl();
			Class<?> naval = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonIds", true, cl);
			for (Method m : naval.getMethods()) {
				if ("isNavalContraption".equals(m.getName()) && m.getParameterCount() == 1) {
					radar$naval = m;
					break;
				}
			}
			Class<?> reload = Class.forName("com.yourname.radaraddon.bread.cannon.MountReload", true, cl);
			radar$insert = reload.getMethod("insertAtMount", BlockEntity.class, ItemStack.class, boolean.class);
			String[] names = {
					"com.yourname.radaraddon.bread.cannon.MountedRackContraption",
					"com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption",
					"com.yourname.radaraddon.bread.cannon.MountedFlameLauncherContraption",
					"com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption",
					"com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption",
					"com.yourname.radaraddon.bread.cannon.MountedTargetPointerContraption",
					"com.yourname.radaraddon.cannon.MountedAircraftCannonContraption",
					"com.yourname.radaraddon.cannon.giant.MountedGiantContraption"
			};
			radar$ourKinds = new Class<?>[names.length];
			for (int i = 0; i < names.length; i++) {
				try {
					radar$ourKinds[i] = Class.forName(names[i], false, cl);
					if (names[i].equals("com.yourname.radaraddon.cannon.MountedAircraftCannonContraption")) {
						radar$airSpread = java.lang.invoke.MethodHandles.publicLookup()
								.unreflect(radar$ourKinds[i].getMethod("setExtraSpread", float.class))
								.asType(java.lang.invoke.MethodType.methodType(void.class, Object.class, float.class));
					}
				} catch (Throwable ignored) {
				}
			}
			try {
				radar$farLife = Class.forName("com.yourname.radaraddon.bread.cannon.FarRocketOps", true, cl)
						.getField("LIFE_TICKS").getInt(null);
			} catch (Throwable ignored) {
			}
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
