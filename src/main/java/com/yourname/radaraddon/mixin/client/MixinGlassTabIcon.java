package com.yourname.radaraddon.mixin.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The icon supplier resolves its casing independently of the tab contents. */
@Pseudo
@Mixin(targets = "com.cyvack.crystal_clear.forge.CCCTabPlatformImpl", remap = false)
abstract class MixinGlassTabIcon {
    @Inject(method = "lambda$static$0()Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private static void radaraddon$missingIcon(CallbackInfoReturnable<ItemStack> cir) {
        var casing = new ResourceLocation("crystal_clear", "copper_glass_casing");
        if (!ForgeRegistries.BLOCKS.containsKey(casing) || !ForgeRegistries.ITEMS.containsKey(casing)) {
            cir.setReturnValue(new ItemStack(Items.GLASS));
        }
    }
}
