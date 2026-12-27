package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.client.screen.DispatchColumn;
import java.util.*;
import net.minecraft.nbt.*;

public final class DispatchEditionChecks {
    private static int checks;

    static void ok(boolean pass,String reason) {
        checks++;
        if(!pass) throw new AssertionError(reason);
    }

    static DispatchEvent event(long tick,String kind,String id,int x,String who,String result) {
        return new DispatchEvent(tick,tick+6000,kind,id,who,x,42,"城镇 1 ["+x+", 42]",result);
    }

    static void desk() {
        var desk=new DispatchDesk();
        var first=event(0,"nuclear","nuke:1",36,"Kestrel","引爆核弹，半径 600 格进入辐射警戒");
        var tank=event(20,"cookoff","hull:42",35,"林隼","击毁 N1000 坦克，弹药架殉爆");
        var city=event(40,"city","city:7",38,"第七突击队","接管城区与机场");
        ok(desk.accept(first) && !desk.accept(first),"one detonation");
        ok(desk.accept(tank) && desk.accept(city) && desk.lead(40)==first,"nuke priority");
        var copy=first.story(1);
        ok(copy.body().contains("Kestrel") && copy.body().contains("600") && copy.body().contains("12:00")
                && copy.body().contains("城镇 1") && copy.headline().contains("核爆"),"byline and time");
        var lines=desk.lines(50,copy.body(),List.of());
        ok(lines.size()==2 && lines.get(0).contains("第七突击队") && lines.get(1).contains("N1000"),"ordered wire");
        CompoundTag tag=new CompoundTag();
        desk.save(tag);
        var restored=new DispatchDesk();
        restored.load(tag);
        ok(!restored.accept(first) && restored.lead(40).equals(first) && lines.equals(restored.lines(50,copy.body(),List.of())),"idempotent reload");
        ok(restored.accept(event(50,"nuclear","nuke:2",36,"Kestrel",first.result())) && restored.lead(50).equals(first),"distinct strike, same extra cooldown");
        ok(restored.lead(1200)==null && restored.lines(25000,"",List.of()).isEmpty(),"expiry");
        var bursts=new DispatchDesk();
        for(int i=0;i<9;i++) bursts.accept(event(8*i,"bomb","kg:"+i,i,"飞行员","投下航弹"));
        var one=bursts.lines(120,"",List.of());
        ok(one.size()==1 && one.get(0).contains("9 次"),"burst");
        bursts.accept(event(265,"bomb","kg:new",2,"飞行员","投下航弹"));
        ok(bursts.lines(266,"",List.of()).size()==2,"ten second boundary");
        for(int i=0;i<500;i++) bursts.accept(event(500+i,"plane","id:"+i,i,"测报站","敌机坠毁"));
        ok(bursts.items.size()==48 && bursts.lines(1000,"",List.of()).size()<=4,"bounded queue");
        ok(!DispatchEvent.clean("§4a\n§lb",16).contains("§"),"formatting");
        var data=new CampaignSavedData();
        var cities=new CampaignCityData();
        ok(DispatchWire.location(cities,data,7,-2).equals("[7, -2]"),"coordinate fallback");
        cities.state[0]=cities.state[1]=CampaignCityData.BUILT;
        cities.x[0]=60; cities.x[1]=240;
        cities.radius[0]=90; cities.radius[1]=140;
        ok(!DispatchWire.location(cities,data,67,2).contains("近郊"),"nearest");
    }

    static void press() {
        var rng=new Random(7);
        var subscriber=UUID.randomUUID();
        var press=new FieldDispatchData();
        CompoundTag root=new CompoundTag(); root.putLong("day",0);
        press.load(root);
        ok(!press.due(23999) && press.due(24000),"exact day boundary");
        var pictures=new HashSet<Integer>();
        var layouts=new HashSet<Integer>();
        var columns=new HashSet<String>();
        var b=new CompoundTag();
        b.putInt("cities",7);b.putInt("total",16);b.putInt("remaining",8);
        b.putString("enemy","反攻中");b.putString("research","慢车道");
        b.putInt("progress",39);b.putInt("ships",123);b.putInt("armor",238);b.putInt("planes",361);
        b.putInt("special",482);b.putInt("limbs",594);b.putString("pulse","17:47");
        for(int i=1;i<=30;i++) {
            String text=DispatchColumn.prose(i,b,"17:47");
            ok(columns.add(text) && text.equals(DispatchColumn.prose(i+30,b,"17:47")),"distinct columns "+i);
            for(String value:List.of("123","238","361","482","594","慢车道","39%","反攻中","17:47"))
                ok(text.contains(value),"lost "+value+" at "+i);
            if(i==16) ok(text.contains("61%"),"remaining research");
        }
        int lastPicture=0;
        for(int i=1;i<=90;i++) {
            var story=i<=44?DispatchCopy.daily(new CompoundTag(),new CompoundTag(),0,b):
                    event(i,"nuclear","nuke:"+i,0,"小七","核爆").story(i);
            b.putInt("armor",i);
            press.archive.publish((i-1)*24000L,story,i>44,b,List.of("第"+i+"日电"),rng);
            press.archive.weather("多云");
            var pages=press.archive.export(subscriber,false);
            var latest=pages.getCompound(0);
            ok(pages.size()==Math.min(i,20) && pages.getCompound(pages.size()-1).getLong("no")==Math.max(1,i-19),"retention "+i);
            ok(latest.getLong("no")==i && latest.getLong("day")==i && latest.getInt("plate")!=lastPicture,"sequence "+i);
            lastPicture=latest.getInt("plate");
            if(i<=44){ pictures.add(lastPicture); layouts.add(latest.getInt("layout")); }
            if(i>44) ok(lastPicture==2 || lastPicture==17,"nuclear plate");
            var reloaded=new FieldDispatchData();
            var tag=press.save();
            tag.putLong("day",i-1);
            reloaded.load(tag);
            ok(!reloaded.due(i*24000L-1) && reloaded.due(i*24000L),"one issue per day");
            ok(pages.equals(reloaded.archive.export(subscriber,false)),"stable NBT");
            for(int j=0;j<pages.size();j++)
                ok(pages.getCompound(j).getCompound("board").getInt("armor")==i-j,"frozen totals");
            press=reloaded;
        }
        ok(layouts.size()==10 && pictures.size()==44,"rotation");
        var quiet=new FieldDispatchArchive();
        var ordinary=DispatchCopy.daily(new CompoundTag(),new CompoundTag(),0,b);
        quiet.publish(0,ordinary,false,b,List.of("暂无已确认的敌军反攻或空袭计划。"),rng);
        ok(quiet.export(subscriber,false).getCompound(0).getInt("plate")==1,"zero kills must not select air defense");
        quiet.publish(24000,ordinary,false,b,List.of("第2日 12:05  城镇 1 · 林隼 · 击落敌机。"),rng);
        ok(quiet.export(subscriber,false).getCompound(0).getInt("plate")==10,"real air victory still matches");
        quiet.publish(48000,event(1,"armor","s",1,"测试","S50 被摧毁").story(1),false,b,List.of(),rng);
        ok(quiet.export(subscriber,false).getCompound(0).getInt("plate")==4,"S50 plate");
        quiet.publish(72000,event(2,"cookoff","n",1,"测试","N1000 殉爆").story(1),false,b,List.of(),rng);
        ok(quiet.export(subscriber,false).getCompound(0).getInt("plate")==5,"N1000 plate");
        var legacy=press.save();
        for(var page:legacy.getList("issues",Tag.TAG_COMPOUND)) {
            ((CompoundTag)page).remove("layout"); ((CompoundTag)page).remove("plate");
        }
        press.load(legacy);
        ok(press.archive.export(subscriber,true).getCompound(0).getInt("layout")>0,"old save");
    }
    public static void main(String[] args) {
        desk(); press();
        System.out.println("DispatchEditionChecks OK "+checks);
    }
}
