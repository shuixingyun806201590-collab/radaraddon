package com.yourname.radaraddon.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class EconomySavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_economy";
    public static final int MAX_HARBORS = 24;

    public final List<HarborSample> harbors = new ArrayList<>();
    public final Map<UUID, EconomyProfile> profiles = new HashMap<>();
    public final Map<String, MarketSeries> market = new HashMap<>();
    public int lastTradeIdentifier;

    public static EconomySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                EconomySavedData::load, EconomySavedData::new, DATA_NAME);
    }

    public static EconomySavedData get(ServerLevel level) {
        return get(level.getServer());
    }

    public EconomyProfile profile(UUID id) {
        return profiles.computeIfAbsent(id, EconomyProfile::new);
    }

    public MarketSeries series(String itemId) {
        return market.computeIfAbsent(itemId, MarketSeries::new);
    }

    public HarborSample findHarbor(UUID id) {
        if (id == null) return null;
        for (HarborSample h : harbors) {
            if (h.id.equals(id)) return h;
        }
        return null;
    }

    public HarborSample findHarborNear(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim,
                                       net.minecraft.core.BlockPos pos, double range) {
        double r2 = range * range;
        HarborSample best = null;
        double bestD = Double.MAX_VALUE;
        for (HarborSample h : harbors) {
            if (!h.dim.equals(dim)) continue;
            double d = h.pos.distSqr(pos);
            if (d <= r2 && d < bestD) {
                bestD = d;
                best = h;
            }
        }
        return best;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.put("harbors", HarborSample.saveList(harbors));
        ListTag plist = new ListTag();
        for (EconomyProfile p : profiles.values()) plist.add(p.save());
        tag.put("profiles", plist);
        tag.putInt("tradeId", lastTradeIdentifier);
        ListTag mlist = new ListTag();
        for (MarketSeries s : market.values()) mlist.add(s.save());
        tag.put("market", mlist);
        return tag;
    }

    public static EconomySavedData load(CompoundTag tag) {
        EconomySavedData d = new EconomySavedData();
        d.harbors.addAll(HarborSample.loadList(tag.getList("harbors", Tag.TAG_COMPOUND)));
        ListTag plist = tag.getList("profiles", Tag.TAG_COMPOUND);
        for (int i = 0; i < plist.size(); i++) {
            EconomyProfile p = EconomyProfile.load(plist.getCompound(i));
            if (p != null) d.profiles.put(p.playerId, p);
        }
        d.lastTradeIdentifier = tag.getInt("tradeId");
        ListTag mlist = tag.getList("market", Tag.TAG_COMPOUND);
        for (int i = 0; i < mlist.size(); i++) {
            MarketSeries s = MarketSeries.load(mlist.getCompound(i));
            if (s != null && s.itemId != null) d.market.put(s.itemId, s);
        }
        return d;
    }
}
