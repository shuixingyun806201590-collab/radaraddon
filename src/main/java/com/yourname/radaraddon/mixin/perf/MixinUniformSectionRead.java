package com.yourname.radaraddon.mixin.perf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import com.yourname.radaraddon.world.UniformSectionRead;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the block-state parse in 1.20.1 read. Biomes and packed data stay on the codec. */
@Mixin(ChunkSerializer.class)
abstract class MixinUniformSectionRead {
    @Redirect(method = {"read", "m_188230_"}, remap = false, require = 0, at = @At(value = "INVOKE", ordinal = 0, remap = false,
            target = "Lcom/mojang/serialization/Codec;parse(Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;"))
    private static <T> DataResult<?> radaraddon$uniform(Codec<?> codec, DynamicOps<T> ops, T input) {
        if (ops == NbtOps.INSTANCE) {
            var result = UniformSectionRead.decode(input);
            if (result != null) return DataResult.success(result);
        }
        return codec.parse(ops, input);
    }
}
