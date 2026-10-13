package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Reflection boundary used by CBC's mixin. Only our registered projectiles call this. */
public final class OwnCannonDestructionBridge {
    private OwnCannonDestructionBridge(){}
    public static boolean passedContact(Level level,BlockPos cell){
        if(!(level instanceof ServerLevel server))return false;
        com.yourname.radaraddon.munitions.BlastDestroyPass.breakSolid(server,cell);
        return server.getBlockState(cell).isAir();
    }
}
