package com.yourname.radaraddon.linecharge;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C pure display event of one line-charge detonation: control points, seed and start tick, sent once.
 * Damage and blocks are settled on the server (LineChargeRun); this never calls WeaponSpectacle / WariumBlastFx.
 */
public final class LineChargeBlastPacket {
    public final UUID id;
    public final long seed,detonateTick;
    public final double ox,oy,oz;
    public final float dx,dz,end;
    public final float[] a,y;
    public LineChargeBlastPacket(UUID id,long seed,long detonateTick,double ox,double oy,double oz,float dx,float dz,float end,float[] a,float[] y){
        this.id=id;this.seed=seed;this.detonateTick=detonateTick;this.ox=ox;this.oy=oy;this.oz=oz;this.dx=dx;this.dz=dz;this.end=end;this.a=a;this.y=y;
    }
    public static LineChargeBlastPacket of(LineChargeLine l){
        LineChargeSyncPacket s=LineChargeSyncPacket.of(l);
        return new LineChargeBlastPacket(l.id,l.seed,l.detonateTick,l.ox,l.oy,l.oz,(float)l.dx,(float)l.dz,(float)l.end,s.a,s.y);
    }
    public static void encode(LineChargeBlastPacket m,FriendlyByteBuf b){
        b.writeUUID(m.id);b.writeLong(m.seed);b.writeLong(m.detonateTick);
        b.writeDouble(m.ox);b.writeDouble(m.oy);b.writeDouble(m.oz);b.writeFloat(m.dx);b.writeFloat(m.dz);b.writeFloat(m.end);
        b.writeByte(m.a.length);
        for(int i=0;i<m.a.length;i++){b.writeFloat(m.a[i]);b.writeFloat(m.y[i]);}
    }
    public static LineChargeBlastPacket decode(FriendlyByteBuf b){
        UUID id=b.readUUID();long seed=b.readLong(),tick=b.readLong();
        double ox=b.readDouble(),oy=b.readDouble(),oz=b.readDouble();float dx=b.readFloat(),dz=b.readFloat(),end=b.readFloat();
        int n=b.readUnsignedByte();
        if(n>LineChargeGeometry.MAX_POINTS)throw new IllegalArgumentException("line charge points "+n);
        float[] a=new float[n],y=new float[n];
        for(int i=0;i<n;i++){a[i]=b.readFloat();y[i]=b.readFloat();}
        return new LineChargeBlastPacket(id,seed,tick,ox,oy,oz,dx,dz,end,a,y);
    }
    public static void handle(LineChargeBlastPacket m,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->com.yourname.radaraddon.network.SafeClientDispatch.run(LineChargeNetwork.CLIENT_HOOKS,"blast",LineChargeBlastPacket.class,m));
        ctx.get().setPacketHandled(true);
    }
}
