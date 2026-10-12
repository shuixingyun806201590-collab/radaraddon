package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;

/** 垂发指示器战术窗 GPU feed。 */
public final class DesignatorFeedGpuTexture extends AbstractTexture {

    @Override
    public void load(ResourceManager resourceManager) {}

    @Override
    public int getId() {
        int id = DesignatorFeedCapture.colorTextureId();
        return id > 0 ? id : super.getId();
    }

    @Override
    public void bind() {
        int id = getId();
        if (id > 0) RenderSystem.bindTexture(id);
        else super.bind();
    }
}
