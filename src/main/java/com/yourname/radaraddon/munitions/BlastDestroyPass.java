package com.yourname.radaraddon.munitions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
/** Legacy entry points. Primary HE owns excavation; no secondary crater or material replacement. */
public final class BlastDestroyPass {
    private BlastDestroyPass(){}
    @Deprecated public static void crater(LevelAccessor world,double x,double y,double z,int h,int v,boolean scorch){}
    @Deprecated public static void afterHe(ServerLevel level,Vec3 at,float power){}
    @Deprecated public static void paintScorchedShell(ServerLevel level,double x,double y,double z,int h,int v,int count){}
    /** Only called after the penetrator has passed its material/remaining-energy check. */
    public static void breakSolid(ServerLevel level,BlockPos pos){
        if(level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return;
        var state=level.getBlockState(pos);
        WeaponFxGate.enterBlockFx();
        try {
            double toughness=rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler.getProperties(state).toughness(level,state,pos,true);
            com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level,pos,Math.max(1,Math.ceil(toughness*10)),true);
        } finally {WeaponFxGate.leaveBlockFx();}
    }
}
