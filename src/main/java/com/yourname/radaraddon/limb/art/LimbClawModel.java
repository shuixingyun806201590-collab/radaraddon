package com.yourname.radaraddon.limb.art;

import com.yourname.radaraddon.limb.LimbRegistry;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-10 (client): the claw's block model (models/block/limb_claw.json, closed) wrapped so that inside an assembled limb
 * (a Create contraption: Flywheel builds its blocks in a virtual world) it gives no quads - {@link LimbClawRender} draws the
 * hub and the four blades there per how far the claw is open (as the hinges: LimbHingeModel). In the world and as an item
 * it is the plain model. Wrapped on the mod bus when the models bake. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LimbClawModel extends BakedModelWrapper<BakedModel> {
	public LimbClawModel(BakedModel original) {
		super(original);
	}

	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType renderType) {
		if (Boolean.TRUE.equals(data.get(LimbHingeModel.IN_CONTRAPTION))) {
			return List.of();
		}
		return super.getQuads(state, side, rand, data, renderType);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
		ModelData d = super.getModelData(level, pos, state, data);
		return LimbHingeModel.inContraption(level) ? d.derive().with(LimbHingeModel.IN_CONTRAPTION, true).build() : d;
	}

	/** Every claw block state's model wrapped (the item model stays the plain one). */
	@SubscribeEvent
	public static void wrap(ModelEvent.ModifyBakingResult e) {
		Map<ResourceLocation, BakedModel> models = e.getModels();
		for (BlockState s : LimbRegistry.CLAW.get().getStateDefinition().getPossibleStates()) {
			ModelResourceLocation at = BlockModelShaper.stateToModelLocation(s);
			BakedModel m = models.get(at);
			if (m != null && !(m instanceof LimbClawModel)) {
				models.put(at, new LimbClawModel(m));
			}
		}
	}
}
