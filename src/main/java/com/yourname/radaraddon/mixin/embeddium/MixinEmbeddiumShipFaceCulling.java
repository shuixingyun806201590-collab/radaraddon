package com.yourname.radaraddon.mixin.embeddium;

import com.yourname.radaraddon.client.embeddium.ShipChunkProbe;
import com.yourname.radaraddon.client.embeddium.ShipFaceCull;
import me.jellysquid.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import me.jellysquid.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 船坞 section 的面剔除：Embeddium 用世界相机对 section 做背面剔除，船坞坐标与世界相机不一致会误剔（大船中段镂空），
 * 所以 VS 2.3 对船坞 section 一律返回 ALL（画全部 6 个朝向，船几何量约翻倍）。
 * SHIPFPS-1：priority 900 先于 VS（1000）的同位注入；把相机换到该船坐标里再按 Embeddium 原规则剔除
 * （{@link ShipFaceCull}）。拿不到船 / 关开关 / 出错时仍返回 ALL（原行为）。
 */
@Mixin(value = DefaultChunkRenderer.class, priority = 900, remap = false)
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
            int[] cam = ShipFaceCull.cameraInShip(chunkX, chunkZ);
            if (cam == ShipFaceCull.PROXY) { cir.setReturnValue(0); return; }
            cir.setReturnValue(cam == null ? ModelQuadFacing.ALL : ShipFaceCull.visibleFaces(cam, chunkX, chunkY, chunkZ,
                    ModelQuadFacing.UNASSIGNED.ordinal(), ModelQuadFacing.POS_X.ordinal(), ModelQuadFacing.POS_Y.ordinal(),
                    ModelQuadFacing.POS_Z.ordinal(), ModelQuadFacing.NEG_X.ordinal(), ModelQuadFacing.NEG_Y.ordinal(),
                    ModelQuadFacing.NEG_Z.ordinal()));
        }
    }
}
