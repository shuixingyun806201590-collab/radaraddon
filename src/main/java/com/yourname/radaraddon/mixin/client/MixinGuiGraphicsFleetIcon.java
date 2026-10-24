package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.fleet.client.FleetIconCache;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every GUI item draw (hotbar, inventories, creative tabs, fake items) ends in this private renderItem; fleet items with a cached
 * icon are blitted from FleetIconCache instead of re-meshing. SRG m_280405_ (joined.tsrg). Top-level mixin, no inner types.
 */
@Mixin(GuiGraphics.class)
public abstract class MixinGuiGraphicsFleetIcon {

	@Inject(method = {"renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
			"m_280405_(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V"},
			at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$cachedFleetIcon(LivingEntity entity, Level level, ItemStack stack, int x, int y, int seed, int guiOffset, CallbackInfo ci) {
		if (FleetIconCache.draw((GuiGraphics) (Object) this, level, entity, stack, x, y, seed, guiOffset)) ci.cancel();
	}
}
