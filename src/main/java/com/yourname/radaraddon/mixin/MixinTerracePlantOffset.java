package com.yourname.radaraddon.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla's render region and Embeddium's WorldSlice both request this model offset.
 * Keep the real plant, drops, two-block pairing and vanilla pick shape in the level. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class MixinTerracePlantOffset {
    @Inject(method = {"getOffset(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;",
            "m_60824_(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"},
            remap = false, at = @At("RETURN"), cancellable = true)
    private void radaraddon$followSoil(BlockGetter view, BlockPos pos, CallbackInfoReturnable<Vec3> result) {
        if (view == null || view instanceof Level || pos == null) return;
        BlockState state = (BlockState) (Object) this;
        if (!(state.getBlock() instanceof TallGrassBlock || state.getBlock() instanceof FlowerBlock
                || state.getBlock() instanceof DoublePlantBlock)) return;
        int depth = state.getBlock() instanceof DoublePlantBlock
                && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER ? 2 : 1;
        BlockState base = view.getBlockState(pos.below(depth));
        if (!base.hasProperty(BlockStateProperties.WATERLOGGED) || base.getValue(BlockStateProperties.WATERLOGGED)) return;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(base.getBlock());
        if (id.getNamespace().equals("radaraddon") && id.getPath().startsWith("terrace_")
                && base.getBlock().getStateDefinition().getProperty("layers") instanceof IntegerProperty layers) {
            result.setReturnValue(result.getReturnValue().add(0, base.getValue(layers) * .125 - 1, 0));
        }
    }
}
