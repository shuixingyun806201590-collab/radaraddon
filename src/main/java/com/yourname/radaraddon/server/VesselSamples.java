package com.yourname.radaraddon.server;

import com.yourname.radaraddon.vessel.VesselCells;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

final class VesselSamples {
    final IntArrayList positions=new IntArrayList(), materials=new IntArrayList();
    final ByteArrayList effects=new ByteArrayList();
    private final VesselRecognition equipment;
    VesselSamples(VesselRecognition equipment){this.equipment=equipment;}
    int reads;
    boolean overflow;

    void add(int x,int y,int z, BlockPos pos,BlockState state,LevelChunk chunk,CompoundTag tag) {
        if (state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return;
        if (((x|y|z)&~1023)!=0 || positions.size()>=VesselCells.LIMIT) { overflow=true; return; }
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String ns=id.getNamespace(), path=id.getPath();
        boolean copy=VesselPalette.family(ns,path);
        if (copy && chunk!=null) {
            var entity=chunk.getBlockEntities().get(pos);
            if (entity!=null && !entity.isRemoved()) tag=entity.saveWithoutMetadata();
        }
        if (copy) reads++;
        BlockState paint=copy ? VesselPalette.paint(state,tag) : state;
        int form=VesselPalette.shape(state,path,copy);
        int exhaust=VesselPalette.exhaust(state,path);
        equipment.observe(path,state,chunk!=null,exhaust);
        int light=Math.max(state.getLightEmission(),paint.getLightEmission());
        boolean priority=copy || form!=0 || exhaust!=0 || VesselPalette.detail(ns,path);
        positions.add(VesselCells.key(x,y,z));
        materials.add(VesselPalette.rgb(paint,pos) | form<<24 | (priority ? VesselCells.DETAIL : 0));
        effects.add((byte)(light | exhaust<<4));
    }
    VesselCells freeze() {
        return new VesselCells(positions.toIntArray(),materials.toIntArray(),effects.toByteArray());
    }
}
