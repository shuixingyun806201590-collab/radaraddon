package com.yourname.radaraddon.munitions.big_cannon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
/** The projectile's next contact resolves the next layer. Never punch a fixed patch ahead. */
public final class NavalShellBreach {
    private NavalShellBreach(){}
    public static void punchLayers(Level level,BlockPos first,Direction face,int layers){if(layers>0)punchLayer(level,first,face);}
    public static void punchLayer(Level level,BlockPos center,Direction face){
        if(level instanceof ServerLevel server)com.yourname.radaraddon.munitions.BlastDestroyPass.breakSolid(server,center);
    }
}
