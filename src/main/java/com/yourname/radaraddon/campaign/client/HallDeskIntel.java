package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.campaign.DispatchDay;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

/** Read-only desk projection. Live district ownership takes priority over the slower operation chart. */
public record HallDeskIntel(int held, List<HallCityFlag> flags, List<HallContour> contours,
                            boolean capitalReady, boolean capitalSiege, boolean justLost,
                            boolean counterattack, boolean shortage, int alert, float focusU, float focusV) {
    private static final CompoundTag NONE=new CompoundTag();
    private static final HallDeskIntel EMPTY=new HallDeskIntel(0,List.of(),List.of(),
            false,false,false,false,false,0,-1,-1);
    private static WeakReference<ClientLevel> snapshotLevel=new WeakReference<>(null);
    private static WeakReference<ClientLevel> chartLevel=new WeakReference<>(null);
    private static long chartAt, lossUntil;
    private static CompoundTag lastIntel=NONE, lastChart=NONE;
    private static HallDeskIntel latest=EMPTY;

    public int total() { return flags.size(); }

    // Campaign protocol 27 has no offline plan or missed-mission buff. Air-raid cooldown,
    // ceasefire, city repair and an offline operation-board owner are unrelated timers.
    public boolean offlinePlanFull() { return false; }
    public boolean enemyBuff() { return false; }
    public boolean buffExpiring() { return false; }

    static void reset() {
        snapshotLevel.clear();
        chartLevel.clear();
        chartAt=lossUntil=0;
        lastIntel=lastChart=NONE;
        latest=EMPTY;
    }

    static void chartReceived(ClientLevel level) {
        if (level==null) return;
        if (chartLevel.get()!=level) chartLevel=new WeakReference<>(level);
        chartAt=level.getGameTime();
    }

    static void snapshot(ClientLevel level, CompoundTag before, CompoundTag next) {
        long now=level.getGameTime();
        if (snapshotLevel.get()!=level || !HallSituation.fresh(before,next.getString("dimension"),now-CampaignClient.received)) {
            snapshotLevel=new WeakReference<>(level);
            lossUntil=0;
        } else if (lost(before,next)) {
            lossUntil=now+140; // same seven-second signal as CampaignFrontHud
        }
    }

    static boolean lost(CompoundTag before, CompoundTag next) {
        for (Tag entry:next.getList("sites",Tag.TAG_COMPOUND)) {
            var site=(CompoundTag)entry;
            if (site.getInt("state")!=CampaignSite.CONTESTED || site.getInt("phase")!=CampaignSite.REPAIR) continue;
            for (Tag previous:before.getList("sites",Tag.TAG_COMPOUND)) {
                var old=(CompoundTag)previous;
                if (old.getInt("id")==site.getInt("id") && old.getInt("state")==CampaignSite.CONTESTED
                        && old.getInt("phase")!=CampaignSite.REPAIR) return true;
            }
        }
        // A failed counterattack defence changes an occupied city to hostile.
        // Do not treat a missing district in an incomplete snapshot as a loss.
        if (before.getCompound("siege").contains("defenseLeft") && !next.getCompound("siege").contains("defenseLeft")) {
            for (Tag entry:next.getList("regions",Tag.TAG_COMPOUND)) {
                var region=(CompoundTag)entry;
                int[] now=region.getIntArray("districtSites");
                for (Tag previous:before.getList("regions",Tag.TAG_COMPOUND)) {
                    var old=(CompoundTag)previous;
                    if (old.getInt("id")!=region.getInt("id")) continue;
                    int[] was=old.getIntArray("districtSites");
                    for (int i=0;i+2<now.length;i+=3) if (now[i+2]==0)
                        for (int j=0;j+2<was.length;j+=3)
                            if (was[j+2]!=0 && was[j]==now[i] && was[j+1]==now[i+1]) return true;
                }
            }
        }
        return false;
    }

    public static HallDeskIntel current() {
        ClientLevel level=Minecraft.getInstance().level;
        if (level==null || level.dimension()!=Level.OVERWORLD) return EMPTY;
        long now=level.getGameTime();
        var intel=snapshotLevel.get()==level && HallSituation.fresh(CampaignClient.state,
                level.dimension().location().toString(),now-CampaignClient.received) ? CampaignClient.state : NONE;
        // Keep the last accepted chart between daily polls. Live alarms still expire normally.
        var chart=chartLevel.get()==level && now>=chartAt && now-chartAt<=DispatchDay.TICKS
                && OperationView.atlas.getBoolean("enabled") ? OperationView.atlas : NONE;
        boolean recent=intel!=NONE && now<lossUntil;
        if (intel!=lastIntel || chart!=lastChart || recent!=latest.justLost()) {
            latest=intel==NONE && chart==NONE ? EMPTY : read(intel,chart,recent);
            lastIntel=intel;
            lastChart=chart;
        }
        return latest;
    }

    static HallDeskIntel read(CompoundTag intel, CompoundTag chart, boolean recent) {
        var cities=new LinkedHashMap<BlockPos,Boolean>();
        boolean liveCities=false;
        for (Tag entry:intel.getList("regions",Tag.TAG_COMPOUND)) {
            var region=(CompoundTag)entry;
            if (!region.contains("districtSites",Tag.TAG_INT_ARRAY)) continue;
            liveCities=true;
            int[] sites=region.getIntArray("districtSites");
            for (int j=0;j+2<sites.length;j+=3)
                cities.put(new BlockPos(sites[j],0,sites[j+1]),sites[j+2]!=0);
        }
        var report=HallSituation.read(intel);
        var siege=intel.getCompound("siege");
        boolean active=siege.contains("town") && !siege.getBoolean("paused");
        boolean counter=active && siege.contains("defenseLeft");
        BlockPos focus=report.focus()!=null ? report.focus() : report.depot();
        BlockPos capital=null;
        boolean open=false;
        for (Tag entry:chart.getList("cities",Tag.TAG_COMPOUND)) {
            var city=(CompoundTag)entry;
            var point=new BlockPos(city.getInt("x"),0,city.getInt("z"));
            if (!liveCities) cities.put(point,city.getBoolean("held"));
            if (!cities.containsKey(point)) continue;
            if (city.getBoolean("capital")) {
                capital=point;
                open=city.contains("locked") && !city.getBoolean("locked") && !city.getBoolean("held");
            }
            if (report.town()>=0 && city.getInt("id")==report.town()) focus=point;
        }
        var map=new HallDeskMap(intel,chart,cities.keySet());
        var flags=new ArrayList<HallCityFlag>();
        int held=0;
        for (var city:cities.entrySet()) {
            var p=city.getKey();
            if (city.getValue()) held++;
            flags.add(new HallCityFlag(p.getX(),p.getZ(),map.u(p.getX()),map.v(p.getZ()),
                    city.getValue(),p.equals(capital)));
        }
        boolean ready=open && held>=15 && cities.size()==held+1 && !cities.get(capital)
                && chart.getInt("expected")<=cities.size();
        return new HallDeskIntel(held,List.copyOf(flags),map.lines(),ready,active && siege.getBoolean("capital"),
                recent,counter,report.shortage(),recent ? 2 : report.alert(),
                focus==null ? -1 : map.u(focus.getX()),focus==null ? -1 : map.v(focus.getZ()));
    }
}
