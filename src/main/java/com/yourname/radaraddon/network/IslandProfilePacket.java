package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vs2.IslandProfileRow;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public record IslandProfilePacket(boolean open, long focus, String summary, String policy, String experiment,
                                  List<IslandProfileRow> rows,long traceId,String trace) {
    public IslandProfilePacket(boolean open,long focus,String summary,String policy,String experiment,List<IslandProfileRow> rows) {
        this(open,focus,summary,policy,experiment,rows,0,"");
    }
    public boolean send(ServerPlayer player) { return IslandProfileChannel.send(player,this); }
    private static void text(FriendlyByteBuf b,String s) { b.writeUtf(s.substring(0,Math.min(s.length(),240)),240); }
    public static void encode(IslandProfilePacket p,FriendlyByteBuf b) {
        b.writeBoolean(p.open); b.writeLong(p.focus);
        text(b,p.summary); text(b,p.policy); text(b,p.experiment);
        b.writeLong(p.traceId); b.writeUtf(p.trace.substring(0,Math.min(2048,p.trace.length())),2048);
        b.writeVarInt(p.rows.size());
        for (var r:p.rows) {
            b.writeLong(r.id());
            text(b,r.name()); text(b,r.location()); text(b,r.structure());
            text(b,r.membership()); text(b,r.change()); text(b,r.controller());
            b.writeLongArray(r.group());
            b.writeVarInt(r.history().length);
            for(float v:r.history()) b.writeFloat(v);
            b.writeFloat(r.meanMs()); b.writeFloat(r.peakMs()); b.writeFloat(r.javaMs());
            b.writeInt(r.calls()); b.writeLong(r.forces()); b.writeLong(r.torques());
            b.writeInt(r.samples()); b.writeInt(r.solo());
        }
    }
    public static IslandProfilePacket decode(FriendlyByteBuf b) {
        boolean open=b.readBoolean(); long focus=b.readLong();
        String summary=b.readUtf(240),policy=b.readUtf(240),experiment=b.readUtf(240);
        long traceId=b.readLong(); String trace=b.readUtf(2048);
        int size=b.readVarInt();
        if(size<0 || size>48) throw new IllegalArgumentException("profile rows");
        var rows=new ArrayList<IslandProfileRow>(size);
        for(int i=0;i<size;i++) {
            long id=b.readLong();
            String name=b.readUtf(240),loc=b.readUtf(240),structure=b.readUtf(240),members=b.readUtf(240),
                    change=b.readUtf(240),controller=b.readUtf(240);
            long[] group=b.readLongArray(null,32);
            int n=b.readVarInt();
            if(n<0 || n>120) throw new IllegalArgumentException("profile history");
            float[] values=new float[n];
            for(int j=0;j<n;j++) values[j]=b.readFloat();
            rows.add(new IslandProfileRow(id,name,loc,structure,members,change,controller,group,values,
                b.readFloat(),b.readFloat(),b.readFloat(),b.readInt(),b.readLong(),b.readLong(),b.readInt(),b.readInt()));
        }
        return new IslandProfilePacket(open,focus,summary,policy,experiment,rows,traceId,trace);
    }
}
