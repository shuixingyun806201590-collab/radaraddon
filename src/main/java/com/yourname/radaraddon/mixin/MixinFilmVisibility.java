package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.campaign.FilmMode;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Includes noncombat goals such as looking at nearby players. Do not alter player-to-player visibility. */
@Mixin(TargetingConditions.class)
public abstract class MixinFilmVisibility {
    @Inject(method={"test","m_26885_"},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void radaraddon$camera(LivingEntity observer, LivingEntity subject, CallbackInfoReturnable<Boolean> result){
        if(observer instanceof Mob && FilmMode.hidden(subject))result.setReturnValue(false);
    }
}
