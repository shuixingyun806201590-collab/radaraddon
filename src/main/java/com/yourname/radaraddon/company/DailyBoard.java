package com.yourname.radaraddon.company;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;

public final class DailyBoard {
    public static final int MAX_ACTIVE = 1;
    public static final long DAY = 24000L;

    private DailyBoard() {}

    public static DailyMission active(CompanyProfile p) {
        return find(p, p.activeMissionId);
    }

    static DailyMission find(CompanyProfile p, UUID id) {
        if (id != null) for (DailyMission m : p.missions) if (id.equals(m.id)) return m;
        return null;
    }

    static boolean refresh(CompanyProfile p, long now, Function<DailyMissionKind, DailyMission> issue) {
        long day = now / DAY;
        if (p.activeMissionId != null || day <= p.missionBoardDay || now < p.retryDayAt) return false;
        Random rng = new Random(day * 71327L ^ p.id.getLeastSignificantBits());
        ArrayList<DailyMissionKind> air = new ArrayList<>(), ground = new ArrayList<>();
        for (var kind : DailyMissionKind.values()) (kind.fighter() ? air : ground).add(kind);
        Collections.shuffle(air, rng);
        Collections.shuffle(ground, rng);
        int count = 1 + rng.nextInt(2);
        p.missions.clear();
        for (var kind : air) {
            DailyMission m = issue.apply(kind);
            if (m!=null) p.missions.add(m);
            if (p.missions.size()>=count) break;
        }
        count=p.missions.size();
        for (var kind : ground) {
            DailyMission m = issue.apply(kind);
            if (m != null) p.missions.add(m);
            if (p.missions.size() == count + 2) break;
        }
        if (count==0 || p.missions.size()!=count+2) {
            p.missions.clear();
            p.retryDayAt=now+200;
            return false;
        }
        p.missionBoardDay = day;
        p.pendingFlipAnim = true;
        return true;
    }

    static boolean accept(CompanyProfile p, UUID id, long now) {
        DailyMission m = find(p, id);
        if (m == null || m.closed || m.acceptedBy != null || p.activeMissionId != null || p.missionBoardDay != now / DAY) return false;
        p.activeMissionId = id;
        p.pendingFlipAnim = false;
        m.acceptedBy = p.founderId;
        m.deadline = now + m.limitTicks;
        return true;
    }

    static boolean finish(CompanyProfile p, UUID id, boolean pay, long now, Function<DailyMissionKind, DailyMission> issue) {
        DailyMission m = active(p);
        if (m == null || !m.id.equals(id) || pay && !m.complete) return false;
        if (pay) {
            p.pendingMissionCheque += m.cheque;
            p.pendingMissionRp += m.rp;
            p.tradeRep++;
        } else p.tradeRep = Math.max(0, p.tradeRep - 1);
        m.closed = true;
        p.activeMissionId = null;
        refresh(p, now, issue);
        return true;
    }
}
