package com.yourname.radaraddon.radionet;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 队友机的已收款账（PL-014 R6，用户 E6）：扣券后记一条，正常结算/退款后删。服务器重启时（TAOV 收回全部 AI、内存出勤表清空）
 * 上一次运行留下的条目：一轮都没打完的全额转"待退"，打过的作废；"待退"在玩家下次登录时发还。主世界一份，新键 {@link #NAME}。
 */
public final class AirSupportLedger extends SavedData {

    public static final String NAME = "radaraddon_air_support";

    /** 出勤号 → {owner, cost, used}。 */
    public final Map<Long, AirSupportLedgerEntry> open = new LinkedHashMap<>();
    /** 待退给玩家的券。 */
    public final Map<UUID, Integer> pending = new HashMap<>();
    // Only acknowledged physical removals can be retried as stock. No ship is created from this record.
    final Map<UUID,CompoundTag> handoffs=new LinkedHashMap<>();
    // A review is never a receipt for an already removed hull.
    final Map<UUID,CompoundTag> reviews=new LinkedHashMap<>();
    public long nextId = 1;

    public static AirSupportLedger get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(AirSupportLedger::load, AirSupportLedger::new, NAME);
    }

    public static AirSupportLedger load(CompoundTag tag) {
        AirSupportLedger d = new AirSupportLedger();
        d.nextId = Math.max(1, tag.getLong("next"));
        ListTag o = tag.getList("open", Tag.TAG_COMPOUND);
        for (int i = 0; i < o.size(); i++) {
            CompoundTag t = o.getCompound(i);
            if (!t.hasUUID("o")) continue;
            d.open.put(t.getLong("id"), new AirSupportLedgerEntry(t.getUUID("o"), Math.max(0, t.getInt("c")), t.getBoolean("u")));
        }
        ListTag p = tag.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < p.size(); i++) {
            CompoundTag t = p.getCompound(i);
            if (t.hasUUID("o") && t.getInt("c") > 0) d.pending.merge(t.getUUID("o"), t.getInt("c"), Integer::sum);
        }
        for(var raw:tag.getList("airDebts",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)raw;
            if(t.hasUUID("unit") && t.hasUUID("owner") && t.getLong("ship")>0 && t.getLong("sortie")>0)
                d.handoffs.put(t.getUUID("unit"),t.copy());
        }
        for(var raw:tag.getList("airReviews",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)raw;
            if(t.hasUUID("unit") && t.hasUUID("owner") && t.getLong("ship")>0 && t.getLong("sortie")>0
                    && !d.handoffs.containsKey(t.getUUID("unit")))d.reviews.put(t.getUUID("unit"),t.copy());
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("v", 1);
        tag.putLong("next", nextId);
        ListTag o = new ListTag();
        for (Map.Entry<Long, AirSupportLedgerEntry> e : open.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putLong("id", e.getKey());
            t.putUUID("o", e.getValue().owner);
            t.putInt("c", e.getValue().cost);
            t.putBoolean("u", e.getValue().used);
            o.add(t);
        }
        tag.put("open", o);
        ListTag p = new ListTag();
        for (Map.Entry<UUID, Integer> e : pending.entrySet()) {
            if (e.getValue() <= 0) continue;
            CompoundTag t = new CompoundTag();
            t.putUUID("o", e.getKey());
            t.putInt("c", e.getValue());
            p.add(t);
        }
        tag.put("pending", p);
        var debts=new ListTag();
        for(var debt:handoffs.values())debts.add(debt.copy());
        tag.put("airDebts",debts);
        var waiting=new ListTag();
        for(var review:reviews.values())waiting.add(review.copy());
        tag.put("airReviews",waiting);
        return tag;
    }

    public long take(UUID owner, int cost) {
        long id = nextId++;
        open.put(id, new AirSupportLedgerEntry(owner, cost, false));
        setDirty();
        return id;
    }

    public void markUsed(long id) {
        AirSupportLedgerEntry e = open.get(id);
        if (e != null && !e.used) {
            e.used = true;
            setDirty();
        }
    }

    /** 结清（正常结束或已当场退款）。只结一次：第二次返回 false。 */
    public boolean settle(long id) {
        boolean had = open.remove(id) != null;
        if (had) setDirty();
        return had;
    }

    /** 开服：上一次运行的未结条目——没打完一轮的全额转待退，其余作废。返回转待退的条数。 */
    public int restartSweep() {
        int n = 0;
        for (AirSupportLedgerEntry e : open.values()) {
            if (!e.used && e.cost > 0) {
                pending.merge(e.owner, e.cost, Integer::sum);
                n++;
            }
        }
        if (!open.isEmpty()) {
            open.clear();
            setDirty();
        }
        return n;
    }

    /** 取走这个玩家的待退（0 表示没有）。 */
    public int claim(UUID owner) {
        Integer c = pending.remove(owner);
        if (c != null) setDirty();
        return c == null ? 0 : c;
    }
}
