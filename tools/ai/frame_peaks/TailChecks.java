package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.world.LevelMetadataGzip;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.*;

public final class TailChecks {
    private static byte[] plain(File file) throws Exception {
        try (var gzip = new GZIPInputStream(new FileInputStream(file))) { return gzip.readAllBytes(); }
    }

    private static void metadata(Path dir) throws Exception {
        File slow=Files.createTempFile(dir,"original",".dat").toFile();
        File fast=Files.createTempFile(dir,"quick",".dat").toFile();
        try {
            CompoundTag root = new CompoundTag();
            ListTag list = new ListTag();
            root.put("dimensions",list);
            for(int i=0;i<20000;i++){
                var e=new CompoundTag();
                e.putLong("key",i*1313131L);
                e.putString("dimension","minecraft:overworld"+(i%17)+"\u0000\u6d77\u7334");
                e.putIntArray("coordinates",new int[]{i,i*i,-i});
                list.add(e);
            }
            var random=new byte[600000];
            new Random(42).nextBytes(random);
            root.putByteArray("random",random);
            long[] a=new long[7], b=new long[7];
            for(int i=0;i<8;i++){
                long start=System.nanoTime();
                NbtIo.writeCompressed(root,slow);
                long mid=System.nanoTime();
                LevelMetadataGzip.write(root,fast);
                long end=System.nanoTime();
                if(i>0) { a[i-1]=mid-start; b[i-1]=end-mid; }
            }
            assert Arrays.equals(plain(slow),plain(fast));
            assert NbtIo.readCompressed(fast).equals(root);
            try { LevelMetadataGzip.write(root,dir.toFile()); throw new AssertionError("failure suppressed"); }
            catch (IOException expected) {}
            Arrays.sort(a);Arrays.sort(b);
            System.out.printf(Locale.ROOT,"PASS gzip round trip and write failure, synthetic %d bytes median %.2f -> %.2f ms, sizes %d -> %d%n",
                    plain(slow).length,a[3]/1e6,b[3]/1e6,slow.length(),fast.length());
        } finally { Files.deleteIfExists(slow.toPath()); Files.deleteIfExists(fast.toPath()); }
    }

    public static void main(String[] args) throws Exception {
        assert !DhGroundStallSampler.lightBudget(99_999_999L,0,0);
        assert DhGroundStallSampler.lightBudget(100_000_000L,63,1);
        assert !DhGroundStallSampler.lightBudget(101_000_000L,64,1);
        assert !DhGroundStallSampler.lightBudget(101_000_000L,1,2);
        Random r=new Random(100);
        StringBuilder out=new StringBuilder();
        for (int i=0;i<50000;i++){
            long ns=i<10000 ? i-5000 : r.nextLong(3_600_000_000_000L);
            out.setLength(0);
            FrameDecimals.millis(out,ns);
            assert out.toString().equals(String.format(Locale.ROOT,"%.3f",ns/1e6)) : ns;
            out.setLength(0);
            FrameDecimals.thousandths(out,ns);
            assert out.toString().equals(String.format(Locale.ROOT,"%.3f",ns/1e3)) : ns;
        }
        System.out.println("PASS 100000 CSV fields and sampler limits");
        metadata(Path.of(args[0]));
    }
}
