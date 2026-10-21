package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 结构上的挂架（含多级转台子结构）手持弹药右键装填：机械动力没处理这次点击时才接手。顶层类。
 */
@Mixin(value = AbstractContraptionEntity.class, remap = false)
public abstract class MixinContraptionRackInteract {

	@Inject(method = "handlePlayerInteraction", at = @At("RETURN"), cancellable = true, require = 0)
	private void radaraddon$rackClick(Player player, BlockPos localPos, Direction side, InteractionHand hand,
			CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ()
				&& ContraptionRackAccess.clickInsert((AbstractContraptionEntity) (Object) this, player, localPos, hand)) {
			cir.setReturnValue(true);
		}
	}
}
