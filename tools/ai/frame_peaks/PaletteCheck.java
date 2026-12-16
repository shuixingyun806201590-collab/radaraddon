package com.yourname.radaraddon.world;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import com.mojang.serialization.Codec;

public class PaletteCheck {
    private static volatile Object sink;
    static void ok(boolean value) { if (!value) throw new AssertionError(); }
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var field = ChunkSerializer.class.getDeclaredField("BLOCK_STATE_CODEC");
        field.setAccessible(true);
        Codec<PalettedContainer<?>> codec = (Codec<PalettedContainer<?>>)field.get(null);
        for(String name : new String[]{"air","stone","dirt","bedrock"}) {
            var tag = TagParser.parseTag("{palette:[{Name:\"minecraft:"+name+"\"}]}");
            var vanilla = codec.parse(NbtOps.INSTANCE,tag).result().orElseThrow();
            if ("air".equals(name)) {
                var bean = (com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
                long id = Thread.currentThread().getId();
                for (int pass=0;pass<2;pass++) {
                    long start=bean.getThreadAllocatedBytes(id);
                    for(int i=0;i<10000;i++) sink=codec.parse(NbtOps.INSTANCE,tag).result().orElseThrow();
                    long middle=bean.getThreadAllocatedBytes(id);
                    for(int i=0;i<10000;i++) sink=com.mojang.serialization.DataResult.success(UniformSectionRead.decode(tag)).result().orElseThrow();
                    long end=bean.getThreadAllocatedBytes(id);
                    if(pass==1) System.out.printf("air allocation bytes/section %.1f -> %.1f%n",(middle-start)/10000.0,(end-middle)/10000.0);
                }
            }
            var a = UniformSectionRead.decode(tag);
            var b = UniformSectionRead.decode(tag);
            ok(a != null && a != b);
            for(int i=0;i<4096;i++) ok(a.get(i&15,i>>8,i>>4&15)==vanilla.get(i&15,i>>8,i>>4&15));
            a.getAndSet(1,2,3,Blocks.GLASS.defaultBlockState());
            ok(b.get(1,2,3)==vanilla.get(1,2,3));
            ok(codec.encodeStart(NbtOps.INSTANCE,b).result().orElseThrow().equals(tag));
        }
        for(String t:new String[]{"{}","{palette:[]}","{palette:[{Name:'minecraft:air'}],data:[L;0L]}",
                "{palette:[{Name:'minecraft:air',Properties:{}}]}","{palette:[{Name:'minecraft:water'}]}",
                "{palette:[{Name:'mod:air'}]}","{palette:[{Name:'minecraft:air'},{Name:'minecraft:stone'}]}",
                "{palette:[1]}","{palette:[{}]}"}) ok(UniformSectionRead.decode(TagParser.parseTag(t))==null);
        System.out.println("PASS 16384 states, fresh containers, write-back and nine fallbacks");
    }
}
