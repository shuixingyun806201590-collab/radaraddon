package com.yourname.radaraddon.company;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 一队一家。成员用 UUID；teamKey 跟 TAOV 队伍对齐。 */
public final class CompanyProfile {

    public final UUID id;
    public String teamKey;
    public String name;
    public UUID founderId;
    public final List<UUID> members = new ArrayList<>();
    public int tradeRep;
    public int treasury;
    public final List<CompanyContract> contracts = new ArrayList<>();
    public final List<CompanyOffer> offers = new ArrayList<>();
    public long dayId;
    public int dayNetProfit;
    public long lastOfferMs;
    /** 二期：对岛援助分 / 持股基点，一期只占位。 */
    public final Map<Long, Integer> aidScore = new LinkedHashMap<>();
    public final Map<Long, Integer> shareBps = new LinkedHashMap<>();

    public CompanyProfile(UUID id) {
        this.id = id;
    }

    public boolean isMember(UUID playerId) {
        if (playerId == null) return false;
        if (founderId != null && founderId.equals(playerId)) return true;
        return members.contains(playerId);
    }

    public boolean isFounder(UUID playerId) {
        return founderId != null && founderId.equals(playerId);
    }

    public int maxActiveContracts() {
        if (tradeRep >= 40) return 3;
        if (tradeRep >= 15) return 2;
        return 1;
    }

    public int activeCount() {
        int n = 0;
        for (CompanyContract c : contracts) {
            if (c.active()) n++;
        }
        return n;
    }

    public void ensureDay(long nowMs) {
        long did = nowMs / (24L * 60L * 60L * 1000L);
        if (did != dayId) {
            dayId = did;
            dayNetProfit = 0;
            offers.clear();
        }
    }

    public void pruneContracts() {
        contracts.removeIf(c -> c.claimed || (c.failed && c.claimed));
        while (contracts.size() > 48) {
            CompanyContract oldest = null;
            for (CompanyContract c : contracts) {
                if (!c.active() && (oldest == null || c.createdAtMs < oldest.createdAtMs)) oldest = c;
            }
            if (oldest == null) break;
            contracts.remove(oldest);
        }
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("team", teamKey == null ? "" : teamKey);
        t.putString("name", name == null ? "" : name);
        if (founderId != null) t.putUUID("founder", founderId);
        ListTag mem = new ListTag();
        for (UUID u : members) {
            CompoundTag m = new CompoundTag();
            m.putUUID("u", u);
            mem.add(m);
        }
        t.put("mem", mem);
        t.putInt("rep", tradeRep);
        t.putInt("vault", treasury);
        t.put("contracts", CompanyContract.saveList(contracts));
        t.put("offers", CompanyOffer.saveList(offers));
        t.putLong("day", dayId);
        t.putInt("dnet", dayNetProfit);
        t.putLong("offerAt", lastOfferMs);
        CompoundTag aid = new CompoundTag();
        for (Map.Entry<Long, Integer> e : aidScore.entrySet()) aid.putInt(Long.toHexString(e.getKey()), e.getValue());
        t.put("aid", aid);
        CompoundTag sh = new CompoundTag();
        for (Map.Entry<Long, Integer> e : shareBps.entrySet()) sh.putInt(Long.toHexString(e.getKey()), e.getValue());
        t.put("share", sh);
        return t;
    }

    public static CompanyProfile load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        CompanyProfile p = new CompanyProfile(t.getUUID("id"));
        p.teamKey = t.getString("team");
        p.name = t.getString("name");
        if (t.hasUUID("founder")) p.founderId = t.getUUID("founder");
        ListTag mem = t.getList("mem", Tag.TAG_COMPOUND);
        for (int i = 0; i < mem.size(); i++) {
            CompoundTag m = mem.getCompound(i);
            if (m.hasUUID("u")) p.members.add(m.getUUID("u"));
        }
        p.tradeRep = t.getInt("rep");
        p.treasury = t.getInt("vault");
        p.contracts.addAll(CompanyContract.loadList(t.getList("contracts", Tag.TAG_COMPOUND)));
        p.offers.addAll(CompanyOffer.loadList(t.getList("offers", Tag.TAG_COMPOUND)));
        p.dayId = t.getLong("day");
        p.dayNetProfit = t.getInt("dnet");
        p.lastOfferMs = t.getLong("offerAt");
        CompoundTag aid = t.getCompound("aid");
        for (String k : aid.getAllKeys()) {
            try {
                p.aidScore.put(Long.parseUnsignedLong(k, 16), aid.getInt(k));
            } catch (Exception ignored) {}
        }
        CompoundTag sh = t.getCompound("share");
        for (String k : sh.getAllKeys()) {
            try {
                p.shareBps.put(Long.parseUnsignedLong(k, 16), sh.getInt(k));
            } catch (Exception ignored) {}
        }
        return p;
    }
}
