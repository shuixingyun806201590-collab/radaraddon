package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/** 烘焙拆开的武器站零件。独立顶层类。 */
public final class RcwsPartBaker implements ModelBaker {

    private final Function<Material, TextureAtlasSprite> sprites;

    public RcwsPartBaker(Function<Material, TextureAtlasSprite> sprites) {
        this.sprites = sprites;
    }

    @Override
    public UnbakedModel getModel(ResourceLocation location) {
        return null;
    }

    @Override
    public @Nullable BakedModel bake(ResourceLocation location, ModelState state) {
        return null;
    }

    @Override
    public @Nullable BakedModel bake(ResourceLocation location, ModelState state,
                                     Function<Material, TextureAtlasSprite> sprites) {
        return null;
    }

    @Override
    public Function<Material, TextureAtlasSprite> getModelTextureGetter() {
        return sprites;
    }
}
