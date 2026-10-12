package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.List;

@Mixin(targets = "com.verr1.taov.blocks.island_buildings.trade_center.TradeCenterBlockEntity", remap = false)
public abstract class MixinTradeCenterCustomOutputs {

	@Shadow
	private List<HarborShopOffersV1> offers;

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$patch;
	@Unique
	private static Method radar$afterSold;

	@Inject(method = "refreshOffers", at = @At("RETURN"), remap = false, require = 0)
	private void radar$patchAfterRefresh(CallbackInfo ci) {
		radar$patch();
	}

	@Inject(method = "getOffers", at = @At("RETURN"), remap = false, require = 0)
	private void radar$patchOnRead(CallbackInfoReturnable<List<HarborShopOffersV1>> cir) {
		radar$patch();
	}

	@Inject(method = "buy", at = @At("HEAD"), remap = false, require = 0)
	private void radar$patchBeforeBuy(ServerPlayer player, int serverIndex, int tradeAmount, FactionPreference preference,
			CallbackInfoReturnable<Boolean> cir) {
		radar$patch();
	}

	@Inject(method = "buy", at = @At("RETURN"), remap = false, require = 0)
	private void radar$afterBuy(ServerPlayer player, int serverIndex, int tradeAmount, FactionPreference preference,
			CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue() == null || !cir.getReturnValue()) return;
		if (this.offers == null || serverIndex < 0 || serverIndex >= this.offers.size()) return;
		try {
			radar$resolve();
			if (radar$afterSold != null) {
				radar$afterSold.invoke(null, (BlockEntity) (Object) this, this.offers.get(serverIndex), tradeAmount);
			}
		} catch (Throwable ignored) {}
	}

	@Unique
	private void radar$patch() {
		try {
			radar$resolve();
			if (radar$patch != null) {
				radar$patch.invoke(null, (BlockEntity) (Object) this, this.offers);
			}
		} catch (Throwable ignored) {}
	}

	@Unique
	private static void radar$resolve() throws Exception {
		if (radar$resolved) return;
		radar$resolved = true;
		Class<?> hook = radar$hook();
		radar$patch = hook.getMethod("patchOffers", BlockEntity.class, List.class);
		radar$afterSold = hook.getMethod("afterSold", BlockEntity.class, HarborShopOffersV1.class, int.class);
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
		return Class.forName("com.yourname.radaraddon.island.IslandTradeCenterHook", true, cl);
	}
}
