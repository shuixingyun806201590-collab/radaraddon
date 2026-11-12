import com.yourname.radaraddon.campaign.city.CityRepair;

/** CityRepair's own "nothing covers it within COVER" (package-private there), for the diagnostics in CityBlastChecks. */
final class CityRepairOpen {
    static boolean open(CityRepair.World w, int x, int y, int z) {
        for (int k = y + 1; k <= y + CityRepair.COVER; k++) if (w.cover(x, k, z)) return false;
        return true;
    }
}
