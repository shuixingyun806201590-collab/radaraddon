package com.yourname.radaraddon.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public class MixinDestructionParticles {
    @Inject(method={"levelEvent(Lnet/minecraft/world/entity/player/Player;ILnet/minecraft/core/BlockPos;I)V","m_5898_(Lnet/minecraft/world/entity/player/Player;ILnet/minecraft/core/BlockPos;I)V"},at=@At("HEAD"),cancellable=true,remap=false)
    private void radaraddon$budget(Player player,int event,BlockPos pos,int data,CallbackInfo ci){
        if(com.yourname.radaraddon.destruction.DestructionParticleBudget.suppress((ServerLevel)(Object)this,event))ci.cancel();
    }
}
