package com.yourname.radaraddon.gps;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.UUID;
import java.util.zip.*;

/** Strict v7 reader/v8 writer shared by live GPS and offline replay. No Minecraft or GPU classes. */
public final class GpsTileCodec {
    public static final int VERSION=8, MAX_COMPRESSED_BYTES=1024*1024;
    private static final int MAGIC=0x5241574d;
    private GpsTileCodec(){}

    public static GpsTileData read(Path file,int lod,int rx,int rz)throws IOException {
        if(!GpsTileData.coordinates(lod,rx,rz))throw new IOException("GPS tile coordinates outside world");
        if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return null;
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(file)
                ||Files.size(file)>MAX_COMPRESSED_BYTES)throw new IOException("GPS cache is not a bounded regular file");
        CRC32 checksum=new CRC32();
        try(var raw=new BufferedInputStream(Files.newInputStream(file));
            var inflated=new InflaterInputStream(raw);
            var checked=new CheckedInputStream(new BufferedInputStream(inflated,16384),checksum);
            var in=new DataInputStream(checked)) {
            if(in.readInt()!=MAGIC)throw new IOException("GPS cache magic mismatch");
            int version=in.readUnsignedByte();
            if(version!=7&&version!=VERSION)throw new IOException("Unsupported GPS cache version "+version);
            if(in.readUnsignedByte()!=lod||in.readInt()!=rx||in.readInt()!=rz)throw new IOException("GPS cache coordinate mismatch");
            long[] mask=new long[4];for(int i=0;i<4;i++)mask[i]=in.readLong();
            int[] colors=new int[GpsTileData.PIXELS];for(int i=0;i<colors.length;i++)colors[i]=in.readInt();
            short[] heights=new short[colors.length];Arrays.fill(heights,GpsTileData.UNKNOWN_HEIGHT);
            if(version>=8||lod==0)for(int i=0;i<heights.length;i++)heights[i]=in.readShort();
            byte[] quality=new byte[colors.length];
            if(version>=8) {
                in.readFully(quality);
                long expected=checksum.getValue();
                if(Integer.toUnsignedLong(in.readInt())!=expected)throw new IOException("GPS cache payload CRC mismatch");
            } else {
                for(int i=0;i<colors.length;i++) {
                    if(GpsTileData.blank(colors[i])){heights[i]=GpsTileData.UNKNOWN_HEIGHT;continue;}
                    int chunk=((i/256)>>4)*16+((i%256)>>4);
                    quality[i]=lod==0&&(mask[chunk>>6]&(1L<<(chunk&63)))!=0?GpsTileData.OBSERVED:GpsTileData.LEGACY;
                }
            }
            // Reading EOF verifies the deflate Adler trailer; an expansion beyond the fixed schema is rejected after one byte.
            if(in.read()!=-1)throw new IOException("GPS cache has excess payload");
            // The old dedicated-server preview used an uninitialised client grass colormap
            // and stored opaque black as land. Drop only that seed colour at every disk LOD.
            for(int i=0;i<colors.length;i++)if(quality[i]==GpsTileData.SEED&&colors[i]==0xff000000){
                colors[i]=GpsTileData.BLANK;quality[i]=GpsTileData.UNKNOWN;heights[i]=GpsTileData.UNKNOWN_HEIGHT;
            }
            GpsTileData data=GpsTileData.takeDecoded(lod,rx,rz,colors,heights,quality,mask);validate(data);return data;
        } catch(IllegalArgumentException e){throw new IOException("Invalid GPS tile",e);}
    }

    public static void validate(GpsTileData data)throws IOException {
        if(data==null||!GpsTileData.coordinates(data.lod(),data.rx(),data.rz()))throw new IOException("GPS tile coordinates outside world");
        for(int i=0;i<GpsTileData.PIXELS;i++) {
            int q=data.quality()[i];
            if(q<0||q>GpsTileData.OBSERVED)throw new IOException("GPS quality outside supported range");
            if(q>0&&GpsTileData.blank(data.colors()[i]))throw new IOException("GPS known pixel is blank");
            if(q==0&&data.heights()[i]!=GpsTileData.UNKNOWN_HEIGHT)throw new IOException("GPS unknown pixel has a height");
        }
    }

    /** Fresh same-quality observations win, but incomplete snapshots cannot erase older known pixels. */
    public static GpsTileData merge(GpsTileData old,GpsTileData fresh) {
        if(old==null)return fresh;
        if(old.lod()!=fresh.lod()||old.rx()!=fresh.rx()||old.rz()!=fresh.rz())throw new IllegalArgumentException("GPS merge key mismatch");
        // The public constructor already owns a defensive copy. Complete it
        // here, before publication, keeping both caller-owned snapshots untouched.
        GpsTileData merged=new GpsTileData(fresh.lod(),fresh.rx(),fresh.rz(),fresh.colors(),fresh.heights(),fresh.quality(),fresh.chunkMask());
        fillMissing(old,merged);
        return merged;
    }

    // Only the unpublished destination may be mutated.
    static void fillMissing(GpsTileData old,GpsTileData merged) {
        if(old.lod()!=merged.lod()||old.rx()!=merged.rx()||old.rz()!=merged.rz())throw new IllegalArgumentException("GPS merge key mismatch");
        int[] c=merged.colors();short[] h=merged.heights();byte[] q=merged.quality();long[] mask=merged.chunkMask();
        for(int i=0;i<c.length;i++)if(old.quality()[i]>q[i]){c[i]=old.colors()[i];h[i]=old.heights()[i];q[i]=old.quality()[i];}
        for(int i=0;i<4;i++)mask[i]|=old.chunkMask()[i];
    }

    /** Invalid existing cache is preserved. Temp files are published only after a complete CRC protected payload. */
    public static void write(Path file,GpsTileData fresh)throws IOException {
        validate(fresh);
        Path target=file.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());
        // The disk tile has just been read into private arrays. Merge into them
        // in place, leaving the queued snapshot untouched for reads and retries.
        GpsTileData data=read(target,fresh.lod(),fresh.rx(),fresh.rz());
        if(data==null)data=fresh;
        else {
            int[] c=data.colors();short[] h=data.heights();byte[] q=data.quality();
            for(int i=0;i<c.length;i++)if(fresh.quality()[i]>=q[i]){
                c[i]=fresh.colors()[i];h[i]=fresh.heights()[i];q[i]=fresh.quality()[i];
            }
            for(int i=0;i<4;i++)data.chunkMask()[i]|=fresh.chunkMask()[i];
        }
        Path tmp=target.resolveSibling(target.getFileName()+"."+UUID.randomUUID()+".tmp");
        try {
            CRC32 checksum=new CRC32();
            try(var raw=new BufferedOutputStream(Files.newOutputStream(tmp,StandardOpenOption.CREATE_NEW));
                var compressed=new DeflaterOutputStream(raw);
                var checked=new CheckedOutputStream(new BufferedOutputStream(compressed,16384),checksum);
                var out=new DataOutputStream(checked)) {
                out.writeInt(MAGIC);out.writeByte(VERSION);out.writeByte(data.lod());out.writeInt(data.rx());out.writeInt(data.rz());
                for(long n:data.chunkMask())out.writeLong(n);
                for(int n:data.colors())out.writeInt(n);
                for(short n:data.heights())out.writeShort(n);
                out.write(data.quality());
                out.writeInt((int)checksum.getValue());
            }
            if(Files.size(tmp)>MAX_COMPRESSED_BYTES)throw new IOException("GPS encoded tile exceeds size limit");
            Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
}
