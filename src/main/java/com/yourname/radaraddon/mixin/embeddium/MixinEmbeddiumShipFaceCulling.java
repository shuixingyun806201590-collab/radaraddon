package com.yourname.radaraddon.mixin.embeddium;

import com.yourname.radaraddon.client.embeddium.ShipChunkProbe;
import me.jellysquid.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import me.jellysquid.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 大船中段镂空：Embeddium 用相机相对 section 做面剔除，船坞坐标与世界相机不一致会误剔。
 * VS 自带同类 Mixin；此处用更高 priority 再保一次，并放宽「是否船 chunk」判定。
 */
@Mixin(value = DefaultChunkRenderer.class, priority = 2000, remap = false)
public abstract class MixinEmbeddiumShipFaceCulling {

    @Inject(method = "getVisibleFaces", at = @At("HEAD"), cancellable = true, remap = false)
    private static void radaraddon$allFacesOnShipChunks(
            int originX, int originY, int originZ,
            int chunkX, int chunkY, int chunkZ,
            CallbackInfoReturnable<Integer> cir) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (ShipChunkProbe.isShipRelatedChunk(level, chunkX, chunkZ)) {
            cir.setReturnValue(ModelQuadFacing.ALL);
        }
    }
}
