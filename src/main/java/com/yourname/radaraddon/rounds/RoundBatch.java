package com.yourname.radaraddon.rounds;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** One ordered stream per viewer. A complete segment allows entering range mid-flight
 * and a final segment even if spawn and removal happened within a single tick. */
public final class RoundBatch {
    public static final int MAX=256, FLAK=1, TRACER=2, LAST=4;
    public final ResourceLocation dimension;
    public final int[] ids;
    public final byte[] flags;
    public final double[] xyz;
    public final float[] step;
    public int count;

    public RoundBatch(ResourceLocation dimension,int capacity) {
        if (capacity<=0 || capacity>MAX) throw new IllegalArgumentException("round batch count");
        this.dimension=dimension;
        ids=new int[capacity]; flags=new byte[capacity];
        xyz=new double[capacity*3]; step=new float[capacity*3];
    }

    public void add(int id,int kind,double x,double y,double z,double dx,double dy,double dz) {
        int i=count++, p=3*i;
        ids[i]=id; flags[i]=(byte)kind;
        xyz[p]=x; xyz[p+1]=y; xyz[p+2]=z;
        step[p]=(float)dx; step[p+1]=(float)dy; step[p+2]=(float)dz;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dimension);
        buf.writeVarInt(count);
        for (int i=0;i<count;i++) {
            buf.writeVarInt(ids[i]);
            buf.writeByte(flags[i]);
            for (int p=3*i;p<3*i+3;p++) buf.writeDouble(xyz[p]);
            for (int p=3*i;p<3*i+3;p++) buf.writeFloat(step[p]);
        }
    }
    public static RoundBatch decode(FriendlyByteBuf buf) {
        ResourceLocation dimension=buf.readResourceLocation();
        int size=buf.readVarInt();
        RoundBatch b=new RoundBatch(dimension,size);
        for (int i=0;i<size;i++) {
            int id=buf.readVarInt(), flags=buf.readUnsignedByte();
            double x=buf.readDouble(), y=buf.readDouble(), z=buf.readDouble();
            float dx=buf.readFloat(), dy=buf.readFloat(), dz=buf.readFloat();
            if (flags>7 || !Double.isFinite(x+y+z) || !Float.isFinite(dx+dy+dz))
                throw new IllegalArgumentException("invalid visual round");
            b.add(id,flags,x,y,z,dx,dy,dz);
        }
        return b;
    }
}
