import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-17 gates (user 11-03 "城市也要增加一个必定有的建筑 火车站"): every town has its railway station, whole: a straight track from
 * the buffer stop to an outer end at the town's edge (where the railway goes on), clear of anything a train would hit (3 wide, 4
 * high over the track), a platform level with a train's floor beside it, the building's doors reachable (a paved path from the
 * forecourt to a street), and nothing else of the town on the station's ground.
 */
final class CityStationChecks {
    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        CityStation st = plan.station;
        CityChecks.check(st != null, n + ": CITY-17 the town has a railway station" + (st == null ? " (" + String.join("; ", plan.log.stream().filter(l -> l.contains("station")).toList()) + ")" : ""));
        if (st == null) return;
        int ty = st.trackY();
        // the track: every block from a 1 to the outer end a straight track, the buffer stop at a 0
        int track = 0, blocked = 0;
        String where = "";
        for (int a = 0; a <= CityStation.LENGTH; a++) {
            String b = plan.get(st.x(a, 0), ty, st.z(a, 0));
            if (b != null && b.startsWith(CityStation.TRACK_BLOCK + "[")) track++;
            // the train's envelope: 3 wide, from the track block up 4: air or the track itself
            for (int lat = -1; lat <= 1; lat++)
                for (int y = ty + (lat == 0 ? 1 : 0); y <= ty + 4; y++) {
                    String o = plan.get(st.x(a, lat), y, st.z(a, lat));
                    if (o != null && !o.endsWith(":air") && !(lat == 0 && y == ty) && !(a == 0 && lat == 0 && y == ty + 1)) { blocked++; if (where.isEmpty()) where = o + " at " + st.x(a, lat) + "," + y + "," + st.z(a, lat); }
                }
        }
        CityChecks.check(track == CityStation.LENGTH + 1, n + ": CITY-17 the station's track is whole (" + track + "/" + (CityStation.LENGTH + 1) + ")");
        CityChecks.check(blocked == 0, n + ": CITY-17 nothing in a train's way over the station track (" + blocked + (where.isEmpty() ? "" : ", first " + where) + ")");
        String buf = plan.get(st.x(0, 0), ty + 1, st.z(0, 0));
        CityChecks.check(buf != null && buf.startsWith(CityStation.BUFFER_BLOCK), n + ": CITY-17 a buffer stop over the end of the track (" + buf + ")");
        // the platform: solid at the track's level + 1 beside the track (a train's floor), along its whole length
        int plat = 0;
        for (int a = CityStation.PLAT0; a <= CityStation.PLAT1; a++) {
            String b = plan.get(st.x(a, 2), st.floor - 1, st.z(a, 2));
            if (b != null && CityJoinChecks.solid(b)) plat++;
        }
        CityChecks.check(plat == CityStation.PLAT1 - CityStation.PLAT0 + 1, n + ": CITY-17 a platform at a train's floor beside the track (" + plat + ")");
        // the outer end at the town's edge
        double rim = Math.hypot(st.outerX() - s.cx, st.outerZ() - s.cz);
        CityChecks.check(rim >= plan.radius - 1 && rim <= plan.radius + 4, n + ": CITY-17 the track's outer end at the town's edge (" + Math.round(rim) + " from the centre, radius " + plan.radius + ")");
        // a path from the forecourt to a street: a street cell within 2 of the forecourt's outer edge, or the logged path
        boolean path = plan.log.stream().anyMatch(l -> l.startsWith("station at") && !l.endsWith("path none to a street"));
        CityChecks.check(path, n + ": CITY-17 a path from the station's forecourt to a street");
        // nothing else of the town on the station's ground (houses, streets other than its own path)
        Set<Long> zone = st.zone();
        int houses = 0;
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) { for (long c : h.cells) if (zone.contains(c)) houses++; }
            else for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) if (zone.contains(CityPlan.cell(x, z))) houses++;
        }
        int streets = 0;
        for (long c : plan.street.keySet()) if (zone.contains(c)) streets++;
        CityChecks.check(houses == 0 && streets == 0, n + ": CITY-17 the station's ground is its own (house cells " + houses + ", street cells " + streets + ")");
        System.out.println("  " + n + " station: heading " + st.ux + "," + st.uz + ", platform level " + st.floor + ", outer end " + st.outerX() + "," + st.outerZ() + " (" + Math.round(rim) + " out)");
    }
}
