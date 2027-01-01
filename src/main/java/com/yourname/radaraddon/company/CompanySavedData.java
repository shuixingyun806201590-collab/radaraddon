package com.yourname.radaraddon.company;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CompanySavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_company";

    public final Map<UUID, MissionSpawnLedger> ledgers = new java.util.LinkedHashMap<>();
    public final Map<UUID, CompanyProfile> companies = new HashMap<>();
    /** player UUID → company id */
    public final Map<UUID, UUID> membership = new HashMap<>();
    public final Map<String, UUID> byTeam = new HashMap<>();
    /** invitee → company id */
    public final Map<UUID, UUID> invites = new HashMap<>();

    public static CompanySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                CompanySavedData::load, CompanySavedData::new, DATA_NAME);
    }

    public static CompanySavedData get(ServerLevel level) {
        return get(level.getServer());
    }

    public CompanyProfile byId(UUID id) {
        return id == null ? null : companies.get(id);
    }

    /**
     * CALL-1：玩家本人的合同档，没有就建一个（只有本人、solo）。合同、声望、日封顶、欠款都记在这里。
     */
    public CompanyProfile personal(UUID playerId, String playerName) {
        if (playerId == null) return null;
        CompanyProfile p = byPlayer(playerId);
        if (p != null) return p;
        p = new CompanyProfile(UUID.randomUUID());
        p.solo = true;
        p.founderId = playerId;
        p.members.add(playerId);
        p.teamKey = SOLO_TEAM + playerId;
        p.name = playerName == null || playerName.isBlank() ? playerId.toString().substring(0, 8) : playerName;
        index(p);
        setDirty();
        return p;
    }

    public static final String SOLO_TEAM = "solo:";

    /**
     * CALL-1 迁移（读档时跑，幂等）：多人公司按人拆成个人档。
     * <ul>
     *   <li>创始人（无创始人时为第一个成员）留在原档：原档的 id、合同、欠款、offer、金库不动，改成 solo。</li>
     *   <li>其他成员各建一个个人档，继承原公司的声望与当日已领额度（不因拆档多出日封顶）。</li>
     *   <li>进行中/待结的轰炸合同跟接单人走（strike.acceptedBy 是谁就挪给谁）；其余合同留给创始人。</li>
     *   <li>原成员名单记进 exMembers；邀请表清空（公司功能停用）。</li>
     * </ul>
     * @return 拆出的个人档数
     */
    public int migrateToPersonal() {
        int made = 0;
        List<CompanyProfile> all = new ArrayList<>(companies.values());
        for (CompanyProfile p : all) {
            UUID owner = p.founderId != null ? p.founderId : (p.members.isEmpty() ? null : p.members.get(0));
            if (owner == null) continue;
            List<UUID> others = new ArrayList<>();
            for (UUID m : p.members) if (!m.equals(owner) && !others.contains(m)) others.add(m);
            boolean changed = !p.solo || others.size() > 0 || p.founderId == null;
            if (!changed) continue;
            for (UUID m : others) {
                membership.remove(m, p.id);
                CompanyProfile q = byPlayer(m);
                if (q == null) {
                    q = new CompanyProfile(UUID.randomUUID());
                    q.solo = true;
                    q.founderId = m;
                    q.members.add(m);
                    q.teamKey = SOLO_TEAM + m;
                    q.name = m.toString().substring(0, 8);
                    q.tradeRep = p.tradeRep;
                    q.dayId = p.dayId;
                    q.dayNetProfit = p.dayNetProfit;
                    made++;
                }
                for (Iterator<CompanyContract> it = p.contracts.iterator(); it.hasNext(); ) {
                    CompanyContract c = it.next();
                    if (c.kind == CompanyContract.Kind.BOMB && c.strike != null && m.equals(c.strike.acceptedBy)) {
                        it.remove();
                        q.contracts.add(c);
                    }
                }
                index(q);
                if (!p.exMembers.contains(m)) p.exMembers.add(m);
            }
            p.founderId = owner;
            p.members.clear();
            p.members.add(owner);
            p.solo = true;
            index(p);
        }
        if (!invites.isEmpty()) invites.clear();
        return made;
    }

    public CompanyProfile byPlayer(UUID playerId) {
        if (playerId == null) return null;
        UUID cid = membership.get(playerId);
        return cid == null ? null : companies.get(cid);
    }

    public CompanyProfile byTeam(String teamKey) {
        if (teamKey == null || teamKey.isBlank()) return null;
        UUID cid = byTeam.get(teamKey);
        return cid == null ? null : companies.get(cid);
    }

    public void index(CompanyProfile p) {
        if (p == null) return;
        companies.put(p.id, p);
        if (p.teamKey != null && !p.teamKey.isBlank()) byTeam.put(p.teamKey, p.id);
        if (p.founderId != null) membership.put(p.founderId, p.id);
        for (UUID m : p.members) membership.put(m, p.id);
    }

    public void drop(CompanyProfile p) {
        if (p == null) return;
        companies.remove(p.id);
        if (p.teamKey != null) byTeam.remove(p.teamKey, p.id);
        if (p.founderId != null) membership.remove(p.founderId, p.id);
        for (UUID m : p.members) membership.remove(m, p.id);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (CompanyProfile p : companies.values()) list.add(p.save());
        tag.put("cos", list);
        ListTag ledgersTag = new ListTag();
        for (var b : ledgers.values()) ledgersTag.add(b.save());
        tag.put("missionLedgers", ledgersTag);
        ListTag inv = new ListTag();
        for (Map.Entry<UUID, UUID> e : invites.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("p", e.getKey());
            t.putUUID("c", e.getValue());
            inv.add(t);
        }
        tag.put("inv", inv);
        tag.putBoolean("personal", true);   // CALL-1：已按人拆档（旧 jar 忽略此键）
        return tag;
    }

    public static CompanySavedData load(CompoundTag tag) {
        CompanySavedData d = new CompanySavedData();
        for (Tag t : tag.getList("missionLedgers", Tag.TAG_COMPOUND)) {
            var tagRow = (CompoundTag)t;
            if (!tagRow.hasUUID("mission") || !tagRow.hasUUID("owner")) continue;
            var b = MissionSpawnLedger.load(tagRow);
            d.ledgers.put(b.missionId, b);
        }
        ListTag list = tag.getList("cos", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompanyProfile p = CompanyProfile.load(list.getCompound(i));
            if (p != null) d.index(p);
        }
        ListTag inv = tag.getList("inv", Tag.TAG_COMPOUND);
        for (int i = 0; i < inv.size(); i++) {
            CompoundTag t = inv.getCompound(i);
            if (t.hasUUID("p") && t.hasUUID("c")) d.invites.put(t.getUUID("p"), t.getUUID("c"));
        }
        boolean wasSplit = d.migrateToPersonal() > 0 || !list.isEmpty() && !tag.getBoolean("personal");
        if (wasSplit) d.setDirty();
        return d;
    }
}
