package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** STRIKE-1 侦察照片贴图缓存条目（顶层类：渲染路径用到的数据类型不放内部类）。 */
final class ReconPhotoTextureEntry {
    final ResourceLocation id;
    final DynamicTexture texture;
    final int hash;
    final int size;
    long used;

    ReconPhotoTextureEntry(ResourceLocation id, DynamicTexture texture, int hash, int size) {
        this.id = id;
        this.texture = texture;
        this.hash = hash;
        this.size = size;
    }
}
