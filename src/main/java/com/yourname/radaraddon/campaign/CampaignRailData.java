package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RAIL-2 (user 11-05 "还要包括对路和铁路的升级 ... 主动修改地形"): the railway lines between the campaign's towns, in their own SavedData
 * file {@code radaraddon_campaign_rails} (a new file: the towns' and the roads' files are as they were).
 * <ul>
 * <li>{@code stations}: per town place (CampaignCityData) the station's outer end {x, y (track), z, outward heading} with the site it
 * belongs to (a place sited anew elsewhere has another station);</li>
 * <li>{@code lines}: each line's two towns, their stations' ends as planned, its state, and once frozen its route's nodes (x, z,
 * heading, move, track level; the plan is rebuilt from them on the generator's heights, the same every time), the columns its
 * virtual run found someone's block in, and the chunks already built.</li>
 * </ul>
 */
public final class CampaignRailData extends SavedData {
    static final int NONE = 0, PLANNING = 1, BUILDING = 3, BUILT = 4, UNDONE = 5, FAILED = 6;
    static final String[] STATES = {"无", "规划中", "", "施工中", "已建成", "已拆除", "放弃"};

    /** A town's station: its track's outer end and heading, and the site (town centre) it was planned for. */
    static final class Station {
        int siteX, siteZ, x, y, z, h;
    }

    static final class Line {
        int id, a, b, state;
        /** ax, ay, az, ah, bx, by, bz, bh: the two stations' outer ends as the line was planned. */
        int[] ends = new int[8];
        /** The frozen route: 5 ints a node. Empty until frozen. */
        int[] nodes = new int[0];
        long[] blocked = new long[0];
        final Set<Long> done = new HashSet<>();
        String why = "";

        /** Freezes a planned line's route: RailBuild's nodes {x, z, h, y, move} kept as buildLevelled takes them. */
        void freeze(List<int[]> built) {
            List<int[]> lv = levelled(built);
            nodes = new int[lv.size() * 5];
            for (int i = 0; i < lv.size(); i++) System.arraycopy(lv.get(i), 0, nodes, i * 5, 5);
        }

        /** The frozen route as buildLevelled takes it {x, z, h, move, y}: the line's blocks built again the same after a restart. */
        List<int[]> route() {
            List<int[]> out = new ArrayList<>();
            for (int i = 0; i + 4 < nodes.length; i += 5) out.add(new int[]{nodes[i], nodes[i + 1], nodes[i + 2], nodes[i + 3], nodes[i + 4]});
            return out;
        }
    }

    /** RailBuild's nodes {x, z, h, y, move} as RailPlanner.buildLevelled takes them {x, z, h, move, y}. */
    static List<int[]> levelled(List<int[]> built) {
        List<int[]> out = new ArrayList<>();
        for (int[] nd : built) out.add(new int[]{nd[0], nd[1], nd[2], nd[4], nd[3]});
        return out;
    }

    final Map<Integer, Station> stations = new LinkedHashMap<>();
    final List<Line> lines = new ArrayList<>();
    int nextId;
    int repairBefore;
    final Set<Long> linked = new HashSet<>();
    final Set<Long> restored = new HashSet<>();

    public static CampaignRailData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(CampaignRailData::load, CampaignRailData::new, "radaraddon_campaign_rails");
    }

    Line line(int id) {
        for (Line ln : lines) if (ln.id == id) return ln;
        return null;
    }

    /**
     * A line between these two stations (either way round), in any state: one undone by an OP or given up is not planned again
     * between the same two stations (a town sited anew has another station, so another line).
     */
    boolean linked(Station sa, Station sb) {
        for (Line ln : lines) if (ends(sa, sb, ln) || ends(sb, sa, ln)) return true;
        return false;
    }

    /** The line runs from {@code sa}'s outer end to {@code sb}'s as they are now. */
    static boolean ends(Station sa, Station sb, Line ln) {
        int[] e = ln.ends;
        return e[0] == sa.x && e[1] == sa.y && e[2] == sa.z && e[3] == sa.h && e[4] == sb.x && e[5] == sb.y && e[6] == sb.z && e[7] == sb.h;
    }

    /** The station recorded for a town place, if it belongs to the town now sited there. */
    Station station(int slot, int siteX, int siteZ) {
        Station s = stations.get(slot);
        return s != null && s.siteX == siteX && s.siteZ == siteZ ? s : null;
    }

    @Override public CompoundTag save(CompoundTag t) {
        t.putInt("schema", 1);
        t.putInt("next", nextId);
        t.putInt("repairBefore",repairBefore);
        t.putLongArray("linkedTracks",linked.stream().mapToLong(Long::longValue).toArray());
        t.putLongArray("restoredTracks",restored.stream().mapToLong(Long::longValue).toArray());
        CompoundTag st = new CompoundTag();
        for (Map.Entry<Integer, Station> e : stations.entrySet()) {
            Station s = e.getValue();
            st.putIntArray(Integer.toString(e.getKey()), new int[]{s.siteX, s.siteZ, s.x, s.y, s.z, s.h});
        }
        t.put("stations", st);
        ListTag ls = new ListTag();
        for (Line ln : lines) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", ln.id); c.putInt("a", ln.a); c.putInt("b", ln.b); c.putInt("state", ln.state);
            c.putIntArray("ends", ln.ends);
            c.putIntArray("nodes", ln.nodes);
            c.putLongArray("blocked", ln.blocked);
            long[] done = new long[ln.done.size()];
            int k = 0;
            for (long d : ln.done) done[k++] = d;
            c.putLongArray("done", done);
            c.putString("why", ln.why);
            ls.add(c);
        }
        t.put("lines", ls);
        return t;
    }

    static CampaignRailData load(CompoundTag t) {
        CampaignRailData d = new CampaignRailData();
        d.nextId = t.getInt("next");
        d.repairBefore = t.contains("repairBefore") ? t.getInt("repairBefore") : d.nextId;
        for(long k:t.getLongArray("linkedTracks")) d.linked.add(k);
        for(long k:t.getLongArray("restoredTracks")) d.restored.add(k);
        CompoundTag st = t.getCompound("stations");
        for (String k : st.getAllKeys()) {
            int[] v = st.getIntArray(k);
            if (v.length != 6) continue;
            Station s = new Station();
            s.siteX = v[0]; s.siteZ = v[1]; s.x = v[2]; s.y = v[3]; s.z = v[4]; s.h = v[5];
            try { d.stations.put(Integer.parseInt(k), s); } catch (NumberFormatException ignored) {}
        }
        ListTag ls = t.getList("lines", Tag.TAG_COMPOUND);
        for (int i = 0; i < ls.size(); i++) {
            CompoundTag c = ls.getCompound(i);
            Line ln = new Line();
            ln.id = c.getInt("id"); ln.a = c.getInt("a"); ln.b = c.getInt("b"); ln.state = c.getInt("state");
            int[] e = c.getIntArray("ends");
            if (e.length == 8) ln.ends = e;
            ln.nodes = c.getIntArray("nodes");
            ln.blocked = c.getLongArray("blocked");
            for (long dn : c.getLongArray("done")) ln.done.add(dn);
            ln.why = c.getString("why");
            if (ln.state == BUILDING && ln.nodes.length == 0) ln.state = NONE;   // a building line without its route plans again
            if (ln.state == PLANNING) ln.state = NONE;                          // a plan in hand is not saved: planned again
            d.lines.add(ln);
            d.nextId = Math.max(d.nextId, ln.id + 1);
        }
        return d;
    }
}
