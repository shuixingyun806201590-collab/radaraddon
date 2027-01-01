package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.strike.StrikeResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Resolve selection by identity across full / light refreshes, including the new UUID on acceptance. */
final class HallOrderBook {
    CompanySnapshot snapshot;
    final List<DailyMission> fighters=new ArrayList<>(2), ground=new ArrayList<>(2);
    DailyMission mission;
    private UUID developingMission;

    private void daily(CompanySnapshot next) {
        fighters.clear();
        ground.clear();
        UUID key=mission==null ? null : mission.id;
        if (next.activeMissionId!=null && (snapshot==null || !next.activeMissionId.equals(snapshot.activeMissionId))) {
            key=next.activeMissionId;
        }
        mission=null;
        if (developingMission!=null && !developingMission.equals(next.activeMissionId)) developingMission=null;
        for (var m:next.missions) {
            (m.kind.fighter() ? fighters : ground).add(m);
            if (m.id.equals(key)) mission=m;
            if (m.id.equals(next.activeMissionId) && m.strike!=null) {
                if (m.strike.photoState!=StrikeContractData.PHOTO_READY) developingMission=m.id;
                else if (m.strike.photo!=null && m.strike.photo.length>0) developingMission=null;
            }
        }
        if (mission==null && !next.missions.isEmpty()) mission=next.missions.get(0);
    }

    boolean signed(DailyMission m) { return m!=null && m.id.equals(snapshot.activeMissionId); }
    boolean canIssue() { return mission!=null && !mission.closed && snapshot.activeMissionId==null; }
    boolean canClaim() {
        return snapshot.pendingMissionCheque>0 || snapshot.pendingMissionRp>0
                || snapshot.pendingMoney>0 || snapshot.pendingRp>0;
    }

    long refreshSeconds() { return (24000-Math.floorMod(time(),24000L)+19)/20; }

    String status(DailyMission m) {
        if (signed(m)) return m.complete ? "待结算" : "执行中";
        if (m.closed) return "已结束";
        return snapshot.activeMissionId!=null ? "已锁定" : "待签发";
    }

    String clock(DailyMission m) {
        long left=signed(m) ? Math.max(0,m.deadline-time()) : m.limitTicks;
        return HallOrder.duration((left+19)/20);
    }
    final List<HallOrder> urgent=new ArrayList<>(), available=new ArrayList<>(), signed=new ArrayList<>();
    private List<HallFieldOrder> front=List.of();
    HallOrder selected;
    private CompanyOffer signing;
    // A retake reuses the same contract ID. Its last print stays available while the new film develops.
    private final Set<UUID> developing=new HashSet<>();
    private int elapsed;
    private CompanyContract scored;
    private StrikeResult result;

    // Snapshots replace the contract and its hit list. Score only once per selected snapshot.
    StrikeResult score() {
        var c=contract();
        if (scored!=c) {
            scored=c;
            result=c.strike.live();
        }
        return result;
    }
    boolean reveal;

    long time() { return snapshot.gameTime+elapsed; }

    boolean awaitingPhoto(UUID id) { return id.equals(developingMission) || developing.contains(id); }

    void update(CompanySnapshot next) {
        daily(next);
        available.clear();
        signed.clear();
        for (var o:next.offers) available.add(new HallOrder(o,null,null));
        // Preserve server order within a group.
        available.sort(Comparator.comparing(o -> o.target()==null));
        developing.removeIf(id -> next.contracts.stream().noneMatch(c -> c.id.equals(id) && !c.claimed));
        for (var c:next.contracts) {
            if (c.claimed) continue;
            signed.add(new HallOrder(null,c,null));
            var d=c.strike;
            if (d==null) continue;
            if (d.photoState!=StrikeContractData.PHOTO_READY) developing.add(c.id);
            else if (d.photo!=null && d.photo.length>0) developing.remove(c.id);
        }
        if (signing!=null && next.offers.stream().noneMatch(o -> o.id.equals(signing.id))) {
            for (var row:signed) {
                var c=row.contract();
                if (matches(signing,c) && snapshot.contracts.stream().noneMatch(prior -> prior.id.equals(c.id))) {
                    selected=row;
                    reveal=true;
                    break;
                }
            }
            signing=null;
        }
        snapshot=next;
        elapsed=0;
        priorities();
    }

    void tick() {
        // Never run an old packet's clock indefinitely if synchronisation stops.
        if (elapsed<40 && ++elapsed%20==0) priorities();
    }

    void fieldOrders(List<HallFieldOrder> orders) {
        if (front.equals(orders)) return;
        front=List.copyOf(orders);
        priorities();
    }

    private void priorities() {
        urgent.clear();
        for (var item:front) urgent.add(new HallOrder(null,null,item));
        for (var row:signed) {
            var c=row.contract();
            var d=c.strike;
            if (c.active() && d!=null && !d.settled && d.reachedTick<0 && time()>=d.startTick
                    && new HallInbox(false,false,(int)((d.remaining(time())+19)/20)).urgent()) urgent.add(row);
        }
        if (selected==null) return;
        var list=selected.field()!=null ? urgent : selected.offer()!=null ? available : signed;
        for (var row:list) if (row.same(selected)) { selected=row; return; }
        selected=null;
        signing=null;
    }

    void select(HallOrder row) {
        if (!row.same(selected)) signing=null;
        selected=row;
    }

    CompanyOffer sign() {
        signing=selected==null ? null : selected.offer();
        return signing;
    }

    CompanyContract contract() { return selected==null ? null : selected.contract(); }

    private static boolean matches(CompanyOffer o, CompanyContract c) {
        if (o.kind!=c.kind) return false;
        if (o.strike!=null) return c.strike!=null && c.strike.target.seed==o.strike.seed
                && c.strike.target.slot==o.strike.slot;
        return o.islandKey==c.islandKey && o.fromIsland==c.fromIsland && o.toIsland==c.toIsland
                && o.itemId.equals(c.itemId) && o.count==c.count && o.bonusCheque==c.bonusCheque;
    }
}
