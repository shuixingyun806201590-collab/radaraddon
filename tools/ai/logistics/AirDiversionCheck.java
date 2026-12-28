package com.yourname.radaraddon.logistics;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** A return and the adoption of a displaced aircraft can happen in either order. */
public final class AirDiversionCheck {
    private static int checks;

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
        checks++;
    }

    private static SupplyBook reload(SupplyBook book) {
        return SupplyBook.load(book.save(new CompoundTag()).copy());
    }

    private static SupplyPost airport(SupplyBook book, UUID owner, int x) {
        var post = new SupplyPost(UUID.randomUUID(), owner, false);
        post.airport = new BlockPos(x,64,0);
        post.barracks = post.airport.offset(3,0,0);
        post.zone[4] = SupplyZone.of(post.airport.offset(10,0,0),post.airport.offset(24,7,14));
        check(post.airfield(), "invalid airfield fixture");
        book.posts.put(post.id, post);
        return post;
    }

    private static void diversion(String model, boolean landedFirst) {
        var book = new SupplyBook();
        UUID owner = UUID.randomUUID(), stranger = UUID.randomUUID();
        var old = airport(book,owner,0);
        var plane = new SupplyUnit(model,false);
        UUID id = plane.id;
        plane.state = "RECALL";
        plane.roster.putLong("sortie",87);
        old.pool.put(id,plane);
        var parked = new SupplyUnit(model,false);
        old.pool.put(parked.id,parked);
        AirSlot.evacuate(book,old,parked);
        check(!book.stranded.containsKey(parked.id), "a stored aircraft escaped base destruction");
        AirSlot.evacuate(book,old,plane);
        book.posts.remove(old.id);
        check(book.stranded.get(id)==plane && AirSlot.valid(plane),"lost the returning aircraft");
        book = reload(book);
        check(book.posts.isEmpty() && book.stranded.size()==1, "empty world dropped or duplicated an aircraft");
        plane = book.stranded.get(id);
        check(plane!=null && AirSlot.valid(plane) && !plane.parked() && plane.roster.getLong("sortie")==87,
              "invalid groundless return after reload");
        check(AirSlot.find(book,stranger,id)==null && AirSlot.find(book,owner,parked.id)==null,
              "foreign owner or stale aircraft resolved at destroyed field");
        check(AirSlot.match(book,owner,id,87,38,model)==null,"inferred ship without a receipt");
        plane.roster.putLong("airHull",38);
        check(AirSlot.match(book,owner,id,87,38,model)==plane,"missing exact match");
        check(AirSlot.match(book,stranger,id,87,38,model)==null && AirSlot.match(book,owner,id,87,38,"other")==null
                && AirSlot.match(book,owner,id,86,38,model)==null && AirSlot.match(book,owner,id,87,39,model)==null,
                "unverified flight identity");
        check(!AirSlot.replace(book,owner,id,87,38,0,model)&&AirSlot.replace(book,owner,id,87,38,44,model),
              "invalid hull or valid replacement refused");
        book=reload(book);
        plane=book.stranded.get(id);
        check(AirSlot.match(book,owner,id,87,44,model)==plane&&AirSlot.match(book,owner,id,87,38,model)==null,
              "replacement did not survive restart");
        check(AirSlot.replace(book,owner,id,87,38,44,model)&&!AirSlot.replace(book,owner,id,87,39,44,model)
                &&!AirSlot.replace(book,owner,id,87,38,45,model),"exchange acknowledgement or stale binding");
        var slot = AirSlot.find(book,owner,id);
        check(slot!=null && slot.pool().get(id)==plane && slot.accepts(book,plane,old.id),
              "lost the original return address");
        check(slot.accepts(book,plane,null) && !slot.accepts(book,plane,UUID.randomUUID()),
              "bad automatic or unrelated return address");
        String round = model.equals("fighter") ? "radaraddon:far_missile_1" : "radaraddon:agmmissile_1";
        var cost = model.equals("ch53") ? Map.of(FUEL,1,MATERIALS,1) : Map.of(FUEL,1,MATERIALS,1,round,2);
        if (landedFirst) {
            check(Supplies.recordDeparture(plane,slot.id(),cost),"lost safe departure without an airport");
            check(!Supplies.recordDeparture(plane,slot.id(),cost),"duplicate stranded callback");
            book = reload(book);
            plane = book.stranded.get(id);
            check(plane!=null && "WAIT_STOCK".equals(plane.state) && AirSlot.valid(plane),
                  "unpaid return disappeared without an airport");
        }
        var receiving = airport(book,owner,500);
        var foreign = airport(book,stranger,1000);
        AirSlot.adopt(receiving,plane);
        book.stranded.remove(id);
        book = reload(book);
        receiving = book.posts.get(receiving.id);
        plane = receiving.pool.get(id);
        check(plane!=null && !plane.parked() && receiving.pool.size()==1 && book.stranded.isEmpty(),
              "adoption must create exactly one non-deployable entry");
        slot = AirSlot.find(book,owner,id);
        check(slot!=null && slot.id().equals(receiving.id) && slot.pool().get(id)==plane,
              "adopted flight lookup");
        check(AirSlot.find(book,stranger,id)==null && !slot.accepts(book,plane,foreign.id),
              "foreign field claimed reassigned aircraft");
        if (!landedFirst) {
            check(slot.accepts(book,plane,old.id) && slot.accepts(book,plane,receiving.id)
                  && slot.accepts(book,plane,null), "late RTB from old base rejected");
            check(Supplies.recordDeparture(plane,slot.id(),cost), "late RTB was not billed at new field");
        }
        check(!Supplies.recordDeparture(plane,slot.id(),cost), "replayed safe departure");
        check(AirSlot.match(book,owner,id,87,44,model)==null,"restored already returned flight");
        check(plane.roster.getUUID("returnBase").equals(receiving.id),"debt did not follow the aircraft");
        receiving.add(FUEL,2);
        if (!model.equals("ch53")) receiving.add(round,2);
        var before = Map.copyOf(receiving.stock);
        check(!Supplies.settleDeparture(receiving,plane,1000) && receiving.stock.equals(before),
              "partial withdrawal while repair materials missing");
        receiving.add(MATERIALS,1);
        book = reload(book);
        receiving = book.posts.get(receiving.id);
        plane = receiving.pool.get(id);
        check(Supplies.settleDeparture(receiving,plane,2000) && plane.readyAt==2000+REARM,
              "payment missing or cooldown backdated");
        check(!Supplies.settleDeparture(receiving,plane,2500) && receiving.stock.equals(Map.of(FUEL,1)),
              "wrong invoice or second charge");
        AirSlot.clear(plane);
        plane.state = "ACTIVE";
        plane.roster.putLong("sortie",88);
        slot = AirSlot.find(book,owner,id);
        check(slot!=null && !slot.accepts(book,plane,old.id) && slot.accepts(book,plane,receiving.id),
              "previous sortie carried authority into the next flight");
    }

    public static void main(String[] args) {
        for (String model : List.of("ch53","attack","fighter")) {
            diversion(model,false);
            diversion(model,true);
        }
        System.out.println("AirDiversionCheck PASS " + checks);
    }
}
