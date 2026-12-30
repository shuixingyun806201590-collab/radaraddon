package com.yourname.radaraddon.eventplatform.air;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Check durable and transient fields of both placement formats. */
public final class AirStationCheck {
    private static int count;
    private static void check(boolean value) {
        if (!value) throw new AssertionError("node check "+count);
        count++;
    }
    public static void main(String[] args) {
        for (var team:new String[]{"red","blue"}) for (boolean close:new boolean[]{true,false}) {
            var input=new CompoundTag();
            input.putString("team",team);
            input.putString("id","a3434d4a-bda0-41f5-bb71-487df3a421b0");
            input.putString("dim","minecraft:overworld");
            input.putLong("pos",new BlockPos(-551,94,313).asLong());
            input.putBoolean("close",close);
            var bound=new AirNode(input);
            check(!bound.managed && input.equals(bound.write()));
            var boundList=java.util.List.of(bound);
            var index=EventAir.gunIndex(boundList);
            var dims=index.getOrDefault(bound.pos,java.util.Set.of());
            check(dims.contains(bound.dim)==close);
            check(!dims.contains("test:other"));
            check(!index.containsKey(bound.pos.above()));
            check(EventAir.gunIndex(java.util.List.of()).isEmpty());
            bound.cycle.retired=true;
            check(EventAir.gunIndex(boundList).isEmpty());
            check(bound.marker(0).getString("kind").equals(close?"close":"long"));
            for (int face=0;face<4;face++) {
                var placed=input.copy();
                placed.putInt("face",face);
                placed.putLong("radar",close?placed.getLong("pos"):new BlockPos(-543,94,313).asLong());
                var first=new AirNode(placed);
                check(first.managed && first.facing.get2DDataValue()==face);
                first.cycle.launched(140);
                first.cycle.evade(200,320);
                var after=new AirNode(first.write());
                check(after.write().equals(first.write()) && after.cycle.refill==1340);
                check(after.marker(250).getString("state").equals("SILENT"));
                check(after.marker(250).getInt("remaining")==70);
                after.cycle.destroy(260);
                var broken=new AirNode(after.write());
                check(broken.marker(261).getString("state").equals("DESTROYED"));
                check(broken.marker(261).getInt("remaining")==5999);
                check(!broken.cycle.due(6259) && broken.cycle.due(6260));
                broken.cycle.retired=true;
                check(!new AirNode(broken.write()).cycle.due(6260));
            }
        }
        var who=java.util.UUID.randomUUID();
        var contact=new AirTarget(0,who,EventAir.life(who));
        var tag=new CompoundTag();
        contact.write(tag);
        check(AirTarget.read(tag).equals(contact));
        EventAir.forget(who);
        check(!AirTarget.read(tag).life().equals(EventAir.life(who)));
        EventAir.reserve("red",123);
        check(!EventAir.available("red",142) && EventAir.available("blue",124));
        check(EventAir.available("red",143));
        System.out.println("AirStationCheck "+count+" OK");
    }
}
