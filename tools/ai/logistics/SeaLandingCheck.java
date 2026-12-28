package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.LandingRules;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

/** Offline checks for the production ledger and its real NBT codec. No ship or world is created. */
public final class SeaLandingCheck {
    private static int assertions;
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        assertions++;
    }

    private static SupplyPost carrier(SupplyBook b, long ship) {
        var p = new SupplyPost(UUID.randomUUID(), UUID.randomUUID(), false);
        p.barracks = new BlockPos(0, 64, 16);
        p.airport = new BlockPos(0, 64, 32);
        p.ship = ship;
        b.posts.put(p.id, p);
        return p;
    }

    private static SupplyBook reload(SupplyBook b) throws Exception {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(b.save(new CompoundTag()), out);
        return SupplyBook.load(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
    }

    public static void main(String[] args) throws Exception {
        check(LandingRules.inRange(-400,0,0,0,100,130,0), "city edge inclusive");
        check(!LandingRules.inRange(-400,1,0,0,100,130,0), "outside city");
        check(LandingRules.inRange(430,0,0,0,100,130,0), "shore inclusive");
        check(!LandingRules.inRange(430.01,0,0,0,100,130,0), "outside shore");
        check(!LandingRules.inRange(Double.NaN,0,0,0,100,130,0), "missing transform");
        var book = new SupplyBook();
        var p = carrier(book, 11);
        var same = carrier(book, 11);
        var other = carrier(book, 22);
        check(!p.save().contains("nextLanding") && SupplyPost.load(p.save()).nextLanding == 0, "old save");
        for (String model : new String[]{"truck","rseji","ch53","il76","attack","fighter","unknown"})
            check(!SeaLanding.available(p,new SupplyUnit(model,false)), model);
        for (String model : new String[]{"infantry","n54","n90m","z90m","n1000","ifv8"}) {
            var u = new SupplyUnit(model,false);
            p.pool.put(u.id,u);
            check(SeaLanding.available(p,u),model);
            for (String state : new String[]{"ACTIVE","REARM","RECALL","WAIT_STOCK","AIRLIFT"}) {
                u.state=state;
                check(!SeaLanding.available(p,u),state);
            }
            u.state="PARK";
            u.roster.putBoolean("lost",true);
            check(!SeaLanding.available(p,u),"cannot reuse dead");
            u.roster.remove("lost");
            u.roster.putUUID("lease", UUID.randomUUID());
            u.roster.putUUID("unit",u.id);
            u.roster.putUUID("owner",p.owner);
            u.roster.putString("model",model);
            check(!SeaLanding.available(p,u),"outstanding lease");
            u.state="ACTIVE";
            var at = new Vec3(41.5,67,-70.5);
            SeaLanding.launched(book,p,u,at,41,-71,500);
            check(book.isDirty() && p.nextLanding==1200 && same.nextLanding==1200 && other.nextLanding==0,"ship wave");
            check(SeaLanding.onBeach(u,41,-71) && !SeaLanding.onBeach(u,41,71),"same beach");
            var copy=reload(book).posts.get(p.id);
            var saved=copy.pool.get(u.id);
            check(copy.nextLanding==1200 && copy.pool.size()==p.pool.size(),"reload once");
            check(!SeaLanding.available(copy,saved) && SeaLanding.onBeach(saved,41,-71),"still active");
            check(at.equals(SeaLanding.pickup(copy,saved)) && SeaLanding.pickup(other,saved)==null,"original shore");
            saved.state="RECALL";
            check(SeaLanding.onBeach(saved,41,-71),"pending boarding still reserved");
            saved.roster.remove("lease");
            saved.state="PARK";
            check(SeaLanding.available(copy,saved) && !SeaLanding.available(other,saved),"parked to original owner");
            saved.roster.putUUID("lease",UUID.randomUUID());
            check(SeaLanding.pickup(copy,saved)==null,"new lease cannot inherit beach");
            SeaLanding.bind(saved,at);
            saved.state="ACTIVE";
            check(!SeaLanding.onBeach(saved,41,-71) && at.equals(SeaLanding.pickup(copy,saved)),"radio independent");
        }
        var clock=new FastCd();
        check(clock.deadline(p.nextLanding,700)==1200,"35 seconds");
        clock.set(true,500,0);
        check(clock.deadline(p.nextLanding,700)==600,"5 seconds");
        clock.set(false,570,3500);
        check(clock.deadline(p.nextLanding,700)==1200,"restored deadline");
        clock.set(true,600,5000);
        clock.set(false,700,10000);
        check(clock.deadline(p.nextLanding,700)==700 && p.nextLanding==1200,"earned fast wave");
        System.out.println("SeaLandingCheck OK "+assertions);
    }
}
