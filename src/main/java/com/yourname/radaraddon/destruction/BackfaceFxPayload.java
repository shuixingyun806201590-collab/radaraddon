package com.yourname.radaraddon.destruction;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Backface effect broadcast: everything the client needs to play it in the right frame. Positions and direction are
 * in the domain's own coordinates (ship-local for a ship, world for terrain; shipId 0 = terrain). Pure record so the
 * byte layout is tested without Minecraft; the network packet only wraps it.
 */
public record BackfaceFxPayload(String dimension,long shipId,double bx,double by,double bz,
                                double dx,double dy,double dz,float radius,float power,long seed) {
    public static final int MAX_DIMENSION_BYTES=256;
    public void write(ByteBuffer out){
        byte[] dim=dimension.getBytes(StandardCharsets.UTF_8);
        if(dim.length>MAX_DIMENSION_BYTES)throw new IllegalArgumentException("dimension id too long");
        out.putShort((short)dim.length);out.put(dim);
        out.putLong(shipId);
        out.putDouble(bx);out.putDouble(by);out.putDouble(bz);
        out.putDouble(dx);out.putDouble(dy);out.putDouble(dz);
        out.putFloat(radius);out.putFloat(power);out.putLong(seed);
    }
    public static BackfaceFxPayload read(ByteBuffer in){
        int n=in.getShort()&0xffff;
        if(n>MAX_DIMENSION_BYTES)throw new IllegalArgumentException("dimension id too long");
        byte[] dim=new byte[n];in.get(dim);
        return new BackfaceFxPayload(new String(dim,StandardCharsets.UTF_8),in.getLong(),
            in.getDouble(),in.getDouble(),in.getDouble(),in.getDouble(),in.getDouble(),in.getDouble(),
            in.getFloat(),in.getFloat(),in.getLong());
    }
    /** Upper bound of the encoded size, for the network buffer. */
    public int size(){return 2+dimension.getBytes(StandardCharsets.UTF_8).length+8+6*8+4+4+8;}
    public boolean finite(){
        return Double.isFinite(bx)&&Double.isFinite(by)&&Double.isFinite(bz)&&Double.isFinite(dx)&&Double.isFinite(dy)
            &&Double.isFinite(dz)&&Float.isFinite(radius)&&Float.isFinite(power)&&radius>0&&radius<=6.01f;
    }
}
