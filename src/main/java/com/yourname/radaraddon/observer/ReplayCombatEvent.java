package com.yourname.radaraddon.observer;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.UUID;

/** One server observation. Time is relative in a file, server-tick milliseconds on the feed. */
public record ReplayCombatEvent(long timeMillis, int kind, String sensorKey, long sourceShip, long targetShip,
                                UUID munition, double sourceX, double sourceY, double sourceZ, double x, double y, double z) {
    public static final int LOCK=1, UNLOCK=2, HIT=3, DESTROYED=4;
    public static final int MAX_EVENTS=8192, COST=384, MAX_SENSOR=96;
    public ReplayCombatEvent {
        boolean radar=kind==LOCK || kind==UNLOCK;
        if(timeMillis<0 || kind<LOCK || kind>DESTROYED || sourceShip<0 || targetShip<=0 || sensorKey==null
                || sensorKey.length()>MAX_SENSOR || (radar ? sensorKey.isEmpty() || munition!=null : !sensorKey.isEmpty())
                || kind==HIT && munition==null || !coordinate(sourceX)||!coordinate(sourceY)||!coordinate(sourceZ)
                || !coordinate(x)||!coordinate(y)||!coordinate(z))throw new IllegalArgumentException("invalid replay combat event");
        for(int i=0;i<sensorKey.length();i++)if(sensorKey.charAt(i)<33||sensorKey.charAt(i)>126)
            throw new IllegalArgumentException("invalid radar source key");
    }
    private static boolean coordinate(double v){return Math.abs(v)<=30_000_000;}
    public ReplayCombatEvent at(long time,int type) {
        return new ReplayCombatEvent(time,type,sensorKey,sourceShip,targetShip,munition,sourceX,sourceY,sourceZ,x,y,z);
    }
    public void write(DataOutput out)throws IOException {
        out.writeLong(timeMillis);out.writeByte(kind);out.writeByte(sensorKey.length());out.writeBytes(sensorKey);
        out.writeLong(sourceShip);out.writeLong(targetShip);out.writeBoolean(munition!=null);
        if(munition!=null){out.writeLong(munition.getMostSignificantBits());out.writeLong(munition.getLeastSignificantBits());}
        out.writeDouble(sourceX);out.writeDouble(sourceY);out.writeDouble(sourceZ);out.writeDouble(x);out.writeDouble(y);out.writeDouble(z);
    }
    public static ReplayCombatEvent read(DataInput in)throws IOException {
        long time=in.readLong();int kind=in.readUnsignedByte(),size=in.readUnsignedByte();
        if(size>MAX_SENSOR)throw new IOException("雷达来源长度越界");
        byte[] label=new byte[size];in.readFully(label);
        long source=in.readLong(),target=in.readLong();UUID shot=in.readBoolean()?new UUID(in.readLong(),in.readLong()):null;
        try{return new ReplayCombatEvent(time,kind,new String(label,java.nio.charset.StandardCharsets.US_ASCII),source,target,shot,
                in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble());}
        catch(IllegalArgumentException bad){throw new IOException("战斗事件无效",bad);}
    }
}
