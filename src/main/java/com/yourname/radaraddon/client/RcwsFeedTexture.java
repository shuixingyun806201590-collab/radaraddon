package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import com.mojang.blaze3d.systems.RenderSystem;

/** 遥控枪口缓冲的贴图。独立顶层类，不写在渲染事件类里。 */
public final class RcwsFeedTexture extends AbstractTexture {

    @Override
    public void load(ResourceManager manager) {
    }

    @Override
    public int getId() {
        int id = RcwsFeedCapture.colorTextureId();
        return id > 0 ? id : super.getId();
    }

    @Override
    public void bind() {
        int id = getId();
        if (id > 0) RenderSystem.bindTexture(id);
        else super.bind();
    }
}
