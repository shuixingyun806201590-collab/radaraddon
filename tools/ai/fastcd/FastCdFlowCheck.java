package com.yourname.radaraddon.company.tech;

import com.yourname.radaraddon.logistics.FastCd;
import com.yourname.radaraddon.logistics.FastCdClockCheck;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

public final class FastCdFlowCheck {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        var fast = FastCdClockCheck.on(241);
        var off = new FastCd();
        var player = UUID.randomUUID();
        var data = new WorldTechSavedData();
        var lines = data.linesOf(player);
        var keys = List.of("industrial_materials","fuel_supply","search_radar","unit_n54","unit_fighter");
        for (int i=0; i<keys.size(); i++) {
            var line=lines.get(i);
            line.busy=true; line.recipeId=keys.get(i); line.batchQty=16;
            line.order=FactoryOrders.freeze(TechCatalog.recipe(data,line.recipeId),16,i>=3?"base":"");
            line.ticksLeft=line.order.getInt("duration");
            line.dueAt=200+line.ticksLeft;
            check(!FactoryOrders.advance(line,fast,300), "early release");
        }
        var def=TechCatalog.node(data,"radar_search");
        var st=data.node(def.id());
        WorldTechOps.advanceResearch(def,st,fast,340);
        check(st.timePts==0 && !WorldTechOps.isDone(def,st), "no funding");
        st.chequePts=1;
        st.timeMark=200;
        check(WorldTechOps.advanceResearch(def,st,fast,310)==341, "research deadline");
        data=WorldTechSavedData.load(data.save(new CompoundTag()));
        for (var line:data.linesOf(player)) {
            var order=line.order.copy();
            check(FactoryOrders.remaining(line,off,310)==order.getInt("duration")-110, "off restores "+line.recipeId);
            check(!FactoryOrders.advance(line,fast,340) && line.outputReady==0, "99 "+line.recipeId);
            check(FactoryOrders.advance(line,fast,341) && line.outputReady==16, "100 "+line.recipeId);
            check(line.order.equals(order) && !FactoryOrders.advance(line,fast,342), "single delivery");
        }
        var legacy=data.linesOf(UUID.randomUUID()).get(0);
        legacy.busy=true; legacy.ticksLeft=3600; legacy.recipeId="unit_n54"; legacy.batchQty=1;
        for(int t=241;t<341;t+=20)check(!FactoryOrders.advance(legacy,fast,t), "legacy pending");
        check(FactoryOrders.advance(legacy,fast,341) && legacy.order.isEmpty(), "legacy countdown");
        st=data.node(def.id());
        check(WorldTechOps.progress(def,st,off,320)==6 && WorldTechOps.progress(def,st,fast,340)==4,"time view");
        WorldTechOps.advanceResearch(def,st,fast,340);
        check(st.timePts<def.timeNeed(), "research 99");
        WorldTechOps.advanceResearch(def,st,fast,341);
        check(st.timePts==def.timeNeed() && !WorldTechOps.isDone(def,st), "time cannot waive payment");
        st.chequePts=def.chequeNeed();
        st.rpPts=def.rpNeed();
        check(WorldTechOps.isDone(def,st), "funded research");
        for (boolean active:List.of(false,true)) {
            var snap=new TechSnapshot();
            var node=new TechSnapshot.NodeView();node.id=def.id();node.timeNeed=def.timeNeed();
            snap.nodes.add(node);snap.fastCd(active);
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try {
                snap.write(buf);
                var copy=TechSnapshot.read(buf);
                check(!buf.isReadable() && copy.node(def.id()).displayedTimeNeed()==(active?5:def.timeNeed()),"wire");
                copy.installClientCatalog();
                check(TechCatalog.node(def.id()).timeNeed()==def.timeNeed(), "editor retains official duration");
            } finally {buf.release();}
        }
        System.out.println("PASS fastcd five bays x16, legacy job, research payment and edit-safe display");
    }
}
