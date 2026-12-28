package com.yourname.radaraddon.logistics;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

/** No world or player needed for the actual service-bay selection and ledger codec. */
public final class GroundRecallCheck {
    private static final UUID PLAYER = UUID.randomUUID();
    private static int assertions;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        assertions++;
    }

    private static SupplyPost fob(SupplyBook ledger, UUID owner, int x) {
        var post = new SupplyPost(UUID.randomUUID(), owner, true);
        post.core = new BlockPos(x, 64, -20);
        post.commissioned = true;
        for (int slot=0; slot<4; slot++) {
            BlockPos min = post.core.offset(slot*16,0,5);
            post.zone[slot] = SupplyZone.of(min,min.offset(14,8,14));
        }
        ledger.posts.put(post.id,post);
        return post;
    }

    private static SupplyUnit unit(SupplyPost post, String model) {
        var unit = new SupplyUnit(model, true);
        unit.roster.putUUID("owner",PLAYER);
        unit.roster.putUUID("unit",unit.id);
        unit.roster.putUUID("lease",UUID.randomUUID());
        unit.roster.putString("model",model);
        if (post!=null) post.pool.put(unit.id,unit);
        return unit;
    }

    private static SupplyBook saved(SupplyBook book) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(book.save(new CompoundTag()),bytes);
        return SupplyBook.load(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
    }

    public static void main(String[] args) throws Exception {
        var book = new SupplyBook();
        var original = fob(book,PLAYER,-220);
        var destination = fob(book,PLAYER,85);
        var foreign = fob(book,UUID.randomUUID(),90);
        var tank = unit(original,"n54");
        tank.state="ACTIVE";
        Vec3 last = foreign.point(1);
        check(book.nearestGround(PLAYER,tank,last,original,null,true)==destination,"closest owned facility");
        destination.hp=0;
        check(book.nearestGround(PLAYER,tank,last,original,null,true)==original,"destroyed base");
        destination.hp=100;
        destination.commissioned=false;
        check(book.nearestGround(PLAYER,tank,last,original,null,true)==original,"uncommissioned base");
        destination.commissioned=true;
        for (int i=0; i<3; i++) {
            unit(original,"ifv8");
            unit(destination,"z90m");
        }
        check(book.nearestGround(PLAYER,tank,last,original,null,true)==destination,"last free service slot");
        var order = new FreightOrder(UUID.randomUUID(),PLAYER,original.id,destination.id,"truck",last);
        order.unit=unit(null,"n54");
        book.jobs.put(order.id,order);
        check(book.nearestGround(PLAYER,tank,last,original,null,true)==original,"reserved deliveries count");
        check(book.nearestGround(PLAYER,tank,last,original,original,true)==null,"last viable base lost");
        var replacement = unit(null,"n54");
        check(book.nearestGround(PLAYER,replacement,last,original,null,true)==null,"unowned slot cannot be reused");
        check(book.nearestGround(PLAYER,unit(null,"infantry"),last,null,null,true)==destination,"infantry quota separate");
        var rear = new SupplyPost(UUID.randomUUID(),PLAYER,false);
        rear.barracks = BlockPos.ZERO;
        rear.airport = rear.barracks.east();
        book.posts.put(rear.id,rear);
        check(book.nearestGround(PLAYER,tank,last,original,original,true)==null,"rear cannot service tanks");
        check(book.nearestGround(PLAYER,unit(null,"squad"),last,null,null,false)==rear,"aborted march can return to barracks");
        rear.ship=19;
        check(book.nearestGround(PLAYER,unit(null,"squad"),last,null,null,false)==null,"carrier cannot receive troops");
        check(book.nearestGround(PLAYER,tank,new Vec3(Double.NaN,0,0),original,null,true)==null,"finite positions only");

        var other = unit(null,"n90m");
        other.state="RECALL";
        other.target=last;
        other.stay=false;
        book.stranded.put(other.id,other);
        book.stranded.put(tank.id,tank);
        var invalid = unit(null,"n54");
        book.stranded.put(invalid.id,invalid);
        var duplicate = order.unit;
        duplicate.state="ACTIVE";
        book.stranded.put(duplicate.id,duplicate);
        var orphan = unit(null,"squad");
        orphan.state="ACTIVE";
        book.stranded.put(orphan.id,orphan);
        var restored = saved(book);
        check(restored.stranded.size()==2,"orphan duplicates and warehouse units excluded");
        var saved = restored.stranded.get(other.id);
        check(saved.state.equals("RECALL") && saved.target.equals(last) && !saved.stay,"return to original battlefield survives reload");
        check(saved.mercenary && saved.roster.getUUID("lease").equals(other.roster.getUUID("lease")),"paid deployment preserved");
        check(restored.stranded.get(orphan.id).state.equals("ACTIVE"),"active infantry retained");
        System.out.println("GroundRecallCheck OK " + assertions);
    }
}
