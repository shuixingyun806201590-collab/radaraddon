package com.yourname.radaraddon.farshell;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

interface FarUnitProvider {
    void define(ServerLevel level,String name,Map<BlockPos,BlockState> cells);
    long update(ServerLevel l,long id,String name,Vec3 center,Quaternionfc q,Vec3 v,float hp,int entity,String type);
    int disabled(ServerLevel l,long id);
    void remove(ServerLevel l,long id);
}
