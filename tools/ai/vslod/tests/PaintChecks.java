package com.yourname.radaraddon.server;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

public final class PaintChecks {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for(String ns:new String[]{"copycats","copyfoxies"}) {
            if(!VesselPalette.family(ns,"panel"))throw new AssertionError(ns);
            var nbt=new CompoundTag();
            var paint=Blocks.BLUE_CONCRETE.defaultBlockState();
            if(ns.equals("copycats")) nbt.put("Material",NbtUtils.writeBlockState(paint));
            else {
                CompoundTag parts=new CompoundTag();
                parts.put("side",NbtUtils.writeBlockState(paint));
                nbt.put("materials",parts);
            }
            var before=nbt.copy();
            var state=VesselPalette.paint(Blocks.STONE.defaultBlockState(),nbt);
            if(!nbt.equals(before)||state!=paint||VesselPalette.rgb(state,BlockPos.ZERO)!=VesselPalette.rgb(paint,BlockPos.ZERO))
                throw new AssertionError(ns+" "+state);
        }
        System.out.println("Read-only material families: PASS");
    }
}
