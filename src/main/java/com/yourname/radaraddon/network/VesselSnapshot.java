package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vessel.VesselCells;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

/** An empty snapshot retires a part, or the whole vessel for part zero. */
public record VesselSnapshot(long ship, int part, int x, int y, int z, long yardSig, long revision,
                             float sx, float sy, float sz, VesselCells cells) {
    public static VesselSnapshot remove(long ship,int part) {
        return new VesselSnapshot(ship,part,0,0,0,0,0,1,1,1,null);
    }
    static void encode(VesselSnapshot p,FriendlyByteBuf b) {
        b.writeLong(p.ship);
        b.writeVarInt(p.part);
        VesselCells c=p.cells;
        b.writeVarInt(c==null ? 0 : c.positions().length);
        if (c==null) return;
        b.writeInt(p.x).writeInt(p.y).writeInt(p.z).writeLong(p.yardSig).writeLong(p.revision)
                .writeFloat(p.sx).writeFloat(p.sy).writeFloat(p.sz);
        for (int i=0;i<c.positions().length;i++)
            b.writeInt(c.positions()[i]).writeInt(c.materials()[i]).writeByte(c.effects()[i]);
    }
    static VesselSnapshot decode(FriendlyByteBuf b) {
        long id=b.readLong();
        int part=b.readVarInt(), n=b.readVarInt();
        if (n==0) return remove(id,part);
        if (n<0 || n>VesselCells.LIMIT || b.readableBytes()!=40+9*n)
            throw new DecoderException("Invalid vessel snapshot size");
        int x=b.readInt(),y=b.readInt(),z=b.readInt();
        long sig=b.readLong(),rev=b.readLong();
        float sx=b.readFloat(),sy=b.readFloat(),sz=b.readFloat();
        if (!(sx>0 && sy>0 && sz>0 && Float.isFinite(sx+sy+sz)))
            throw new DecoderException("Invalid vessel scale");
        var cells=new VesselCells(new int[n],new int[n],new byte[n]);
        for(int i=0;i<n;i++) {
            int k=b.readInt();
            if ((k>>>30)!=0) throw new DecoderException("Invalid vessel cell");
            cells.positions()[i]=k;
            cells.materials()[i]=b.readInt();
            cells.effects()[i]=b.readByte();
        }
        return new VesselSnapshot(id,part,x,y,z,sig,rev,sx,sy,sz,cells);
    }
}
