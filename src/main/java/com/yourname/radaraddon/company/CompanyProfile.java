package com.yourname.radaraddon.company;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 合同档案。CALL-1（用户 11-09“公司已经是废案”）起一人一档：{@link #solo} 的档只有本人；
 * 旧的多人公司在读档时按人拆开（{@link CompanySavedData#migrateToPersonal}），原成员记在 {@link #exMembers}。
 * teamKey 旧档跟 TAOV 队伍对齐，个人档为 {@code solo:<uuid>}。
 */
public final class CompanyProfile {

    public final List<DailyMission> missions = new ArrayList<>();
    long retryDayAt;
    public long missionBoardDay = -1, pendingMissionCheque, pendingMissionRp;
    public UUID activeMissionId;
    public boolean pendingFlipAnim;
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
    /** CALL-1：个人档（键 solo，旧档无此键 = 旧公司档）。 */
    public boolean solo;
    /** CALL-1：拆档前的其他成员（键 exmem，只作记录）。 */
    public final List<UUID> exMembers = new ArrayList<>();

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
        return DailyBoard.MAX_ACTIVE;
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
        t.putLong("missionDay", missionBoardDay);
        t.putBoolean("flip", pendingFlipAnim);
        if (activeMissionId != null) t.putUUID("activeMission", activeMissionId);
        t.putLong("missionMoney", pendingMissionCheque);
        t.putLong("missionRp", pendingMissionRp);
        ListTag board = new ListTag();
        for (var m : missions) board.add(m.save(true));
        t.put("missions", board);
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
        if (solo) t.putBoolean("solo", true);
        if (!exMembers.isEmpty()) {
            ListTag ex = new ListTag();
            for (UUID u : exMembers) {
                CompoundTag m = new CompoundTag();
                m.putUUID("u", u);
                ex.add(m);
            }
            t.put("exmem", ex);
        }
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
        ListTag board = t.getList("missions", Tag.TAG_COMPOUND);
        for (int i=0; i<Math.min(4, board.size()); i++) {
            DailyMission m = DailyMission.load(board.getCompound(i));
            if (m != null) p.missions.add(m);
        }
        if (!p.missions.isEmpty()) p.missionBoardDay = t.getLong("missionDay");
        p.pendingFlipAnim = t.getBoolean("flip");
        if (t.hasUUID("activeMission")) {
            DailyMission m = DailyBoard.find(p, t.getUUID("activeMission"));
            if (m != null && !m.closed && p.isFounder(m.acceptedBy)) p.activeMissionId = m.id;
        }
        p.pendingMissionCheque = Math.max(0, t.getLong("missionMoney"));
        p.pendingMissionRp = Math.max(0, t.getLong("missionRp"));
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
        p.solo = t.getBoolean("solo");
        ListTag ex = t.getList("exmem", Tag.TAG_COMPOUND);
        for (int i = 0; i < ex.size(); i++) {
            CompoundTag m = ex.getCompound(i);
            if (m.hasUUID("u")) p.exMembers.add(m.getUUID("u"));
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
