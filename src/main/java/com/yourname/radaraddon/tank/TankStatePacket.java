package com.yourname.radaraddon.tank;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Snapshot for just the mounted player. World seat stays double precision. Sight offsets are relative to it. */
public record TankStatePacket(int token, int entityId, long ship, Vec3 seat, Vec3 optic, Vec3 panorama,
        Vec3 muzzle, Vec3 bore, float hullYaw, float turretYaw, float turretDps, float speed, float throttle,
        int gear, int leftTracks, int rightTracks, int caliber, int chamber, int selected, int remaining,
        float progress, float reloadSeconds, float heat, float range, float lead, int laseSeq,
        boolean damaged, boolean limited, boolean hasPanorama, boolean hasSecondary, boolean horizontalCannon, int racks, int wheels,
        List<TankWeaponEntry> primaryWeapons, List<TankWeaponEntry> secondaryWeapons,
        int primaryIdx, int secondaryIdx, String loadedShell,Vec3 chasePivot,float chaseRadius,int coolingPercent) {
    public TankStatePacket(int token, int entityId, long ship, Vec3 seat, Vec3 optic, Vec3 panorama,
            Vec3 muzzle, Vec3 bore, float hullYaw, float turretYaw, float turretDps, float speed, float throttle,
            int gear, int leftTracks, int rightTracks, int caliber, int chamber, int selected, int remaining,
            float progress, float reloadSeconds, float heat, float range, float lead, int laseSeq,
            boolean damaged, boolean limited, boolean hasPanorama, boolean hasSecondary, boolean horizontalCannon, int racks, int wheels) {
        this(token, entityId, ship, seat, optic, panorama, muzzle, bore, hullYaw, turretYaw, turretDps, speed, throttle,
                gear, leftTracks, rightTracks, caliber, chamber, selected, remaining, progress, reloadSeconds, heat,
                range, lead, laseSeq, damaged, limited, hasPanorama, hasSecondary, horizontalCannon, racks, wheels,
                List.of(), List.of(), 0, 0, "",seat,0,0);
    }
    static TankStatePacket closed(int id) {
        return new TankStatePacket(0,id,0,Vec3.ZERO,Vec3.ZERO,Vec3.ZERO,Vec3.ZERO,Vec3.ZERO,
                0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,false,false,false,false,false,0,0,
                List.of(),List.of(),0,0,"",Vec3.ZERO,0,0);
    }
    private static void vector(FriendlyByteBuf b,Vec3 v) {
        b.writeFloat((float)v.x).writeFloat((float)v.y).writeFloat((float)v.z);
    }
    private static Vec3 vector(FriendlyByteBuf b) {
        return new Vec3(b.readFloat(),b.readFloat(),b.readFloat());
    }
    private static void writeWeapons(FriendlyByteBuf b, List<TankWeaponEntry> list) {
        int n = list == null ? 0 : Math.min(16, list.size());
        b.writeVarInt(n);
        for (int i = 0; i < n; i++) TankWeaponEntry.encode(list.get(i), b);
    }
    private static List<TankWeaponEntry> readWeapons(FriendlyByteBuf b) {
        int n = b.readVarInt();
        if (n < 0 || n > 16) throw new IllegalArgumentException("weapon count");
        List<TankWeaponEntry> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(TankWeaponEntry.decode(b));
        return list;
    }
    public static void encode(TankStatePacket p,FriendlyByteBuf b) {
        b.writeInt(p.token);
        b.writeVarInt(p.entityId);
        if(p.token==0) return;
        b.writeVarLong(p.ship);
        b.writeByte((p.damaged?1:0)|(p.limited?2:0)|(p.hasPanorama?4:0)|(p.hasSecondary?8:0)|(p.horizontalCannon?16:0));
        b.writeDouble(p.seat.x).writeDouble(p.seat.y).writeDouble(p.seat.z);
        vector(b,p.optic.subtract(p.seat));
        if (p.hasPanorama) vector(b,p.panorama.subtract(p.seat));
        vector(b,p.muzzle.subtract(p.seat));
        vector(b,p.bore);
        b.writeFloat(p.hullYaw).writeFloat(p.turretYaw).writeFloat(p.turretDps).writeFloat(p.speed);
        b.writeByte(Math.round(p.throttle*127)).writeByte(p.gear).writeByte(p.leftTracks).writeByte(p.rightTracks)
                .writeByte(p.caliber).writeByte((p.chamber<<4)|p.selected);
        b.writeVarInt(p.remaining);
        b.writeByte(Math.round(p.progress*255)).writeFloat(p.reloadSeconds).writeByte(Math.round(p.heat*255))
                .writeFloat(p.range).writeFloat(p.lead);
        b.writeVarInt(p.laseSeq);
        b.writeVarInt(p.racks);
        b.writeVarInt(p.wheels);
        writeWeapons(b, p.primaryWeapons);
        writeWeapons(b, p.secondaryWeapons);
        b.writeByte(p.primaryIdx & 0xFF);
        b.writeByte(p.secondaryIdx & 0xFF);
        b.writeUtf(p.loadedShell == null ? "" : p.loadedShell, 32);
        vector(b,p.chasePivot.subtract(p.seat));b.writeFloat(p.chaseRadius).writeByte(p.coolingPercent);
    }
    public static TankStatePacket decode(FriendlyByteBuf b) {
        int token=b.readInt(), id=b.readVarInt();
        if(token==0) return closed(id);
        long ship=b.readVarLong();
        int flags=b.readUnsignedByte();
        Vec3 seat=new Vec3(b.readDouble(),b.readDouble(),b.readDouble()), optic=vector(b).add(seat);
        Vec3 panorama=(flags&4)!=0?vector(b).add(seat):optic;
        Vec3 muzzle=vector(b).add(seat), bore=vector(b);
        float hull=b.readFloat(), turret=b.readFloat(), rate=b.readFloat(), speed=b.readFloat(), throttle=b.readByte()/127f;
        int gear=b.readByte(), left=b.readUnsignedByte(), right=b.readUnsignedByte(), caliber=b.readUnsignedByte(), ammo=b.readUnsignedByte();
        int rem=b.readVarInt();
        float prog=b.readUnsignedByte()/255f, relSec=b.readFloat(), heat=b.readUnsignedByte()/255f, range=b.readFloat(), lead=b.readFloat();
        int lase=b.readVarInt(), racks=b.readVarInt(), wheels=b.readVarInt();
        var prim=readWeapons(b);
        var sec=readWeapons(b);
        int pIdx=b.readUnsignedByte(), sIdx=b.readUnsignedByte();
        String shell=b.readUtf(32);
        return new TankStatePacket(token,id,ship,seat,optic,panorama,muzzle,bore,hull,turret,rate,speed,throttle,
                gear,left,right,caliber,ammo>>4,ammo&15,rem,prog,relSec,heat,range,lead,lase,(flags&1)!=0,(flags&2)!=0,
                (flags&4)!=0,(flags&8)!=0,(flags&16)!=0,racks,wheels,prim,sec,pIdx,sIdx,shell,seat.add(vector(b)),b.readFloat(),b.readUnsignedByte());
    }
    public static void handle(TankStatePacket p,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        if (ctx.getDirection().getReceptionSide().isClient())
            ctx.enqueueWork(()->com.yourname.radaraddon.tank.client.TankSeatClient.receive(p));
        ctx.setPacketHandled(true);
    }
}
