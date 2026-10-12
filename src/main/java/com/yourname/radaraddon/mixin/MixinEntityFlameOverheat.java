package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.bread.cannon.FlameHeat;
import com.yourname.radaraddon.bread.cannon.FlameLauncherOps;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 喷火器过热炮管变红：底座组装体用原版 entity event，不 bump 协议。
 */
@Mixin(Entity.class)
public abstract class MixinEntityFlameOverheat {

	@Inject(method = {"handleEntityEvent", "m_7822_"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$flameBarrelOverheat(byte id, CallbackInfo ci) {
		if (id != FlameHeat.EVT_ON && id != FlameHeat.EVT_OFF) {
			return;
		}
		Entity self = (Entity) (Object) this;
		if (self instanceof PitchOrientedContraptionEntity poce) {
			FlameLauncherOps.onMountedOverheatEvent(poce, id == FlameHeat.EVT_ON);
		}
	}
}
