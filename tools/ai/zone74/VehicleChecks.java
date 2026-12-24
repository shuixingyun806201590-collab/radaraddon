package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.campaign.soldier.RemoteBattle.*;

public final class VehicleChecks {
    static final UUID A=new UUID(0,7),B=new UUID(0,8);
    static int tests;
    static void check(boolean condition){
        if(!condition)throw new AssertionError("case "+(tests+1));
        tests++;
    }
    static RemoteBattle body(UUID who,int kind,int x,boolean live,boolean ready){
        return new RemoteBattle("u"+x,who,kind,live,x,60,0,ready,0,new int[0],new int[0]);
    }
    static RemoteBattle team(UUID who,int people,int role,int kit,int x,int pressure){
        int[] roles=new int[people],kits=new int[people];
        Arrays.fill(roles,role);Arrays.fill(kits,kit);
        return new RemoteBattle("p"+x,who,FOOT,false,x,60,0,true,pressure,roles,kits);
    }
    static void combat(){
        for(int n=1;n<=SoldierSquads.MAX;n++)for(int p:new int[]{0,24,25,64,65,100}){
            var a=team(A,n,0,0,0,p);
            var b=team(null,5,0,0,60,0);
            resolve(List.of(a,b));
            check(a.loss==25 && b.loss==5*n*(p<25?1:p<65?.5:.3));
            check(b.credit.get(A)==b.loss && a.credit.isEmpty());
        }
        var tank=body(A,TANK,0,true,true);
        var foe=body(null,TANK,120,false,true);
        var second=body(B,HELI,30,true,true);
        var lift=body(A,LIFT,18,true,true);
        resolve(List.of(tank,foe,second,lift));
        check(foe.loss==82 && tank.loss==38 && lift.loss==0 && !lift.fired);
        check(foe.credit.get(A)==38 && foe.credit.get(B)==44);
        check(tank.seen==1 && lift.seen==-1 && second.seen==-1);
        var gun=body(A,TANK,0,true,true);
        var live=body(null,TANK,20,true,true);
        resolve(List.of(gun,live));
        check(!gun.fired && !live.fired);
        var empty=body(null,TANK,145,false,false);
        var rpg=team(B,1,4,4,0,0);
        var aa=team(B,1,3,0,1,0);
        var air=body(null,HELI,170,false,true);
        resolve(List.of(rpg,empty,aa,air));
        check(Math.abs(empty.loss-42*.8)<1e-8 && !empty.fired && air.loss==15 && aa.loss==26);
        var truck=body(null,TRUCK,40,false,true);
        var own=body(A,HELI,0,false,true);
        var ally=body(B,TANK,2,false,true);
        resolve(List.of(own,ally,truck));
        check(!truck.fired && own.loss==0 && ally.loss==0 && truck.loss==82);
        var support=body(A,HELI,0,true,true);
        var foot=team(null,2,0,0,190,0);
        var armour=body(null,TANK,60,false,true);
        var observer=body(A,TANK,50,true,false);
        support.objective(190,0);
        Set<String> contacts=new HashSet<>();
        resolve(List.of(foot,armour,observer,support),(u,v)->{check(u==observer);contacts.add(v.key);});
        check(foot.loss==26 && armour.loss==0 && contacts.size()==2);
        var far=body(null,TANK,300,false,true);
        var scout=body(A,TANK,0,true,true);
        resolve(List.of(far,scout));
        check(scout.seen==-1 && !far.fired && !scout.fired);
        var shot=team(A,5,0,1,0,0);
        var close=team(null,5,0,0,4,0);
        resolve(List.of(shot,close));
        check(stress(0,close.loss)>=65 && close.loss>shot.loss);
        var ranged=team(A,5,0,1,0,0);
        var rifles=team(null,5,0,0,70,0);
        resolve(List.of(ranged,rifles));
        check(ranged.loss>rifles.loss && stress(100,0)==90);
    }
    static void roster() throws Exception {
        for(int seed=0;seed<128;seed++){
            var r=new CompoundTag();var people=new ListTag();
            for(int n=0;n<5;n++){
                var m=new CompoundTag();
                m.putFloat("Health",20);m.putInt("role74",n);m.putUUID("UUID",new UUID(1,n));
                people.add(m);
            }
            r.put("people",people);
            Random rng=new Random(seed);
            check(RemoteRoster.hurt(r,67,rng::nextInt)==3 && people.size()==2);
            check(people.getCompound(0).getFloat("Health")+people.getCompound(1).getFloat("Health")==33);
            var stream=new java.io.ByteArrayOutputStream();
            NbtIo.writeCompressed(r,stream);
            r=NbtIo.readCompressed(new java.io.ByteArrayInputStream(stream.toByteArray()));
            UUID wound=r.getUUID("wounded");
            check(RemoteRoster.hurt(r,13,rng::nextInt)==1 && !r.contains("wounded"));
            var survivor=r.getList("people",10).getCompound(0);
            check(!wound.equals(survivor.getUUID("UUID")) && survivor.getFloat("Health")==20);
            check(survivor.getUUID("UUID").getLeastSignificantBits()==survivor.getInt("role74"));
            check(RemoteRoster.hurt(r,100,rng::nextInt)==1 && r.getList("people",10).isEmpty());
        }
    }
    static void cargo(){
        var manifest=new CompoundTag();var groups=new ListTag();
        for(int j=0;j<2;j++){
            var r=new CompoundTag();var people=new ListTag();
            var m=new CompoundTag();m.putUUID("UUID",new UUID(23,j));m.putFloat("Health",13);
            people.add(m);r.put("people",people);r.putInt("id",j+1);r.putUUID("owner",A);
            r.putString("carrier76",j==0?"Tabc":"R1");r.putLong("stamp76",8);r.putLong("hull76",7);
            r.putDouble("ground76",70);r.putDouble("y",170);r.putBoolean("aboard76",true);
            groups.add(r);
        }
        manifest.put("outside74",groups);
        RemoteSquads ledger=new RemoteSquads();
        ledger.load(manifest);ledger.load(manifest);
        check(ledger.count(A,0)==2 && ledger.count(B,0)==0);
        check(ledger.hasCargo("R1",A) && !ledger.hasCargo("R1",B));
        check(!ledger.dismount(B,Set.of("F1")) && ledger.onboard("F1"));
        check(ledger.dismount(A,Set.of("F1","F2")) && !ledger.onboard("F1") && ledger.onboard("F2"));
        check(!ledger.dismount(A,Set.of("F1")));
        var dest=new CompoundTag();ledger.write(dest);
        var rows=dest.getList("outside74",10);
        check(rows.size()==2 && rows.getCompound(0).getDouble("y")==70);
        check(!rows.getCompound(0).contains("hull76") && rows.getCompound(1).getLong("stamp76")==8);
        check(rows.getCompound(0).getList("people",10).getCompound(0).getFloat("Health")==13);
        check(ledger.count(A,0)==2);
    }
    public static void main(String[] args)throws Exception{
        combat();roster();cargo();
        var hits=new BlastReceipts();
        check(hits.accept(9,A,Vec3.ZERO,false) && !hits.accept(9,A,Vec3.ZERO,true));
        check(!hits.accept(10,A,Vec3.ZERO,true));
        check(hits.accept(11,B,Vec3.ZERO,true) && !hits.accept(11,null,Vec3.ZERO,false));
        check(hits.accept(11,null,Vec3.ZERO,false) && !hits.accept(11,new UUID(0,9),Vec3.ZERO,true));
        check(hits.accept(12,null,Vec3.ZERO,false) && hits.accept(12,null,Vec3.ZERO,false));
        System.out.println("PASS remote combat, credit, persistence and receipts "+tests);
    }
}
