package com.yourname.radaraddon.dhground;

import java.io.DataOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;

/** Test-only exact detached replay fixture, including measured cardinal light layers and biome tints. */
final class ObjectSnapshotDump {
    private static Object field(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
    static void write(DhGroundObjectSnapshot snapshot,Path path)throws Exception{
        try(DataOutputStream out=new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(path)))){
            out.writeInt(0x46534e33);out.writeInt(snapshot.chunkX);out.writeInt(snapshot.chunkZ);out.writeInt(snapshot.minY);out.writeInt(snapshot.maxY);
            List<BlockState> palette=snapshot.palette();Map<BlockState,Integer> indices=new IdentityHashMap<>();out.writeInt(palette.size());
            for(int i=0;i<palette.size();i++){indices.put(palette.get(i),i);out.writeUTF(BlockStateParser.serialize(palette.get(i)));}
            for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=snapshot.minY;y<snapshot.maxY;y++)out.writeShort(indices.get(snapshot.state(x,y,z)));
            for(int kind:new int[]{DhGroundObjectMaterial.GRASS,DhGroundObjectMaterial.FOLIAGE,DhGroundObjectMaterial.WATER})
                for(int x=0;x<4;x++)for(int z=0;z<4;z++)out.writeInt(snapshot.tint(kind,x*4,z*4,0));
            for(int kind:new int[]{DhGroundObjectMaterial.GRASS,DhGroundObjectMaterial.FOLIAGE})
                for(int x=0;x<4;x++)for(int z=0;z<4;z++)out.writeByte(snapshot.tintKind(kind,x*4,z*4));
            Object lights=field(snapshot,"lights");out.writeBoolean((boolean)field(lights,"hasSky"));
            for(String name:new String[]{"sky","block"}){
                DataLayer[][] layers=(DataLayer[][])field(lights,name);out.writeInt(layers.length);out.writeInt(layers[0].length);
                for(DataLayer[] col:layers)for(DataLayer layer:col){out.writeBoolean(layer!=null);if(layer!=null)out.write(layer.getData());}
            }
            int[] heights=(int[])field(lights,"surface");out.writeInt(heights.length);for(int height:heights)out.writeInt(height);
        }
    }
}
