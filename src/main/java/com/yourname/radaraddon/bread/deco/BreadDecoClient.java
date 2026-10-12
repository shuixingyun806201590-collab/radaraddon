package com.yourname.radaraddon.bread.deco;

import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.RegistryObject;

/** 切透和半透明装饰方块的渲染层。只在客户端调用。 */
@OnlyIn(Dist.CLIENT)
public final class BreadDecoClient {

    private BreadDecoClient() {}

    public static void layers() {
        for (RegistryObject<Block> block : BreadDecoBlocks.cutoutBlocks()) {
            if (block.isPresent()) ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.cutout());
        }
        for (RegistryObject<Block> block : BreadDecoBlocks.translucentBlocks()) {
            if (block.isPresent()) ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.translucent());
        }
    }
}
