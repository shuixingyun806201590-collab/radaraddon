package com.yourname.radaraddon.mixin.taov;

import com.yourname.radaraddon.island.IMinerProductOverride;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData", remap = false)
public abstract class MixinMinerBuildingData implements IMinerProductOverride {

	@Unique
	private String radaraddon$mineName = "";

	@Unique
	private String radaraddon$mineNbt = "";

	@Inject(method = "writeExtra", at = @At("TAIL"), remap = false, require = 0)
	private void radar$writeMine(CompoundTag tag, CallbackInfo ci) {
		if (radaraddon$mineName != null && !radaraddon$mineName.isBlank()) {
			tag.putString("radaraddonMineName", clip(radaraddon$mineName, 80));
		}
		if (radaraddon$mineNbt != null && !radaraddon$mineNbt.isBlank()) {
			tag.putString("radaraddonMineNbt", clip(radaraddon$mineNbt, 8192));
		}
	}

	@Inject(method = "readExtra", at = @At("TAIL"), remap = false, require = 0)
	private void radar$readMine(CompoundTag tag, CallbackInfo ci) {
		radaraddon$mineName = tag == null ? "" : tag.getString("radaraddonMineName");
		radaraddon$mineNbt = tag == null ? "" : tag.getString("radaraddonMineNbt");
	}

	@Override
	public String radaraddon$mineName() {
		return radaraddon$mineName == null ? "" : radaraddon$mineName;
	}

	@Override
	public String radaraddon$mineNbt() {
		return radaraddon$mineNbt == null ? "" : radaraddon$mineNbt;
	}

	@Override
	public void radaraddon$setMineProduct(String name, String nbt) {
		radaraddon$mineName = clip(name, 80);
		radaraddon$mineNbt = clip(nbt, 8192);
	}

	@Unique
	private static String clip(String v, int max) {
		if (v == null) return "";
		String s = v.trim();
		return s.length() <= max ? s : s.substring(0, max);
	}
}
