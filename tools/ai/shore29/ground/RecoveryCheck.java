package com.yourname.radaraddon.logistics;

import java.util.UUID;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;

/** Exercise the actual aliases, flight stages, debit and NBT codec without launching a level. */
public final class RecoveryCheck {
    private static int total;
    private static void expect(boolean yes,String message){
        if(!yes)throw new AssertionError(message);total++;
    }
    public static void main(String[] args)throws Exception{
        Vec3 camp=new Vec3(4,1,9);
        expect(RadioInfantry.withinRange(true,camp.add(300,65,0),camp),"300 inclusive");
        expect(!RadioInfantry.withinRange(true,camp.add(300.01,0,0),camp),"carrier too far");
        expect(RadioInfantry.withinRange(false,camp.add(350,0,0),camp),"land walk unchanged");
        expect(!RadioInfantry.withinRange(true,null,camp),"ship not loaded");
        var owner=UUID.randomUUID();
        for(boolean thirdParty:new boolean[]{false,true})for(int n=1;n<=5;n++){
            SupplyBook b=new SupplyBook();
            var p=new SupplyPost(UUID.randomUUID(),owner,false);
            p.barracks=BlockPos.ZERO;p.airport=BlockPos.ZERO.east();
            p.ship=4;p.zone[4]=SupplyZone.of(BlockPos.ZERO,BlockPos.ZERO.offset(14,7,14));
            b.posts.put(p.id,p);
            var home=thirdParty?new SupplyPost(UUID.randomUUID(),owner,false):p;
            if(thirdParty){home.airport=BlockPos.ZERO.west();home.barracks=BlockPos.ZERO.south();b.posts.put(home.id,home);}
            var u=new SupplyUnit("infantry",false);
            u.roster.putUUID("owner",owner);u.roster.putUUID("unit",u.id);
            u.roster.putString("model","infantry");
            u.state="RECALL";
            p.pool.put(u.id,u);
            var people=new ListTag();
            for(int i=0;i<n;i++){
                var soldier=new CompoundTag();
                soldier.putUUID("UUID",UUID.randomUUID());soldier.putFloat("Health",7);
                people.add(soldier);
            }
            var first=people.getCompound(0).getUUID("UUID");
            var ticket=new CompoundTag();
            ticket.putBoolean("collected",true);
            ticket.putUUID("sortie",UUID.randomUUID());
            u.roster.putUUID("radioInfantryLease",ticket.getUUID("sortie"));
            expect(RadioInfantry.pending(b,owner),"radio pickup in progress without a live lease");
            ticket.putLong("start",500);ticket.putLong("progress",800);
            expect(!FootRecovery.forceAllowed(ticket,1199),"cannot force at 399");
            expect(FootRecovery.forceAllowed(ticket,1200),"stalled");
            ticket.putLong("progress",2200);
            expect(FootRecovery.forceAllowed(ticket,2300),"90s timeout");
            var debt=new CompoundTag();
            String item="radaraddon:machinegun_normal_ammunition";
            debt.putInt(item,5);debt.putInt(SupplyRules.MATERIALS,1);
            ticket.put("debt",debt);u.roster.put("resting",people);u.roster.put(FootRecovery.KEY,ticket);
            var job=new FreightOrder(UUID.randomUUID(),owner,home.id,p.id,"ch53",camp);
            job.rescue=new CompoundTag();job.rescue.putUUID("unit",u.id);
            job.rescue.putUUID("sortie",UUID.randomUUID());job.rescue.putLong("launched",2200);
            ticket.putUUID("flight",job.id);
            expect(!FootRecovery.forceAllowed(ticket,2301),"no double pickup");
            expect(RecoveryFlight.payload(p,job)==null,"stale sortie rejected");
            job.rescue.putUUID("sortie",ticket.getUUID("sortie"));
            job.carrier=new SupplyUnit("ch53",false);
            var carrier=job.carrier.id;
            expect(RecoveryFlight.payload(p,job)==u,"matched");
            job.motion.putFloat("structureHp",14.5F);
            UUID firstLeg=job.leg;
            RecoveryFlight.next(job,1);
            expect(!job.leg.equals(firstLeg)&&job.motion.getFloat("structureHp")==14.5F,"leg and HP");
            b.jobs.put(job.id,job);
            for(int i=0;i<4;i++){
                var out=new ByteArrayOutputStream();
                NbtIo.writeCompressed(b.save(new CompoundTag()),out);
                b=SupplyBook.load(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
                p=b.posts.get(p.id);home=b.posts.get(home.id);u=p.pool.get(u.id);job=b.jobs.get(job.id);
                expect(RecoveryFlight.payload(p,job)==u,"payload survives NBT");
                expect(job.carrier.id.equals(carrier)&&job.unit==null&&job.rescue.getInt("phase")==1,"unique carrier");
                expect(!home.pool.containsKey(carrier)&&!RadioStock.available(u,"infantry"),"locked in flight");
                expect(RadioInfantry.members(u)==n&&u.roster.getList("resting",10).getCompound(0).getUUID("UUID").equals(first),"survivors");
            }
            ticket=u.roster.getCompound(FootRecovery.KEY);
            job.rescue.putLong("paused",2300);
            expect(!RecoveryFlight.canRelease(job,2699)&&RecoveryFlight.canRelease(job,2700),"flight timeout");
            job.motion.putFloat("structureHp",0);
            expect(!RecoveryFlight.canRelease(job,2700),"no salvage during crash");
            job.motion.putFloat("structureHp",14.5F);
            u.state="WAIT_STOCK";ticket.remove("flight");
            expect(!RadioInfantry.pending(b,owner),"camp free after manual receipt");
            u.stay=false;
            expect(RadioInfantry.pending(b,owner),"automatic redeployment still awaits supplies");
            expect(RecoveryFlight.payload(p,job)==null,"no redelivery");
            p.add(item,10);
            expect(!FootRecovery.payOnce(p,u,ticket,2800)&&p.get(item)==10,"all or nothing");
            p.add(SupplyRules.MATERIALS,2);
            expect(FootRecovery.payOnce(p,u,ticket,2820)&&p.get(item)==5&&p.get(SupplyRules.MATERIALS)==1,"paid");
            expect(!FootRecovery.payOnce(p,u,ticket,2820)&&p.get(item)==5,"replay");
            expect(u.state.equals("REARM")&&u.readyAt==2820+SupplyRules.REARM&&RadioInfantry.members(u)==n,"timer");
            expect(u.roster.getList("resting",10).getCompound(0).getFloat("Health")==20,"healed survivors");
            if(thirdParty)RecoveryFlight.next(job,2);
            job.arrived=true;
            expect(DispatchRoutes.dock(home,job)&&home.pool.containsKey(carrier),"carrier returned");
            expect(!DispatchRoutes.dock(home,job),"double dock rejected");
        }
        System.out.println("RecoveryCheck passed "+total);
    }
}
