package com.yourname.radaraddon.company;

import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.economy.CommodityIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CompanySnapshot {

    public final List<DailyMission> missions = new ArrayList<>();
    public long missionBoardDay = -1, pendingMissionCheque, pendingMissionRp;
    public UUID activeMissionId;
    public boolean pendingFlipAnim;
    public boolean carriedOver;
    public boolean taovOk;
    public boolean hasCompany;
    public boolean invitePending;
    public String inviteName = "";
    public UUID companyId = new UUID(0, 0);
    public String companyName = "";
    public String teamKey = "";
    public String founderName = "";
    public int members;
    public int tradeRep;
    public int treasury;
    public int chequePoints;
    public int walletRp;
    public long pendingMoney, pendingRp;
    public String claimFeedback = "";
    public int dayNetProfit;
    public int dailyCap;
    public int maxActive;
    public int activeCount;
    public final List<String> memberNames = new ArrayList<>();
    public final List<TaovFactionBridge.Contact> contacts = new ArrayList<>();
    public final List<CompanyOffer> offers = new ArrayList<>();
    public final List<CompanyContract> contracts = new ArrayList<>();
    /** STRIKE-1：主世界游戏时间（轰炸倒计时）；是否带轰炸照片字节。 */
    public long gameTime;
    public boolean withPhotos = true;
    public static final int MAX_PHOTOS = 4;

    public static CompanySnapshot build(ServerPlayer player) {
        CompanySnapshot snap = CompanyOps.snapshot(player);
        var pending = com.yourname.radaraddon.campaign.CampaignRewards.pending(player);
        snap.pendingMoney = pending.money();
        snap.pendingRp = pending.research();
        snap.walletRp = TaovFactionBridge.researchPoints(player);
        return snap;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(taovOk);
        buf.writeBoolean(hasCompany);
        buf.writeBoolean(invitePending);
        buf.writeUtf(inviteName == null ? "" : inviteName, 40);
        buf.writeUUID(companyId == null ? new UUID(0, 0) : companyId);
        buf.writeUtf(companyName == null ? "" : companyName, 40);
        buf.writeUtf(teamKey == null ? "" : teamKey, 80);
        buf.writeUtf(founderName == null ? "" : founderName, 40);
        buf.writeVarInt(members);
        buf.writeVarInt(tradeRep);
        buf.writeVarInt(treasury);
        buf.writeVarInt(chequePoints);
        buf.writeVarInt(dayNetProfit);
        buf.writeVarInt(dailyCap);
        buf.writeVarInt(maxActive);
        buf.writeVarInt(activeCount);
        buf.writeVarInt(memberNames.size());
        for (String n : memberNames) buf.writeUtf(n == null ? "" : n, 40);
        buf.writeVarInt(contacts.size());
        for (TaovFactionBridge.Contact c : contacts) writeContact(buf, c);
        buf.writeVarInt(offers.size());
        for (CompanyOffer o : offers) o.write(buf);
        buf.writeVarInt(contracts.size());
        int photoBudget = MAX_PHOTOS;   // 每个快照最多带几张照片字节（单张 ≤16 KiB），其余靠客户端缓存/补发
        for (CompanyContract c : contracts) {
            boolean photo = withPhotos && c.strike != null && c.strike.photo != null && c.strike.photo.length > 0 && photoBudget > 0;
            if (photo) photoBudget--;
            c.write(buf, photo);
        }
        buf.writeLong(gameTime);
        buf.writeBoolean(withPhotos);
        buf.writeVarLong(pendingMoney);
        buf.writeVarLong(pendingRp);
        buf.writeVarInt(walletRp);
        buf.writeUtf(claimFeedback, 100);
        buf.writeLong(missionBoardDay);
        buf.writeBoolean(pendingFlipAnim);
        buf.writeNullable(activeMissionId, FriendlyByteBuf::writeUUID);
        buf.writeVarLong(pendingMissionCheque);
        buf.writeVarLong(pendingMissionRp);
        buf.writeByte(missions.size());
        for (var m : missions) buf.writeNbt(m.save(withPhotos));
    }

    public static CompanySnapshot read(FriendlyByteBuf buf) {
        CompanySnapshot s = new CompanySnapshot();
        s.taovOk = buf.readBoolean();
        s.hasCompany = buf.readBoolean();
        s.invitePending = buf.readBoolean();
        s.inviteName = buf.readUtf(40);
        s.companyId = buf.readUUID();
        s.companyName = buf.readUtf(40);
        s.teamKey = buf.readUtf(80);
        s.founderName = buf.readUtf(40);
        s.members = buf.readVarInt();
        s.tradeRep = buf.readVarInt();
        s.treasury = buf.readVarInt();
        s.chequePoints = buf.readVarInt();
        s.dayNetProfit = buf.readVarInt();
        s.dailyCap = buf.readVarInt();
        s.maxActive = buf.readVarInt();
        s.activeCount = buf.readVarInt();
        int mn = buf.readVarInt();
        for (int i = 0; i < mn; i++) s.memberNames.add(buf.readUtf(40));
        int cn = buf.readVarInt();
        for (int i = 0; i < cn; i++) s.contacts.add(readContact(buf));
        int on = buf.readVarInt();
        for (int i = 0; i < on; i++) s.offers.add(CompanyOffer.read(buf));
        int kn = buf.readVarInt();
        for (int i = 0; i < kn; i++) s.contracts.add(CompanyContract.read(buf));
        s.gameTime = buf.readLong();
        s.withPhotos = buf.readBoolean();
        s.pendingMoney = buf.readVarLong();
        s.pendingRp = buf.readVarLong();
        s.walletRp = buf.readVarInt();
        s.claimFeedback = buf.readUtf(100);
        s.missionBoardDay = buf.readLong();
        s.pendingFlipAnim = buf.readBoolean();
        s.activeMissionId = buf.readNullable(FriendlyByteBuf::readUUID);
        s.carriedOver = s.activeMissionId != null && s.gameTime / DailyBoard.DAY > s.missionBoardDay;
        s.pendingMissionCheque = buf.readVarLong();
        s.pendingMissionRp = buf.readVarLong();
        int count = buf.readUnsignedByte();
        if (count > 4) throw new IllegalArgumentException("mission count");
        for (int i=0; i<count; i++) {
            DailyMission m = DailyMission.load(buf.readNbt());
            if (m != null) s.missions.add(m);
        }
        return s;
    }

    private static void writeContact(FriendlyByteBuf buf, TaovFactionBridge.Contact c) {
        buf.writeLong(c.islandKey());
        buf.writeLong(c.factionId());
        buf.writeUtf(c.name(), 80);
        buf.writeUtf(c.factionName(), 80);
        buf.writeUtf(c.ethics(), 24);
        buf.writeUtf(c.status(), 24);
        buf.writeVarInt(c.x());
        buf.writeVarInt(c.z());
        buf.writeVarInt(c.dist());
        buf.writeVarInt(c.level());
        buf.writeDouble(c.friendliness());
        buf.writeBoolean(c.ally());
        buf.writeBoolean(c.metro());
        buf.writeBoolean(c.war());
        buf.writeDouble(c.food());
        buf.writeDouble(c.luxury());
        buf.writeDouble(c.steel());
        buf.writeDouble(c.parts());
        buf.writeDouble(c.bm());
    }

    private static TaovFactionBridge.Contact readContact(FriendlyByteBuf buf) {
        return new TaovFactionBridge.Contact(
                buf.readLong(), buf.readLong(),
                buf.readUtf(80), buf.readUtf(80), buf.readUtf(24), buf.readUtf(24),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readDouble(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static String itemName(String id) {
        return CommodityIds.displayName(id);
    }
}
