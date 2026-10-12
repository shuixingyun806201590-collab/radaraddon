package com.yourname.radaraddon.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 玩家经济档案：声望、合同、周常、虚拟仓 */
public final class EconomyProfile {

    public final UUID playerId;
    public int tradeRep;
    public final List<TradeContract> contracts = new ArrayList<>();
    public final List<VirtualPosition> positions = new ArrayList<>();
    /** 周常 */
    public int weekDeliveries;
    public int weekScout;
    public int weekKindsTried;
    public long weekId;
    public boolean weekRewardClaimed;
    public final java.util.Set<String> weekItemKinds = new java.util.HashSet<>();
    /** 日盈利帽 */
    public long dayId;
    public int dayNetProfit;
    /** 当日已完成侦察合同；限制刷取但保留每日侦察玩法。 */
    public int dayScoutCompleted;

    public EconomyProfile(UUID playerId) {
        this.playerId = playerId;
    }

    public int maxActiveContracts() {
        if (tradeRep >= 40) return 3;
        if (tradeRep >= 15) return 2;
        return 1;
    }

    public int activeCount() {
        int n = 0;
        for (TradeContract c : contracts) {
            if (!c.completed && !c.claimed) n++;
        }
        return n;
    }

    public int openPositions() {
        return positions.size();
    }

    public void ensureWeek(long nowMs) {
        long wid = nowMs / (7L * 24L * 60L * 60L * 1000L);
        if (wid != weekId) {
            weekId = wid;
            weekDeliveries = 0;
            weekScout = 0;
            weekKindsTried = 0;
            weekItemKinds.clear();
            weekRewardClaimed = false;
        }
    }

    public void ensureDay(long nowMs) {
        long did = nowMs / (24L * 60L * 60L * 1000L);
        if (did != dayId) {
            dayId = did;
            dayNetProfit = 0;
            dayScoutCompleted = 0;
        }
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", playerId);
        t.putInt("rep", tradeRep);
        t.put("contracts", TradeContract.saveList(contracts));
        ListTag pos = new ListTag();
        for (VirtualPosition p : positions) pos.add(p.save());
        t.put("positions", pos);
        t.putInt("wd", weekDeliveries);
        t.putInt("ws", weekScout);
        t.putInt("wk", weekKindsTried);
        t.putLong("wid", weekId);
        t.putBoolean("wrc", weekRewardClaimed);
        t.putLong("did", dayId);
        t.putInt("dnp", dayNetProfit);
        t.putInt("dsc", dayScoutCompleted);
        ListTag kinds = new ListTag();
        for (String s : weekItemKinds) {
            CompoundTag k = new CompoundTag();
            k.putString("s", s);
            kinds.add(k);
        }
        t.put("kinds", kinds);
        return t;
    }

    public static EconomyProfile load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        EconomyProfile p = new EconomyProfile(t.getUUID("id"));
        p.tradeRep = t.getInt("rep");
        p.contracts.addAll(TradeContract.loadList(t.getList("contracts", net.minecraft.nbt.Tag.TAG_COMPOUND)));
        ListTag pos = t.getList("positions", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < pos.size(); i++) {
            VirtualPosition vp = VirtualPosition.load(pos.getCompound(i));
            if (vp != null) p.positions.add(vp);
        }
        p.weekDeliveries = t.getInt("wd");
        p.weekScout = t.getInt("ws");
        p.weekKindsTried = t.getInt("wk");
        p.weekId = t.getLong("wid");
        p.weekRewardClaimed = t.getBoolean("wrc");
        p.dayId = t.getLong("did");
        p.dayNetProfit = t.getInt("dnp");
        p.dayScoutCompleted = t.getInt("dsc");
        ListTag kinds = t.getList("kinds", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < kinds.size(); i++) {
            p.weekItemKinds.add(kinds.getCompound(i).getString("s"));
        }
        return p;
    }
}
