package com.yourname.radaraddon.client.model;

import com.mojang.math.Transformation;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.IModelBuilder;
import net.minecraftforge.client.model.QuadTransformers;
import net.minecraftforge.client.model.geometry.IGeometryBakingContext;
import net.minecraftforge.client.model.geometry.SimpleUnbakedGeometry;
import net.minecraftforge.client.model.geometry.UnbakedGeometryHelper;

/** Bakes ammunition transforms once; the rack and inherited item/block textures stay intact. */
public final class MountedOrdnanceGeometry extends SimpleUnbakedGeometry<MountedOrdnanceGeometry> {
    private final List<BlockElement> elements;
    private final Transformation[] transforms;

    public MountedOrdnanceGeometry(List<BlockElement> elements, Transformation[] transforms) {
        this.elements = List.copyOf(elements);
        this.transforms = transforms.clone();
    }

    @Override
    protected void addQuads(IGeometryBakingContext context, IModelBuilder<?> builder, ModelBaker baker,
            Function<Material, TextureAtlasSprite> sprites, ModelState state, ResourceLocation location) {
        for (int i = 0; i < elements.size(); i++) {
            BlockElement element = elements.get(i);
            Transformation part = transforms[i];
            Transformation root = context.getRootTransform();
            Transformation combined = part == null ? root : root.compose(part);
            var post = combined.isIdentity() ? QuadTransformers.empty()
                    : UnbakedGeometryHelper.applyRootTransform(state, combined);
            for (var entry : element.faces.entrySet()) {
                var face = entry.getValue();
                var sprite = sprites.apply(context.getMaterial(face.texture));
                var quad = BlockModel.bakeFace(element, face, sprite, entry.getKey(), state, location);
                post.processInPlace(quad);
                // Resized ammunition may extend past the block; adjacent blocks must not cull it.
                if (part != null || face.cullForDirection == null) builder.addUnculledFace(quad);
                else builder.addCulledFace(state.getRotation().rotateTransform(face.cullForDirection), quad);
            }
        }
    }
}
