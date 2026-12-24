package com.yourname.radaraddon.mixin.dh;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** DH treats a waterlogged cell as liquid but takes its particle sprite and
 * tint from the solid. Give only the colour cache the exposed water state.
 * The DH cache key, stored terrain and all non-terrace blocks stay unchanged. */
@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.world.ClientLevelWrapper", remap = false)
abstract class MixinDhTerraceColour {
    @ModifyVariable(method = "lambda$new$0(Lnet/minecraft/world/level/block/state/BlockState;)"
            + "LloaderCommon/forge/com/seibel/distanthorizons/common/wrappers/block/ClientBlockStateColorCache;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private BlockState radaraddon$terraceSurface(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.WATERLOGGED) || !state.getValue(BlockStateProperties.WATERLOGGED))
            return state;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("radaraddon") && id.getPath().startsWith("terrace_")
                ? Blocks.WATER.defaultBlockState() : state;
    }
}
