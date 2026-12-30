package com.yourname.radaraddon.eventplatform;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

public final class PlatformSave {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) {
        check(EventRules.allied("red","red",""));
        check(EventRules.allied("blue","","blue"));
        check(!EventRules.allied("blue","red","red"));
        check(!EventRules.allied("","",""));
        var old = new CompoundTag();
        old.putLong("round",121);
        old.putBoolean("active",true);
        old.putInt("rscore",24);
        var fleet=new CompoundTag();
        fleet.putString("name","existing");
        old.put("fleet",fleet);
        var oldData=EventPlatformSavedData.load(old);
        check(!oldData.continent && oldData.round==121 && oldData.active && oldData.rscore==24);
        for (int i=0;i<16;i++) {
            var d=EventPlatformSavedData.load(old);
            d.continent=(i&1)!=0;
            d.active=(i&2)!=0;
            d.balance=(i&4)!=0;
            d.isolate=(i&8)!=0;
            var original=new CompoundTag();
            original.putString("team","old");
            original.putInt("mode",2);
            var inventory=new CompoundTag();
            inventory.putInt("selected",7);
            original.put("bag",inventory);
            var id=UUID.randomUUID();
            var member=new EventMember(id,d.round,"pilot",original);
            member.team="red";
            d.members.put(id,member);
            var n=d.save(new CompoundTag());
            inventory.putInt("selected",2);
            var r=EventPlatformSavedData.load(n);
            check(r.continent==d.continent && r.active==d.active && r.balance==d.balance && r.isolate==d.isolate);
            check(r.members.get(id).original.getCompound("bag").getInt("selected")==7);
            check(r.fleet.getString("name").equals("existing"));
            check(r.save(new CompoundTag()).equals(n));
        }
        check(EventRules.credit(1100,500,1000,100));
        check(EventRules.credit(1100,1020,1000,100));
        check(!EventRules.credit(1100,499,1000,100));
        check(!EventRules.credit(1100,500,1000,0));
        check(!EventRules.credit(1101,500,1000,100));
        System.out.println("PASS legacy save, 16 settings, isolated inventory, 25s credit across redeploy");
    }
}
