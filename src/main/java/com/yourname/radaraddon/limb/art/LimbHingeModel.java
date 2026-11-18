package com.yourname.radaraddon.limb.art;

import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

/**
 * LIMB-4 (client): the approved hinge as a block / item model at rest (pitch 0, yaw 0). Inside an assembled leg (a Create
 * contraption: Flywheel builds its blocks in a virtual world) it gives no quads - {@link LimbHingeRender} draws the hinge
 * there per joint angle (the clevis with the previous part, the link with the next), as a block model can only turn whole.
 * The collision / outline stays the hinge block's own (LimbHingeShape). Top-level class.
 */
public final class LimbHingeModel implements IDynamicBakedModel {
	/** Set for a hinge inside a contraption: draw nothing (LimbHingeRender does). */
	public static final ModelProperty<Boolean> IN_CONTRAPTION = new ModelProperty<>();

	private final List<BakedQuad> quads;
	private final TextureAtlasSprite particle;
	private final ItemTransforms transforms;

	public LimbHingeModel(List<BakedQuad> quads, TextureAtlasSprite particle, ItemTransforms transforms) {
		this.quads = List.copyOf(quads);
		this.particle = particle;
		this.transforms = transforms;
	}

	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType renderType) {
		if (side != null || Boolean.TRUE.equals(data.get(IN_CONTRAPTION))) {
			return List.of();
		}
		return quads;
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
		return inContraption(level) ? data.derive().with(IN_CONTRAPTION, true).build() : data;
	}

	/** Flywheel's / Create's virtual world a contraption's blocks are built in (by name: no hard reference). */
	static boolean inContraption(BlockAndTintGetter level) {
		String n = level == null ? "" : level.getClass().getName();
		return n.contains("VirtualRenderWorld") || n.contains("ContraptionWorld");
	}

	@Override
	public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
		return ChunkRenderTypeSet.of(RenderType.solid());
	}

	@Override
	public boolean useAmbientOcclusion() {
		return false;
	}

	@Override
	public boolean isGui3d() {
		return true;
	}

	@Override
	public boolean usesBlockLight() {
		return true;
	}

	@Override
	public boolean isCustomRenderer() {
		return false;
	}

	@Override
	public TextureAtlasSprite getParticleIcon() {
		return particle;
	}

	@Override
	public ItemOverrides getOverrides() {
		return ItemOverrides.EMPTY;
	}

	@Override
	public ItemTransforms getTransforms() {
		return transforms;
	}
}
