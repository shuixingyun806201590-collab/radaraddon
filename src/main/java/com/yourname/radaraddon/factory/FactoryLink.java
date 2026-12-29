package com.yourname.radaraddon.factory;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Server thread bridge. Install endpoints from common setup. No client classes on either side.
 * All snapshots are bounded, reader-specific copies. Never load chunks to serve a query.
 * Position fields are BlockPos.asLong, map coordinates (x,z) in overworld space.
 */
public final class FactoryLink {
    private FactoryLink() {}
    public interface Backend {
        /** bases:list of {id:string,name:string,pos:long,x:int,z:int,sea:bool,barracks:bool,airport:bool,
         * materials:int,fuel:int,ready:bool,reason:string}. Only owned rear bases. */
        CompoundTag bases(ServerPlayer p);
        /** Return "" on success. Product is a unit key, an industrial supply recipe ID or the registered ammunition output ID. */
        String validate(ServerPlayer p,String base,String product,int count);
        /** Atomic, offline capable. Same ticket must succeed without duplicate credit. Return "" on success. */
        String credit(MinecraftServer server,UUID owner,String base,String product,int count,UUID ticket);
        /** Empty outside own zone. {core:long,radius:int,worldX:double,worldZ:double,airport:bool,areas:list of {type:int,a:long,b:long}} */
        CompoundTag scope(ServerPlayer p);
        /** 0 pad, 1 depot, 2 repair, 3 camp, 4 runway. Check current mainhand, access, overlap and size. */
        String select(ServerPlayer p,BlockPos core,int type,BlockPos a,BlockPos b);
        /** Empty if denied. {id,name,core,areas as scope,road:bool,hp:int (percent),ammo,fuel,ammoMax,fuelMax,
         * threshold:int %,vehicle:string,infantry:string,vehiclePrice,infantryPrice,vehicleCd:seconds,infantryCd:seconds,auto:bool,
         * pool:list of {id:string,name:string,model:string,count:int,home,deployed,mercenary,remaining},
         * targets:list of {id,name,ready,sea},cargo:list of {id,name,count,nominal,storageCap,free},trucks,helis,needTruck,needHeli,
         * field:bool,active:bool,sea:bool,airport:bool}. */
        CompoundTag terminal(ServerPlayer p,BlockPos core);
        /** Revalidate every action. threshold(value), hire_vehicle, hire_infantry, auto(0/1), buy_truck, buy_heli,
         * deploy(unit ID, count), recall(unit ID, count), service(unit ID, count), fill(unit ID, count), transfer("target UUID|cargo ID or unit UUID|mode[|deploy]", count),
         * auto_zone, resupply, resupply_units, move("unit UUID|x|z"), deposit(cargo ID, amount or zero for all). */
        String action(ServerPlayer p,BlockPos core,String op,String key,int value);
        /** {zones:[{x,z,radius,supply:0..100}],routes:[{points:int[] x,z pairs,air:bool,broken:bool}],
         * fobs:[{x,z,radius,supply,sea:bool,name}],losses:[{x,z}]}. */
        CompoundTag map(ServerPlayer p);
    }

    private static volatile Backend backend;
    private static volatile BiConsumer<ServerPlayer,BlockPos> opener;
    public static void install(Backend impl) { backend=impl; }
    public static Backend backend() { return backend; }
    public static void installUi(BiConsumer<ServerPlayer,BlockPos> handler) { opener=handler; }
    public static void open(ServerPlayer player,BlockPos core) {
        var handler=opener;
        if(handler!=null) handler.accept(player,core);
    }
}
