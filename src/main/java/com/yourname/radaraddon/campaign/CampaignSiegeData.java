package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * PL-016 S3: the town sieges' own save file {@code radaraddon_campaign_sieges} (no other save file changes). Per town slot
 * {@code s<slot>}: the capture-sector seeds ({@code seeds}, SiegeSeeds.pack - cut over the town's disc, so later planner versions do
 * not move them), the running siege ({@code siege}, SiegeCity.pack; absent when none) and whether the players have taken it
 * ({@code taken}, for good). Per zone {@code main<zone>}: the zone's main town slot (user 11-06: one attackable town a zone;
 * -1 / absent = not chosen yet). Keyed by CampaignCityData's town slot (4 before CITY-31, 24 after).
 */
public final class CampaignSiegeData extends SavedData {
    final CounterRaid raid=new CounterRaid();
    static final int SCHEMA = 2;
    final CampaignTerritory territory=new CampaignTerritory();
    final Map<Integer, int[]> seeds = new HashMap<>(), siege = new HashMap<>();
    final Map<Integer,FrontTank> escorts=new HashMap<>();
    public boolean activeMission(int town){return siege.containsKey(town);}
    final java.util.Set<Integer> taken = new java.util.HashSet<>();
    final long[] helicopter = new long[CampaignCityData.SLOTS];
    final long[] interceptor=new long[CampaignCityData.SLOTS];

    void observeHelicopter(int slot, boolean live, long now) {
        long next=com.yourname.radaraddon.campaign.siege.SiegeHeliClock.observe(helicopter[slot],live,now);
        if(next!=helicopter[slot]){helicopter[slot]=next;setDirty();}
    }
    final CampaignFronts fronts = new CampaignFronts();
    final int[] main = new int[CampaignCityData.ZONES];

    public static long frontInterval(ServerLevel l,int town,boolean ally,long ordinary){
        long ticks=get(l).fronts.interval(town,ally,ordinary);
        return ally?ticks:enemyInterval(CampaignNuke.phase(l,town),ticks);
    }

    static long enemyInterval(int phase,long ticks){return phase==2?ticks*2:ticks;}

    public CampaignSiegeData() {
        java.util.Arrays.fill(main, -1);
    }

    public static CampaignSiegeData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(CampaignSiegeData::load, CampaignSiegeData::new, "radaraddon_campaign_sieges");
    }

    @Override public CompoundTag save(CompoundTag t) {
        t.putInt("schema", SCHEMA);
        fronts.save(t);raid.save(t);territory.save(t);
        t.putLongArray("helicopterSlot",helicopter);
        t.putLongArray("interceptor",interceptor);
        if(!escorts.isEmpty()){
            var list=new net.minecraft.nbt.ListTag();
            escorts.forEach((slot,v)->list.add(v.save(slot)));
            t.put("escorts",list);
        }
        for (int z = 0; z < main.length; z++) if (main[z] >= 0) t.putInt("main" + z, main[z]);
        java.util.Set<Integer> slots = new java.util.TreeSet<>(seeds.keySet());
        slots.addAll(siege.keySet());
        slots.addAll(taken);
        for (int s : slots) {
            CompoundTag c = new CompoundTag();
            int[] a = seeds.get(s);
            if (a != null && a.length > 0) c.putIntArray("seeds", a);
            int[] b = siege.get(s);
            if (b != null) c.putIntArray("siege", b);
            if (taken.contains(s)) c.putBoolean("taken", true);
            t.put("s" + s, c);
        }
        return t;
    }

    static CampaignSiegeData load(CompoundTag t) {
        CampaignSiegeData d = new CampaignSiegeData();
        for (int z = 0; z < d.main.length; z++) if (t.contains("main" + z)) d.main[z] = t.getInt("main" + z);
        for (String k : t.getAllKeys()) {
            if (!k.startsWith("s") || k.equals("schema")) continue;
            int s;
            try { s = Integer.parseInt(k.substring(1)); } catch (NumberFormatException e) { continue; }
            CompoundTag c = t.getCompound(k);
            if (c.contains("seeds")) d.seeds.put(s, c.getIntArray("seeds"));
            if (c.contains("siege")) d.siege.put(s, c.getIntArray("siege"));
            if (c.getBoolean("taken")) d.taken.add(s);
        }
        var escorts=t.getList("escorts",10);
        for(int i=0;i<escorts.size();i++){
            var row=escorts.getCompound(i);
            int slot=row.getInt("slot");
            var v=FrontTank.load(row);
            if(slot>=0 && slot<CampaignCityData.SLOTS && v!=null && v.home)d.escorts.put(slot,v);
        }
        long[] timers=t.getLongArray("helicopterSlot");
        System.arraycopy(timers,0,d.helicopter,0,Math.min(timers.length,d.helicopter.length));
        long[] cap=t.getLongArray("interceptor");
        System.arraycopy(cap,0,d.interceptor,0,Math.min(cap.length,d.interceptor.length));
        d.fronts.load(t);d.raid.load(t);d.territory.load(t,d.taken);
        return d;
    }

    /** A town slot given up (undone, sited anew): its siege is forgotten, and it stops being its zone's main town. */
    void forget(int slot) {
        seeds.remove(slot);
        siege.remove(slot);
        taken.remove(slot);
        fronts.forget(slot);fronts.logistics.forget(slot);territory.forget(slot);
        for (int z = 0; z < main.length; z++) if (main[z] == slot) main[z] = -1;
        setDirty();
    }
}
