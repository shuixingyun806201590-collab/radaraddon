package com.yourname.radaraddon.campaign.client;

import net.minecraft.nbt.ListTag;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Client thread owns the queue. One worker and one coalesced replacement, even during rapid advances. */
final class XaeroRegions {
    private List<XaeroTerritory> visible=List.of();
    private ListTag shown=new ListTag(),requested=new ListTag();
    private XaeroTerrain terrain=XaeroTerrain.NONE,shownTerrain=XaeroTerrain.NONE;
    private boolean busy;
    private int session;

    List<XaeroTerritory> visible() { return visible; }
    XaeroTerrain terrain() { return terrain; }

    void clear() {
        session++;
        visible=List.of();
        shown=requested=new ListTag();
        terrain=shownTerrain=XaeroTerrain.NONE;
    }

    void update(ListTag regions,XaeroTerrain map,Executor worker,Executor client) {
        if (regions.isEmpty()) { clear(); return; }
        if (terrain==map && requested.equals(regions)) return;
        if (!requested.equals(regions)) requested=regions.copy();
        terrain=map;
        if (!busy) start(worker,client);
    }

    private void start(Executor worker,Executor client) {
        int ticket=session;
        var before=visible;
        var previous=shown;
        var next=requested;
        var source=terrain;
        boolean same=shownTerrain==source;
        busy=true;
        CompletableFuture.supplyAsync(() -> {
            List<XaeroTerritory> result=new ArrayList<>();
            for (int i=0;i<next.size();i++) {
                var tag=next.getCompound(i);
                var old=i<before.size() ? before.get(i) : null;
                result.add(same && old!=null && tag.equals(previous.get(i))
                        ? old : new XaeroTerritory(tag,source,old));
            }
            return List.copyOf(result);
        },worker).whenCompleteAsync((result,error) -> {
            busy=false;
            if (error!=null) com.mojang.logging.LogUtils.getLogger().warn("Xaero territory survey failed",error);
            else if (ticket==session) {
                visible=result;
                shown=next;
                shownTerrain=source;
            }
            if (!requested.isEmpty() && (requested!=next || terrain!=source)) start(worker,client);
        },client);
    }
}
