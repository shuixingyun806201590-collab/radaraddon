package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 墙屏 OPT 实景：绑定指定潜望镜的 GPU feed（每潜望一份，互不抢）。
 */
public final class PeriscopeFeedGpuTexture extends AbstractTexture {

    private final BlockPos peri;

    public PeriscopeFeedGpuTexture(BlockPos peri) {
        this.peri = peri.immutable();
    }

    public static ResourceLocation locationFor(BlockPos peri) {
        String id = "dynamic/peri_feed_" + peri.getX() + "_" + peri.getY() + "_" + peri.getZ();
        id = id.replace('-', 'n');
        return new ResourceLocation(RadarAddonMod.MOD_ID, id);
    }

    @Override
    public void load(ResourceManager resourceManager) {}

    @Override
    public int getId() {
        int id = PeriscopeFeedCapture.colorTextureId(peri);
        return id > 0 ? id : super.getId();
    }

    @Override
    public void bind() {
        int id = getId();
        if (id > 0) {
            RenderSystem.bindTexture(id);
        } else {
            super.bind();
        }
    }
}
