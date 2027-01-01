import com.yourname.radaraddon.campaign.CampaignStrikeSite;
import com.yourname.radaraddon.campaign.CampaignStrikeSites;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.CompanySnapshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** A player without a company gets their own board and can sign an order. */
public final class SoloRegression {
    public static void main(String[] a) {
        MinecraftServer server = new MinecraftServer();
        ServerPlayer p = new ServerPlayer(server, "Solo");
        CampaignStrikeSites.SITES.add(new CampaignStrikeSite(2, "Rivertown", 1000, 1000, 120, 70,
                new int[]{1000, 940}, new int[]{1000, 960}, new String[]{"广场", "A区"}, new String[]{"", "A"}));
        CompanySnapshot s = CompanyOps.snapshot(p);
        int fails = 0;
        if (!s.hasCompany) { System.out.println("FAIL solo_snapshot_has_contract_board (hasCompany=false)"); fails++; }
        DailyMission order = s.missions.stream().filter(m -> m.kind.fighter()).findFirst().orElse(null);
        if (order == null || s.missions.size()<3 || s.missions.size()>4) { System.out.println("FAIL solo_daily_offers"); fails++; }
        else {
            String msg = CompanyOps.acceptOffer(p, order.id);
            if (!order.id.equals(CompanyOps.snapshot(p).activeMissionId) || !msg.startsWith("已签发")) {
                System.out.println("FAIL solo_accepts_offer: " + msg); fails++;
            }
        }
        System.out.println("CALL-1 solo regression: " + (fails == 0 ? "PASS" : fails + " failed"));
        System.exit(fails == 0 ? 0 : 1);
    }
}
