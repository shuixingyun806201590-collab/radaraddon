package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.util.TaovTradeUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Method;
import java.util.List;

@Mixin(targets = "com.verr1.taov.blocks.vault_claimer.VaultClaimerBlockEntity", remap = false)
public abstract class MixinVaultClaimerMineNbt {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$stacks;

	@Redirect(
			method = "extractOres",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/taov/util/TaovTradeUtils;registryNameToStacks(Ljava/lang/String;I)Ljava/util/List;"
			),
			remap = false,
			require = 0
	)
	private List<ItemStack> radar$mineNbt(String registryName, int count) {
		try {
			if (!radar$resolved) {
				radar$resolved = true;
				radar$stacks = radar$hook().getMethod("stacksObj", Object.class, String.class, int.class);
			}
			if (radar$stacks != null) {
				Object level = ((BlockEntity) (Object) this).getLevel();
				Object out = radar$stacks.invoke(null, level, registryName, count);
				if (out instanceof List<?> list) {
					@SuppressWarnings("unchecked")
					List<ItemStack> stacks = (List<ItemStack>) list;
					return stacks;
				}
			}
		} catch (Throwable ignored) {}
		return TaovTradeUtils.registryNameToStacks(registryName, count);
	}

	@Unique
	private static Class<?> radar$hook() throws Exception {
		ClassLoader cl = null;
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) cl = inst.getClass().getClassLoader();
		} catch (Throwable ignored) {}
		if (cl == null) cl = Thread.currentThread().getContextClassLoader();
		return Class.forName("com.yourname.radaraddon.island.IslandMineHook", true, cl);
	}
}
