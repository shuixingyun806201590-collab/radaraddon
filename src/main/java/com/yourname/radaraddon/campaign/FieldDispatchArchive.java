package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import java.util.*;

/** World chronology. Only the recipient's own signature bit goes over the wire. */
final class FieldDispatchArchive {
    static final int LIMIT=20;
    private final ListTag pages=new ListTag();
    private long sequence;

    long latest() { return sequence; }

    void load(CompoundTag root) {
        pages.clear();
        sequence=Math.max(0,root.getLong("sequence"));
        long previous=Long.MAX_VALUE;
        for (var item:root.getList("issues",Tag.TAG_COMPOUND)) {
            var t=(CompoundTag)item;
            long n=t.getLong("no");
            if (n<=0 || n>=previous || t.getString("headline").isBlank()) continue;
            pages.add(t.copy());
            previous=n;
            sequence=Math.max(sequence,n);
            if (pages.size()==LIMIT) break;
        }
        for(int i=pages.size()-1;i>=0;i--) {
            var page=pages.getCompound(i);
            if(page.getInt("layout")<1 || page.getInt("layout")>10 || page.getInt("plate")<1 || page.getInt("plate")>DispatchEdition.PLATES)
                DispatchEdition.style(page,i+1<pages.size()?pages.getCompound(i+1):null);
        }
    }

    void save(CompoundTag root) {
        root.putLong("sequence",sequence);
        root.put("issues",pages.copy());
    }

    static ListTag lines(List<String> lines) {
        ListTag result=new ListTag();
        for (String line:lines) result.add(StringTag.valueOf(line));
        return result;
    }

    private int[] draw(Random random) {
        BitSet used=new BitSet();
        int count=DispatchCopy.DIGEST.length;
        for(int i=0;i<Math.min(6,pages.size());i++)
            for(int id:pages.getCompound(i).getIntArray("briefIds")) if(id>=0 && id<count) used.set(id);
        int[] ids=new int[2];
        for(int i=0;i<ids.length;i++) {
            int left=count-used.cardinality();
            if(left==0) { used.clear(); left=count; }
            int pick=random.nextInt(left);
            int id=used.nextClearBit(0);
            while(pick-->0) id=used.nextClearBit(id+1);
            used.set(id);
            ids[i]=id;
        }
        return ids;
    }

    void publish(long ticks,DispatchCopy story,boolean urgent,CompoundTag board,List<String> wires,Random random) {
        CompoundTag page=new CompoundTag();
        long minutes=(Math.floorMod(ticks,24000L)*60/1000+360)%1440;
        page.putLong("no",++sequence);
        page.putLong("day",Math.max(1,Math.floorDiv(ticks,24000L)+1));
        page.putString("time",String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60));
        page.putString("headline",story.headline());
        page.putString("body",story.body());
        page.putString("category",story.category());
        page.putBoolean("urgent",urgent);
        page.put("board",board.copy());
        page.put("bulletins",lines(wires));
        page.putIntArray("briefIds",draw(random));
        page.put("signed",new CompoundTag());
        DispatchEdition.style(page,pages.isEmpty()?null:pages.getCompound(0));
        pages.add(0,page);
        if(pages.size()>LIMIT) pages.remove(LIMIT);
    }

    void updateStory(DispatchCopy copy) {
        if(pages.isEmpty()) return;
        var front=pages.getCompound(0);
        if(front.getBoolean("urgent")) return;
        front.putString("headline",copy.headline());
        front.putString("body",copy.body());
        front.putString("category",copy.category());
        DispatchEdition.illustrate(front,pages.size()>1?pages.getCompound(1):null);
    }

    void wirePhoto(String kind) {
        if(pages.isEmpty()) return;
        var front=pages.getCompound(0);
        if(front.getBoolean("urgent") || !"front".equals(front.getString("category"))) return;
        int prev=pages.size()>1?pages.getCompound(1).getInt("plate"):0;
        int plate=switch(kind) {
            case "rain" -> prev==17?3:17;
            case "limb" -> prev==4?18:4;
            case "plane" -> prev==10?9:10;
            case "bomb","strike" -> prev==11?1:11;
            case "advance","retreat" -> prev==6?12:6;
            default -> 0;
        };
        if(plate!=0) front.putInt("plate",plate);
    }

    void weather(String value) {
        if(!pages.isEmpty()) pages.getCompound(0).putString("weather",value);
    }

    void freeze(CompoundTag board,DispatchDesk desk,long now,List<String> fallback) {
        if(pages.isEmpty()) return;
        var front=pages.getCompound(0);
        front.put("board",board.copy());
        front.put("bulletins",lines(desk.lines(now,front.getString("body"),fallback)));
    }

    private CompoundTag find(long no) {
        if(no>0) for(int i=0;i<pages.size();i++) if(pages.getCompound(i).getLong("no")==no) return pages.getCompound(i);
        return null;
    }

    boolean signed(UUID recipient,long no) {
        var issue=find(no);
        return issue!=null && issue.getCompound("signed").getBoolean(recipient.toString());
    }

    boolean sign(UUID recipient,long no) {
        var issue=find(no);
        if(issue==null || signed(recipient,no)) return false;
        var book=issue.getCompound("signed");
        book.putBoolean(recipient.toString(),true);
        issue.put("signed",book);
        return true;
    }

    int pending(UUID recipient) {
        int count=0;
        for (int i=0;i<pages.size();i++)
            if (!pages.getCompound(i).getCompound("signed").getBoolean(recipient.toString())) count++;
        return count;
    }

    ListTag export(UUID recipient,boolean frontOnly) {
        ListTag out=new ListTag();
        for (int i=0;i<pages.size();i++) {
            var stored=pages.getCompound(i);
            CompoundTag page=new CompoundTag();
            for(var key:stored.getAllKeys())
                if(!key.equals("signed") && !key.equals("briefIds")) page.put(key,stored.get(key).copy());
            page.putBoolean("claimed",stored.getCompound("signed").getBoolean(recipient.toString()));
            ListTag briefs=new ListTag();
            for(int id:stored.getIntArray("briefIds"))
                if(id>=0 && id<DispatchCopy.DIGEST.length) briefs.add(StringTag.valueOf(DispatchCopy.DIGEST[id]));
            page.put("briefs",briefs);
            out.add(page);
            if(frontOnly) break;
        }
        return out;
    }
}
