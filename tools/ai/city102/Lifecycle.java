import java.util.*;

// check.py inserts the production retry branch, cleanup and final shape path.
// The fixture owns only game boundaries and the mutable fields they access.
public class Lifecycle {
    static class ServerLevel {}
    static class CityParams { static final int TOWN_RADIUS = 380; }
    static final int MAX_ATTEMPTS = 3;
    static class CampaignCityData {
        static final int BUILT = 2;
        int[] shapeTotal = {2}, shapeCursor = {0}, radius = {160}, state = {1};
        void setDirty() {}
    }
    static class Plan { String name = "Harbour"; Object station = new Object(); }
    static class Terrain { Set<Long> blocked = Set.of(42L); }
    static class CampaignCityWork {
        Plan plan = new Plan();
        Object chart = new Object(), paletteStates = new Object();
        int[] ox={1}, oy={2}, oz={3}, oid={5}, vorder={0}, vstart={0};
        boolean[] soft={true};
        long[] fixtures={4};
        Map<Long,int[]> byChunk = new HashMap<>(Map.of(1L,ox,2L,oy));
        List<Long> order = new ArrayList<>(byChunk.keySet());
        Terrain heights = new Terrain();
        int attempts;
        boolean blockedSome, pondsReleased;
        CampaignCityFarWork far, localShapes;
        void releasePondDependencies() { pondsReleased = true; }
        // DISCARD
    }
    static class CampaignCityFarWork {
        int cursor;
        boolean released;
        static CampaignCityFarWork loadedShapes(UUID key) { return new CampaignCityFarWork(); }
        void resumeShapes(int n,int total) { assert total == 2; cursor = n; }
        boolean shapes(ServerLevel l,CampaignCityWork w,boolean ready,boolean remote) { return ++cursor == 2; }
        int completedShapes() { return cursor; }
        void release(ServerLevel l) { released = true; }
    }
    static class CampaignRailLines {
        static int calls;
        static void completed(ServerLevel l, CampaignCityData cd, int i, Object station) { assert station != null; calls++; }
    }
    static class RadarAddonMod {
        static RadarAddonMod LOGGER = new RadarAddonMod();
        void info(String text,Object... args) {}
    }
    static class CampaignCities { static void tell(ServerLevel l,int zone,String text) {} }
    static CampaignCityWork[] WORK = new CampaignCityWork[1];
    static boolean farPairBusy(int zone) { return false; }
    static String name;
    static void who(CampaignCityData cd, int zone) { name = WORK[zone].plan.name; }
    static List<Long> journal = List.of(88L);
    static List<Long> journalIfLoaded(int zone) { return journal; }
    static void startPlan(CampaignCityData cd,int zone,CampaignCityWork w) {
        assert w.plan == null && w.chart == null && w.paletteStates == null && w.soft == null;
        assert w.ox == null && w.oy == null && w.oz == null && w.oid == null;
        assert w.fixtures.length == 0 && w.byChunk.isEmpty() && w.order.isEmpty();
        assert w.heights.blocked.contains(42L);
    }
    static int verify(CampaignCityData cd,int zone,CampaignCityWork w) {
        // VERIFY
        return 1;
    }
    // FINISH
    public static void main(String[] args) {
        var data = new CampaignCityData();
        var rejected = new CampaignCityWork();
        rejected.blockedSome = true;
        var original = rejected.heights;
        assert verify(data,0,rejected) == 0 && rejected.heights == original && rejected.attempts == 1;
        assert rejected.vorder == null && rejected.vstart == null && rejected.ox == null;
        for (int radius : new int[]{160,380}) {
            name = null;
            var work = WORK[0] = new CampaignCityWork();
            var cd = new CampaignCityData();
            cd.radius[0] = radius;
            if (radius >= 380) work.far = new CampaignCityFarWork();
            assert verify(cd,0,work) == 1;
            assert work.ox != null && work.byChunk.size() == 2 && work.vorder == null && work.vstart == null;
            assert finishShapes(null,cd,0,work,true,55) == 55;
            var tail = work.far != null ? work.far : work.localShapes;
            assert WORK[0] == work && cd.shapeCursor[0] == 1 && cd.state[0] == 1 && !tail.released;
            assert finishShapes(null,cd,0,work,true,56) == 56;
            assert WORK[0] == null && cd.shapeCursor[0] == 2 && cd.state[0] == 2;
            assert work.pondsReleased && tail.released && "Harbour".equals(name);
            assert CampaignRailLines.calls == (radius >= 380 ? 1 : 0) && journal.equals(List.of(88L));
        }
        System.out.println("PASS retry, accepted index, local/remote shape resume and release");
    }
}
