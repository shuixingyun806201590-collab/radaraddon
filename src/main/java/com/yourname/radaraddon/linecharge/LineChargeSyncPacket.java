package com.yourname.radaraddon.linecharge;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** S2C snapshot of one line charge (or its removal): control points and timing, never per-particle data. */
public final class LineChargeSyncPacket {
    public final boolean remove;
    public final UUID id;
    public final double ox,oy,oz;
    public final float dx,dz;
    public final long fireTick,detonateTick,fadeTick;
    public final byte state,cut;
    public final float probedTo,end;
    /** UR77-3: launch climb (tan of the rocket's world elevation). */
    public final float climb;
    public final float[] a,y;

    public LineChargeSyncPacket(boolean remove,UUID id,double ox,double oy,double oz,float dx,float dz,long fireTick,long detonateTick,long fadeTick,
                                byte state,byte cut,float probedTo,float end,float climb,float[] a,float[] y){
        this.remove=remove;this.id=id;this.ox=ox;this.oy=oy;this.oz=oz;this.dx=dx;this.dz=dz;this.fireTick=fireTick;this.detonateTick=detonateTick;this.fadeTick=fadeTick;
        this.state=state;this.cut=cut;this.probedTo=probedTo;this.end=end;this.climb=climb;this.a=a;this.y=y;
    }
    public static LineChargeSyncPacket of(LineChargeLine l){
        float[] a=new float[l.points],y=new float[l.points];
        for(int i=0;i<l.points;i++){a[i]=(float)l.pa[i];y[i]=(float)(l.py[i]-l.oy);}
        return new LineChargeSyncPacket(false,l.id,l.ox,l.oy,l.oz,(float)l.dx,(float)l.dz,l.fireTick,l.detonateTick,l.fadeTick,(byte)l.state,(byte)l.cut,(float)l.probedTo,(float)l.end,(float)l.climb,a,y);
    }
    public static LineChargeSyncPacket removal(UUID id){
        return new LineChargeSyncPacket(true,id,0,0,0,0,0,0,0,0,(byte)0,(byte)0,0,0,0,new float[0],new float[0]);
    }
    public static void encode(LineChargeSyncPacket m,FriendlyByteBuf b){
        b.writeBoolean(m.remove);b.writeUUID(m.id);
        if(m.remove)return;
        b.writeDouble(m.ox);b.writeDouble(m.oy);b.writeDouble(m.oz);b.writeFloat(m.dx);b.writeFloat(m.dz);
        b.writeLong(m.fireTick);b.writeLong(m.detonateTick);b.writeLong(m.fadeTick);b.writeByte(m.state);b.writeByte(m.cut);b.writeFloat(m.probedTo);b.writeFloat(m.end);b.writeFloat(m.climb);
        b.writeByte(m.a.length);
        for(int i=0;i<m.a.length;i++){b.writeFloat(m.a[i]);b.writeFloat(m.y[i]);}
    }
    public static LineChargeSyncPacket decode(FriendlyByteBuf b){
        boolean remove=b.readBoolean();UUID id=b.readUUID();
        if(remove)return removal(id);
        double ox=b.readDouble(),oy=b.readDouble(),oz=b.readDouble();float dx=b.readFloat(),dz=b.readFloat();
        long fire=b.readLong(),blast=b.readLong(),fade=b.readLong();byte state=b.readByte(),cut=b.readByte();float probed=b.readFloat(),end=b.readFloat(),climb=b.readFloat();
        int n=b.readUnsignedByte();
        if(n>LineChargeGeometry.MAX_POINTS)throw new IllegalArgumentException("line charge points "+n);
        float[] a=new float[n],y=new float[n];
        for(int i=0;i<n;i++){a[i]=b.readFloat();y[i]=b.readFloat();}
        return new LineChargeSyncPacket(false,id,ox,oy,oz,dx,dz,fire,blast,fade,state,cut,probed,end,climb,a,y);
    }
    public static void handle(LineChargeSyncPacket m,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->com.yourname.radaraddon.network.SafeClientDispatch.run(LineChargeNetwork.CLIENT_HOOKS,"sync",LineChargeSyncPacket.class,m));
        ctx.get().setPacketHandled(true);
    }
}
