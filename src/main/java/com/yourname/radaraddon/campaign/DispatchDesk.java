package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.ArrayList;
import java.util.List;

/** Per-world news desk. Raw receipts remain private, only finished text reaches the existing snapshot. */
final class DispatchDesk {
    static final int LIMIT=48, BURST=200, HOLD=1200;
    final ArrayList<DispatchEvent> items=new ArrayList<>();
    private DispatchEvent lead;

    void save(CompoundTag root) {
        var news=new ListTag();
        for(var e:items) news.add(e.save());
        root.put("wire",news);
        if(lead!=null) root.put("lead",lead.save());
    }

    void load(CompoundTag root) {
        items.clear();
        for(var raw:root.getList("wire",Tag.TAG_COMPOUND)) {
            var e=DispatchEvent.read((CompoundTag)raw);
            if(!e.id().isBlank() && !e.result().isBlank()) items.add(e);
            if(items.size()==LIMIT) break;
        }
        lead=root.contains("lead",Tag.TAG_COMPOUND)?DispatchEvent.read(root.getCompound("lead")):null;
    }

    DispatchEvent lead(long tick) {
        return lead!=null && tick>=lead.tick() && tick-lead.tick()<HOLD ? lead : null;
    }

    // Same hull can be observed by the tactical kill ledger and the ammo rack in either order.
    boolean accept(DispatchEvent e) {
        for(int i=0;i<items.size();i++) {
            DispatchEvent old=items.get(i);
            if(!old.id().equals(e.id())) continue;
            if(e.tick()-old.tick()>=BURST && !old.kind().equals("nuclear")) continue;
            if(old.kind().equals("armor") && e.kind().equals("cookoff")
                    || old.kind().equals("cookoff") && e.kind().equals("armor")) {
                var rack=old.kind().equals("cookoff")?old:e;
                var kill=rack==old?e:old;
                var merged=new DispatchEvent(old.tick(),old.time(),"cookoff",e.id(),
                        kill.actor().isBlank()?rack.actor():kill.actor(),rack.x(),rack.z(),rack.place(),rack.result());
                items.set(i,merged);
                if(old.equals(lead) || promote(merged)) lead=merged;
            }
            return false;
        }
        items.add(0,e);
        if(items.size()>LIMIT) items.remove(LIMIT);
        if(promote(e)) lead=e;
        return true;
    }

    boolean promote(DispatchEvent e) {
        if(e.priority()<3) return false;
        var current=lead(e.tick());
        return current==null || e.priority()>current.priority()
                || e.priority()==current.priority() && e.tick()-current.tick()>=BURST;
    }

    private static boolean sameBurst(DispatchEvent a,DispatchEvent b) {
        if(a.tick()-b.tick()>=BURST || !a.kind().equals(b.kind()) || !a.actor().equals(b.actor())
                || !a.result().equals(b.result())) return false;
        int reach=a.kind().equals("bomb")?160:16;
        return Math.hypot(a.x()-b.x(),a.z()-b.z())<=reach;
    }

    List<String> lines(long now,String body,List<String> fallback) {
        // Keep the full archive compact. Adjacent salvos retain distinct IDs for exact replays.
        var top=new ArrayList<DispatchEvent>(4);
        int[] count=new int[4];
        for(var e:items) {
            if(now<e.tick() || now-e.tick()>=24000) continue;
            if(e.priority()>=3 && body.endsWith(e.result()+"。") && e.line().equals(body)) continue;
            int i=0;
            while(i<top.size() && !sameBurst(top.get(i),e)) i++;
            if(i==top.size()) {
                if(i==count.length) continue;
                top.add(e);
            }
            count[i]++;
        }
        if(top.isEmpty()) return fallback;
        var lines=new ArrayList<String>();
        for(int i=0;i<top.size();i++)
            lines.add(top.get(i).line()+(count[i]>1?"（共 "+count[i]+" 次）":""));
        for(String text:fallback) {
            if(lines.size()==4) break;
            if(text.startsWith("战役未开启") || text.startsWith("敌军动态：未开战")) continue;
            lines.add(text);
        }
        return lines;
    }
}
