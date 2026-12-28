package com.yourname.radaraddon.logistics;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;

/** Actual stock rows and saved-data codec, no level or player bootstrap. */
public final class RadioInfantryCheck {
    private static int count;
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
        count++;
    }

    public static void main(String[] args) throws Exception {
        UUID owner = UUID.randomUUID();
        var book = new SupplyBook();
        var post = new SupplyPost(UUID.randomUUID(), owner, false);
        post.barracks = BlockPos.ZERO;
        post.airport = BlockPos.ZERO.east();
        book.posts.put(post.id, post);
        var u = new SupplyUnit("infantry", true);
        post.pool.put(u.id, u);
        check(RadioStock.first(post, "infantry") == u, "parked squad");
        check(!RadioStock.available(new SupplyUnit("ifv8", false), "infantry"), "wrong unit");
        check(RadioStock.available(new SupplyUnit("squad", false), "infantry"), "legacy squad");
        check(RadioInfantry.members(u) == 5, "ordinary template");
        u.roster.putInt("squadLot",3);
        check(RadioInfantry.members(u) == 3, "hired marksmen");
        u.roster.putUUID("unit",u.id);
        u.roster.putUUID("owner",owner);
        UUID lease=UUID.randomUUID();
        u.roster.putUUID("lease", lease);
        u.state="ACTIVE";
        check(!RadioInfantry.pending(book,owner), "unrelated patrol");
        u.roster.putUUID("radioInfantryLease",lease);
        check(RadioInfantry.pending(book,owner), "active");
        check(!RadioInfantry.pending(book,UUID.randomUUID()), "foreign owner");
        check(RadioStock.first(post, "infantry") == null, "no double issue");
        u.state="RECALL";
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(book.save(new CompoundTag()),out);
        book=SupplyBook.load(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        post=book.posts.get(post.id);
        u=post.pool.get(u.id);
        check(RadioInfantry.pending(book,owner) && u.mercenary, "recall survived reload");
        post.pool.remove(u.id);
        book.stranded.put(u.id,u);
        check(RadioInfantry.pending(book,owner), "base lost with survivors");
        book.stranded.remove(u.id);
        check(!RadioInfantry.pending(book,owner), "terminal loss");
        post.pool.put(u.id,u);
        u.roster.remove("lease");
        u.state="REARM";
        u.stay=false;
        check(RadioInfantry.pending(book,owner), "paid redeployment pending");
        u.roster.putUUID("lease",UUID.randomUUID());
        check(!RadioInfantry.deployed(u.roster), "stale lease rejected");
        RadioInfantry.launched(u);
        u.state="ACTIVE";
        check(RadioInfantry.pending(book,owner), "service renewed lease");
        u.stay=true;
        RadioInfantry.launched(u);
        check(!RadioInfantry.deployed(u.roster), "manual deployment clears stale tag");
        var survivors=new ListTag();
        u.roster.put("resting",survivors);
        check(RadioInfantry.members(u)==0, "empty squad not refilled");
        survivors.add(new CompoundTag());
        check(RadioInfantry.members(u)==1, "single survivor");
        System.out.println("RadioInfantryCheck "+count+" passed");
    }
}
