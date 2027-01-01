package com.yourname.radaraddon.client;

import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.DailyMission;
import java.util.UUID;

/** Both receipts belong to one signed order, even across late full and light snapshots. */
final class DailyMissionCueState {
    static final int FIRST=1, VEHICLE=2;
    static final int DURATION=5000;
    private DailyMission mission;
    private boolean firstShown,vehicleShown,vehicleWaiting;
    private long start=-1;

    void accept(CompanySnapshot snapshot) {
        DailyMission next=null;
        if (snapshot!=null && snapshot.activeMissionId!=null) {
            for (var m:snapshot.missions) {
                if (m.id.equals(snapshot.activeMissionId) && !m.closed && m.acceptedBy!=null
                        && (m.complete || m.deadline>snapshot.gameTime)) {
                    next=m;
                    break;
                }
            }
        }
        if (next==null || mission==null || !next.id.equals(mission.id) || !next.acceptedBy.equals(mission.acceptedBy)) {
            firstShown=vehicleShown=vehicleWaiting=false;
            start=-1;
        }
        mission=next;
        if (next!=null) {
            firstShown|=next.firstCueShown;
            vehicleShown|=next.vehicleCueShown;
        }
    }

    DailyMission current(UUID owner) {
        return mission!=null && mission.acceptedBy.equals(owner) ? mission : null;
    }

    boolean needsVehicle() { return !vehicleShown && !vehicleWaiting; }

    int next(long now,boolean visible,boolean engine) {
        if (mission==null) return 0;
        if (engine && !vehicleShown) vehicleWaiting=true;
        if (!visible || start>=0 && now-start<DURATION) return 0;
        if (!firstShown) {
            start=now;
            firstShown=true;
            return FIRST;
        }
        if (vehicleWaiting && !vehicleShown) {
            start=now;
            vehicleShown=true;
            vehicleWaiting=false;
            return VEHICLE;
        }
        return 0;
    }

    float alpha(long now) {
        long t=now-start;
        if (start<0 || t<=0 || t>=DURATION) return 0;
        float f=Math.min(1f,Math.min(t/300f,(DURATION-t)/700f));
        return f*f*(3-2*f);
    }
}
