package com.yourname.radaraddon.campaign;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;

/** No GL, running world, generated terrain or filesystem saves. */
public final class FieldDispatchChecks {
    static void check(boolean ok,String why) { if(!ok) throw new AssertionError(why); }

    static void editorial() {
        var b=new CompoundTag();
        check(new HashSet<>(List.of(DispatchCopy.DIGEST)).size()==30,"thirty distinct briefs");
        var daily=DispatchCopy.daily(b,b,0,b);
        for(String name:List.of("guided","bombs","low","crashes","planes","miss","ships","aground","mine",
                "friendly","emptyNuke","closeNuke","nuclear","city","missed","starved","hoard","skew","milu","leave","nights","backlog")) {
            var d=new CompoundTag();
            d.putInt(name,10);
            check(!DispatchCopy.daily(d,d,0,b).equals(daily),"telemetry headline "+name);
        }
        for(String name:List.of("nuclear","city","special","lost")) {
            var t=new CompoundTag();
            t.putInt(name,1);
            var issue=DispatchCopy.flash(name,"前线",t,t);
            check(!issue.headline().isBlank() && !issue.body().isBlank(),"flash "+name);
            if(name.equals("nuclear")) check(issue.headline().contains("首次"),"first nuclear flash");
        }
        var d=new CompoundTag();
        d.putInt("guided",10); d.putInt("hits",3);
        check(DispatchCopy.daily(d,d,0,b).equals(daily),"exactly thirty percent");
        d.putInt("hits",2);
        check(DispatchCopy.daily(d,d,0,b).body().contains("8 枚"),"below thirty percent");
        d.putInt("guided",9);
        check(DispatchCopy.daily(d,d,0,b).equals(daily),"minimum sample");
        d.putInt("planes",5);d.putInt("crashes",1);
        check(DispatchCopy.daily(d,d,0,b).headline().equals(daily.headline()),"ace requires zero losses");
        d.putInt("bombs",100);
        check(DispatchCopy.daily(d,d,100,b).headline().equals(daily.headline()),"record requires strictly greater");
    }

    static void archive() {
        var press=new FieldDispatchData();
        press.load(new CompoundTag());
        var random=new Random(761);
        var recent=new ArrayDeque<Set<String>>();
        var seen=new HashSet<String>();
        var a=UUID.randomUUID();
        var b=UUID.randomUUID();
        var wires=List.of("战区电报","敌方态势","特殊行动","首都进度");
        for(int i=1;i<=90;i++){
            if(i%13==0) {
                var saved=press.save();
                press=new FieldDispatchData();
                press.load(saved);
            }
            CompoundTag board=new CompoundTag();board.putInt("ships",i);
            var story=DispatchCopy.daily(board,board,0,board);
            press.archive.publish((i-1)*24000L,story,i%4==0,board,wires,random);
            board.putInt("ships",-1);
            var view=press.archive.export(a,true);
            check(view.size()==1,"delta");
            var front=view.getCompound(0);
            check(front.getLong("day")==i && front.getLong("no")==i && front.getString("time").equals("06:00"),"date");
            check(front.getCompound("board").getInt("ships")==i,"frozen board");
            check(front.getBoolean("urgent")== (i%4==0),"flash stamp");
            var lines=front.getList("briefs",Tag.TAG_STRING);
            var ids=Set.of(lines.getString(0),lines.getString(1));
            check(lines.size()==2 && !ids.contains(""),"two distinct briefs");
            for(var past:recent) check(Collections.disjoint(past,ids),"no repeats in previous six");
            seen.addAll(ids);recent.add(ids);if(recent.size()>6) recent.remove();
        }
        var issues=press.archive.export(a,false);
        check(seen.size()==30 && issues.size()==20 && issues.getCompound(19).getLong("no")==71,"archive bound");
        check(!press.archive.sign(a,0) && !press.archive.sign(a,70) && !press.archive.sign(a,91),"reject fake, evicted, future");
        check(press.archive.sign(a,90) && !press.archive.sign(a,90),"one receipt");
        check(press.archive.pending(a)==19 && press.archive.pending(b)==20,"reader isolation");
        check(!press.archive.export(b,true).getCompound(0).contains("signed"),"never send player book");
        var back=new FieldDispatchData();
        back.load(press.save());
        check(back.archive.latest()==90 && !back.archive.sign(a,90) && back.archive.sign(b,90),"reload and second player");
        check(back.archive.export(a,true).getCompound(0).getBoolean("claimed"),"signature to client");
        var tag=new CompoundTag();tag.put("issues",issues);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var req=new FieldDispatchRequest(new BlockPos(11,64,-41),FieldDispatchRequest.CLAIM,90);
            FieldDispatchRequest.encode(req,buf);
            check(FieldDispatchRequest.decode(buf).equals(req) && buf.readableBytes()==0,"C2S wire");
            FieldDispatchSnapshot.encode(new FieldDispatchSnapshot(tag),buf);
            int size=buf.readableBytes();
            check(FieldDispatchSnapshot.decode(buf).data().equals(tag) && buf.readableBytes()==0,"S2C wire");
            System.out.println("Archive bytes "+size);
        } finally {buf.release();}
    }

    static void counts() {
        var data=new CampaignSavedData();
        var press=data.dispatch;
        press.add("armor",12);press.night(7);press.night(7);press.night(8);press.night(10);press.night(11);
        check(!press.today.contains("nights"),"consecutive nights only");
        var tag=data.save(new CompoundTag());
        var restored=CampaignSavedData.load(tag);
        restored.dispatch.night(12);
        check(restored.dispatch.today.getInt("nights")==1 && restored.dispatch.total.getInt("armor")==12,"reload counters");
        tag.remove("fieldDispatch");
        check(CampaignSavedData.load(tag).dispatch.archive.latest()==0,"legacy save");
        data.enabled=data.initialized=true;
        data.clock=47999; // Active campaign time may disagree with the overworld date.
        check(DispatchFront.pulse(data,0).equals("20:00"),"recon period");
        check(DispatchFront.pulse(data,23999).equals("00:01"),"last second");
        check(DispatchFront.pulse(data,24000).equals("20:00"),"next interval");
        check(DispatchFront.pulse(data,47999).equals("00:01"),"second day last tick");
        check(DispatchFront.pulse(data,48000).equals("20:00"),"second interval");
        data.paused=true;check(DispatchFront.pulse(data,24000).equals("已暂停"),"frozen");
    }

    public static void main(String[] args) {
        editorial();archive();counts();
        System.out.println("FieldDispatchChecks OK");
    }
}
