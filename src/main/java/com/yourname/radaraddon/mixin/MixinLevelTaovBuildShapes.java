package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.compat.taov.TaovBuildScope;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** While our TAOV spawn call builds a blueprint ({@link TaovBuildScope}), no neighbour shape updates per placed block; else one field read. */
@Mixin(Level.class)
public class MixinLevelTaovBuildShapes {
    @ModifyVariable(method={"setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z","m_6933_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"},
            at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false,require=0)
    private int radaraddon$taovBuildKnownShape(int flags){
        if(!TaovBuildScope.active()||((Level)(Object)this).isClientSide)return flags;
        return flags|16; // Block.UPDATE_KNOWN_SHAPE
    }
}
