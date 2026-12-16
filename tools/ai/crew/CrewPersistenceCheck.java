package com.yourname.radaraddon.crew;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import java.util.UUID;

public final class CrewPersistenceCheck {
    static int n;
    static void check(boolean ok) { if (!ok) throw new AssertionError("persistence "+(n+1)); n++; }
    static CrewVehicleData cycle(CrewVehicleData d) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var state=new CrewConsoleState(d.save(new CompoundTag()));
            CrewConsoleState.encode(state,buf);
            var decoded=CrewConsoleState.decode(buf);
            check(state.data().equals(decoded.data()) && buf.readableBytes()==0);
            return CrewVehicleData.load(decoded.data());
        } finally { buf.release(); }
    }
    public static void main(String[] args) {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), npc=UUID.randomUUID(), pilot=UUID.randomUUID(), store=UUID.randomUUID();
        var action = new CrewConsoleAction("assign",72L,a,npc,-50442403433L);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        CrewConsoleAction.encode(action,buffer);
        check(action.equals(CrewConsoleAction.decode(buffer)) && buffer.readableBytes()==0);
        buffer.release();
        var data=CrewVehicleData.load(new CompoundTag());
        check(data.live.isEmpty() && data.stored.isEmpty());
        var car=new CrewVehicle(UUID.randomUUID(),a);
        car.anchor=UUID.randomUUID();
        var trailer=new CrewVehicle(UUID.randomUUID(),b);
        data.live.put(72L,car); data.live.put(73L,trailer);
        car.paired.add(trailer.id); trailer.paired.add(car.id);
        car.options.put("seat/slot",2);
        car.names.put(a,"车主甲"); car.rides=false;
        check(car.invite(a,pilot) && car.accept(pilot) && car.rank(a,pilot) && car.enlist(pilot,npc,pilot));
        car.stoodDown.add(npc);
        data=cycle(data);
        var copy=data.live.get(72L);
        check(copy.id.equals(car.id) && copy.anchor.equals(car.anchor) && copy.manages(pilot) && copy.commissioned);
        check(copy.stoodDown.contains(npc));
        check(copy.names.get(a).equals("车主甲") && copy.recruits.get(npc).equals(pilot));
        check(!copy.rides && copy.options.get("seat/slot")==2 && copy.paired.contains(trailer.id));
        data.store(72L,store); data=cycle(data);
        check(data.stored.size()==1 && !data.live.containsKey(72L));
        data.restore(store,96L,a,false); data=cycle(data);
        check(data.stored.isEmpty() && data.live.get(96L).id.equals(car.id) && data.live.get(96L).manages(pilot));
        data.store(96L,store);
        data.transfer(store,b); data=cycle(data);
        check(!data.live.get(73L).paired.contains(car.id) && data.stored.get(store).paired.isEmpty());
        check(data.stored.get(store).stoodDown.isEmpty());
        check(data.stored.get(store).owner.equals(b) && !data.stored.get(store).member(pilot));
        data.restore(store,101L,b,false);
        check(data.live.get(101L).options.get("seat/slot")==2 && !data.live.get(101L).commissioned);
        data.store(101L,store);
        data.restore(store,105L,a,true);
        check(data.live.get(105L).owner.equals(a) && data.live.get(105L).recruits.isEmpty());
        data.restore(UUID.randomUUID(),106L,b,true);
        check(data.live.get(106L).owner.equals(b) && !data.live.get(106L).id.equals(car.id));
        System.out.println("Vehicle NBT, packet, vault and transfer checks: "+n);
    }
}
