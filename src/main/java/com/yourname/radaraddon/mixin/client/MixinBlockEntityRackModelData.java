package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.client.RackVisualShiftModel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.common.extensions.IForgeBlockEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Forge 区块烘焙读 {@code BlockEntity.getModelData()}（{@link IForgeBlockEntity} 默认方法）。
 * 禁止 {@code @Mixin(IForgeBlockEntity)} 用 class mixin：0.8.5 PREPARE 会 FATAL type mismatch。
 * 独立顶层 mixin。
 */
@Mixin(BlockEntity.class)
public abstract class MixinBlockEntityRackModelData implements IForgeBlockEntity {

	@Override
	public ModelData getModelData() {
		BlockEntity self = (BlockEntity) (Object) this;
		try {
			if (!RackVisualShift.isTunable(self.getBlockState())) {
				return ModelData.EMPTY;
			}
			int packed = RackVisualShift.readForge(self);
			if (packed == 0) {
				packed = RackVisualShift.cachedPacked(self.getBlockPos());
			}
			if (packed == 0) {
				return ModelData.EMPTY;
			}
			return ModelData.builder().with(RackVisualShiftModel.PACKED, packed).build();
		} catch (Throwable ignored) {
			return ModelData.EMPTY;
		}
	}
}
