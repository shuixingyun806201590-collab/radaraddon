package com.yourname.radaraddon.logistics;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** Ledger and boundary regression. Uses the production serializers without starting a client or a server. */
public final class LogisticsBookChecks {
    private static final UUID OWNER = new UUID(5, 6);
    private static final BlockPos ORIGIN = new BlockPos(-250, 64, -250);
    private static final String AMMO = "radaraddon:laser_guided_missile";
    private static final String TV = "radaraddon:tvguidedmissile";
    private static int checks;

    private static void check(boolean result, String message) {
        checks++;
        if (!result) throw new AssertionError(message);
    }

    private static SupplyZone zone(int type) {
        var start = ORIGIN.offset(type * 16 - 40, 0, 16);
        return SupplyZone.of(start.offset(X[type] - 1, Y[type] - 1, Z[type] - 1), start);
    }

    private static SupplyPost fob() {
        var p = new SupplyPost(new UUID(123, 456), OWNER, true);
        p.core = ORIGIN;
        for (int i = 0; i < 4; i++) p.zone[i] = zone(i);
        return p;
    }

    private static SupplyUnit park(SupplyPost p, String model, boolean merc) {
        var unit = new SupplyUnit(model, merc);
        p.pool.put(unit.id, unit);
        return unit;
    }

    private static void zones() {
        int[][] required = {{15, 8, 15}, {9, 5, 9}, {12, 6, 12}, {11, 5, 11}};
        for (int i = 0; i < required.length; i++) {
            var z = zone(i);
            int[] size = required[i];
            check(z.fits(i) && z.inside(ORIGIN, RADIUS), "minimum " + i);
            check(z.has(z.min()) && z.has(z.max()) && !z.has(z.max().above()), "inclusive corners");
            for (int axis = 0; axis < 3; axis++) {
                int[] span = size.clone();
                span[axis]--;
                check(!SupplyZone.of(z.min(), z.min().offset(span[0]-1, span[1]-1, span[2]-1)).fits(i), "short axis " + i);
            }
            for (int j = 0; j < i; j++) check(!z.overlaps(zone(j)), "disjoint " + i);
            check(z.overlaps(SupplyZone.of(z.max(),z.max().above())), "shared block");
            check(!z.overlaps(SupplyZone.of(z.max().above(),z.max().above(4))), "adjacent");
            check(z.landing().y == z.min().getY() + 1, "landing level");
        }
        check(!zone(0).fits(-1) && !zone(0).fits(5) && zone(4).fits(4), "legal zone types");
        check(SupplyZone.of(ORIGIN, ORIGIN.offset(RADIUS,0,0)).inside(ORIGIN,RADIUS), "radius inclusive");
        check(!SupplyZone.of(ORIGIN, ORIGIN.offset(RADIUS,0,-1)).inside(ORIGIN,RADIUS), "diagonal radius");
        check(!SupplyZone.of(ORIGIN, ORIGIN.below(RADIUS+1)).inside(ORIGIN,RADIUS), "vertical radius");
        var p = fob();
        check(p.built() && p.online(), "ready before road commissioning");
        p.commissioned = true;
        check(p.airfield() && p.point(2).equals(p.pad()) && p.point(0).equals(p.zone[3].landing())
                && p.point(1).equals(p.zone[2].landing()), "service points");
        for (int i = 0; i < 4; i++) {
            var old = p.zone[i];
            p.zone[i] = null;
            check(p.online(), "optional zone " + i);
            p.zone[i] = old;
        }
        p.hp = 0;
        check(!p.online() && !p.airfield(), "destroyed");
        check(!fuse(5f) && fuse(Math.nextUp(5f)) && !fuse(Float.NaN) && !fuse(Float.POSITIVE_INFINITY), "strict explosion threshold");
    }

    private static void bases() {
        for (int flags = 0; flags < 32; flags++) {
            boolean front=(flags&1)!=0, carrier=(flags&2)!=0, land=(flags&4)!=0, terminal=(flags&8)!=0, pad=(flags&16)!=0;
            var p = new SupplyPost(new UUID(0,flags), OWNER, front);
            p.ship = carrier ? 123 : 0;
            if (land) p.barracks = ORIGIN;
            if (terminal) p.airport = ORIGIN.east();
            if (pad) p.zone[4] = zone(4);
            check(p.rearReady() == (!front && (land || terminal && pad)), "receiving flags " + flags);
        }
        check(direct(false,true,90_000) && direct(true,false,90_000), "300 both ways");
        check(!direct(false,true,Math.nextUp(90_000d)) && !direct(false,true,Double.NaN)
                && !direct(false,true,-1), "invalid or beyond 300");
        check(!direct(true,true,0) && !direct(false,false,0), "cross-shore only");
        var book = new SupplyBook();
        var carrier = new SupplyPost(new UUID(12,42), OWNER, false);
        carrier.ship = 987;
        carrier.airport = ORIGIN;
        carrier.zone[4] = zone(4);
        for (var model : List.of("ch53", "rseji", "rseji-aa", "rseji-rk", "rseji-AGM", "rseji-tv", "rseji-kh38"))
            check(book.room(carrier, model, 1), "VTOL " + model);
        for (var model : List.of("infantry", "n54", "ifv8", "truck", "fighter", "il76", "invalid"))
            check(!book.room(carrier, model, 1), "carrier exclusion " + model);
        carrier.barracks=ORIGIN.west();
        for(var model:List.of("infantry","ifv8","n54","n90m","z90m","n1000","ch53","rseji"))
            check(book.room(carrier,model,1), "crew deck admission "+model);
        for(var model:List.of("truck","squad","attack","fighter","il76","invalid"))
            check(!book.room(carrier,model,1),"crew deck exclusion "+model);
        carrier.barracks=null;
        check(!book.room(carrier,"n1000",1)&&book.room(carrier,"rseji",1),"lost deck barracks");
        carrier.ship = 0;
        check(book.room(carrier, "il76", MAX_UNITS) && !book.room(carrier, "il76", MAX_UNITS+1), "rear capacity");
        park(carrier, "il76", false);
        check(!book.room(carrier, "il76", Integer.MAX_VALUE), "no overflow bypass");
        var front = fob();
        for (var model : List.of("infantry", "n54", "rseji")) {
            int capacity = model.equals("rseji") ? 2 : 4;
            check(book.room(front, model, capacity) && !book.room(front, model, capacity+1), "group capacity " + model);
            for (int i = 0; i < capacity; i++) park(front,model,i==0);
            check(!book.room(front, model, 1), "reserved slots including mercenaries");
        }
        check(!book.room(front, "squad", 1) && !book.room(front, "z90m", 1)
                && !book.room(front, "ch53", 1), "shared slots");
    }

    private static void inventory() {
        var post = fob();
        check(cargo("industrial_materials").equals(MATERIALS) && cargo("fuel_supply").equals(FUEL)
                && cargo(AMMO).equals(AMMO), "stable item identities");
        check(!post.add(FUEL, 0) && !post.add(FUEL, -1) && !post.add(FUEL, STOCK+1), "invalid deposit");
        check(post.add(MATERIALS, STOCK) && !post.add(MATERIALS,1) && post.ammo()==0, "materials are not rounds");
        check(post.add(AMMO, 257) && post.add(FUEL,64) && post.health() == 100, "healthy");
        var before = Map.copyOf(post.stock);
        check(!post.pay(Map.of(FUEL, 32, TV, 1)) && post.stock.equals(before), "wrong missile type cannot be substituted");
        check(!post.pay(Map.of(FUEL, 65, AMMO, 8)) && post.stock.equals(before), "all-or-none debit");
        check(!post.pay(Map.of(AMMO, -1)) && !post.pay(Map.of(AMMO,0)) && post.stock.equals(before), "invalid debit");
        check(post.pay(Map.of(FUEL, 32, AMMO, 129)) && post.get(FUEL)==32 && post.ammo()==128 && post.health()==50, "exact use");
        post.hp = 30;
        check(post.health() == 30, "damaged supply");
        check(post.pay(Map.of(FUEL, 32)) && !post.stock.containsKey(FUEL), "empty entry released");
        check(!low(40,100,40) && low(39,100,40) && !low(0,100,0) && low(STOCK-1,STOCK,100), "strict refill threshold");
        check(available(1, STOCK-1)==STOCK && available(STOCK, 1)<0 && available(1, Integer.MAX_VALUE)<0, "overflow guard");
        var full = fob();
        for (int i=0; i<MAX_CARGO; i++) check(full.add("test:round_"+i,1), "distinct round");
        check(!full.add("test:overflow",1) && full.add("test:round_1",3), "cargo slots");
    }

    private static SupplyBook reload(SupplyBook book) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(book.save(new CompoundTag()), bytes);
        return SupplyBook.load(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void freight() throws Exception {
        var book = new SupplyBook();
        var dest = fob();
        var rear = new SupplyPost(new UUID(13,14),OWNER,false);
        rear.barracks=ORIGIN.east(250);
        rear.airport=rear.barracks.south();
        book.posts.put(rear.id,rear);
        book.posts.put(dest.id,dest);
        var inbound = new FreightOrder(new UUID(21,22),OWNER,rear.id,dest.id,"truck",new Vec3(-32.4, 70, 6));
        inbound.carrier = new SupplyUnit("truck",false);
        inbound.unit = new SupplyUnit("ifv8",false);
        inbound.path = new long[]{ORIGIN.asLong(), ORIGIN.east(30).asLong(), ORIGIN.east(100).asLong()};
        inbound.index = 1;
        inbound.broken = true;
        inbound.nextThreat = 10800L;
        inbound.motion.putInt("elapsed", 500);
        book.jobs.put(inbound.id, inbound);
        var plane = new FreightOrder(new UUID(23,24),OWNER,rear.id,dest.id,"ch53",new Vec3(-32.4, 85.5, 6));
        plane.item = AMMO;
        plane.amount = 36;
        plane.carrier = new SupplyUnit("ch53",false);
        plane.leg = new UUID(25,26);
        plane.returning = true;
        book.jobs.put(plane.id, plane);
        check(!book.room(dest,"n54",4) && book.room(dest,"n54",3), "pending unit reserves one slot");
        check(book.room(dest,"ch53",2), "transport is not a resident");
        var resumed = reload(book);
        var copy = resumed.jobs.get(inbound.id);
        var flight = resumed.jobs.get(plane.id);
        check(copy.owner.equals(OWNER) && copy.from.equals(rear.id) && copy.to.equals(dest.id) && copy.broken
                && copy.index==1 && java.util.Arrays.equals(copy.path,inbound.path), "cut road progress");
        check(copy.nextThreat==10800 && copy.motion.getInt("elapsed")==500 && copy.position.equals(inbound.position)
                && copy.carrier.id.equals(inbound.carrier.id) && copy.unit.id.equals(inbound.unit.id), "unit continuity");
        check(flight.returning && flight.leg.equals(plane.leg) && flight.item.equals(AMMO) && flight.amount==36
                && flight.position.equals(plane.position) && flight.carrier.id.equals(plane.carrier.id), "air cargo");
        copy.returning = true;
        check(resumed.room(dest, "n54", 4), "returning job releases destination slot");
        copy.index = Integer.MAX_VALUE;
        check(FreightOrder.load(copy.save()).index == copy.path.length-1, "bounds on restored path");
    }

    private static void saved() throws Exception {
        var book = new SupplyBook();
        var post = fob();
        post.commissioned = post.auto = true;
        post.threshold = 63;
        post.hp = 77;
        post.cycle = 22;
        post.rear = new UUID(111,222);
        post.nextOffer = 1760000000000L + VEHICLE_SECONDS * 1000L;
        post.containers.add(post.zone[1].min().asLong());
        post.deficits.put("truck",2);
        post.add(AMMO, 150);
        book.posts.put(post.id,post);
        var unit = park(post,"rseji-aa",true);
        check(unit.parked() && unit.type()==2, "parked air unit");
        unit.state = "REARM";
        unit.stay = false;
        unit.readyAt = 1000 + REARM;
        unit.target = new Vec3(-10.5, 150.25, 29.125);
        unit.roster.putInt("missing", 4);
        var id = new UUID(33, 44);
        book.remember(id,"order#1");
        book.remember(id,"order#1");
        check(book.journal.size()==1 && book.isDirty(), "duplicate receipt");
        book.service.put(id,unit.readyAt);
        book.debris.add(post.core.asLong());
        for (int i=0; i<66; i++) book.loss(OWNER, new Vec3(-1.1,0,9.5),i,"truck");
        var reloaded = reload(book);
        check(!reloaded.locked() && reloaded.at(ORIGIN) != null, "lookup by block");
        check(reloaded.owned(new UUID(1,2),post.id.toString())==null && reloaded.owned(OWNER,"bad")==null, "owner isolation");
        var restored = reloaded.owned(OWNER,post.id.toString());
        check(restored.online() && restored.zone[0].equals(post.zone[0]) && restored.containers.equals(post.containers), "FOB regions");
        check(restored.hp==77 && restored.auto && restored.threshold==63 && restored.rear.equals(post.rear)
                && restored.stock.equals(post.stock) && restored.deficits.equals(post.deficits), "saved commitments");
        check(INFANTRY_SECONDS==120 && VEHICLE_SECONDS==300 && price("infantry")==2000 && price(post.offer())>2000
                && restored.offer().equals(post.offer()) && restored.nextOffer==1760000000000L + VEHICLE_SECONDS*1000L, "offer and cooldown");
        var parked = restored.pool.get(unit.id);
        check(parked.mercenary && !parked.parked() && parked.model.equals(unit.model) && parked.roster.equals(unit.roster)
                && parked.readyAt==1000+180*20 && !parked.stay && parked.target.equals(unit.target), "rearm progress");
        check(reloaded.journal.equals(book.journal) && reloaded.service.equals(book.service)
                && reloaded.debris.equals(book.debris), "replay receipts");
        check(reloaded.losses.size()==64 && reloaded.losses.getFirst().getLong("tick")==2
                && reloaded.losses.getLast().getInt("x")==-2, "recent loss history");
        var squads = new java.util.HashSet<Integer>();
        var vehicles = new java.util.HashSet<String>();
        for(int i=0;i<8;i++){
            post.cycle=restored.cycle=post.infantryCycle=restored.infantryCycle=i;
            check(post.squadLot()==restored.squadLot() && post.offer().equals(restored.offer()), "frozen offer pair");
            squads.add(post.squadLot());
            if(i<5)vehicles.add(post.offer());
        }
        check(squads.size()==8 && vehicles.size()==5, "no repeats inside a lot");
        var future = new CompoundTag();
        future.putInt("version",SupplyBook.VERSION+1);
        future.putLong("unknown",42L);
        var untouched = SupplyBook.load(future);
        check(untouched.locked() && untouched.save(new CompoundTag()).equals(future), "preserve future saves");
    }

    public static void main(String[] args) throws Exception {
        zones();
        bases();
        inventory();
        check(shipment("createbigcannons:autocannon_cartridge",0,600,50,0)==256,"gun crate batch");
        check(shipment("createbigcannons:autocannon_cartridge",256,344,50,0)==0,"nominal full");
        check(shipment("createbigcannons:autocannon_cartridge",260,90,30,300)==40,"aircraft debt exceeds threshold");
        check(shipment(FUEL,0,80,0,4)==0 && shipment(FUEL,32,80,50,0)==0,"disabled and equal trigger");
        saved();
        freight();
        System.out.println("LogisticsBookChecks PASS " + checks);
    }
}
