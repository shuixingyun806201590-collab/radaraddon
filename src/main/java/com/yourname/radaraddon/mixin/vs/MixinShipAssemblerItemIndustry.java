package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.industry.IndustryDim;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.common.item.ShipAssemblerItem;

@Mixin(value = ShipAssemblerItem.class, remap = false)
public abstract class MixinShipAssemblerItemIndustry {

	@Inject(method = {"useOn", "m_6225_"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$denyIndustry(UseOnContext ctx, CallbackInfoReturnable<InteractionResult> cir) {
		Level level = ctx.getLevel();
		if (level == null || !IndustryDim.is(level)) return;
		Player p = ctx.getPlayer();
		if (p != null && !level.isClientSide) {
			p.displayClientMessage(Component.literal("§c工业维禁止组船"), true);
		}
		cir.setReturnValue(InteractionResult.FAIL);
	}
}
