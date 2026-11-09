import com.yourname.radaraddon.campaign.CampaignStrikeSite;
import com.yourname.radaraddon.campaign.CampaignStrikeSites;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.CompanySnapshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * CALL-1 regression (uses only API that existed before CALL-1): a player who never founded or joined a company opens the
 * call radio, gets offers, takes a bombing contract. Before CALL-1 the snapshot says hasCompany=false with no offers and
 * acceptOffer answers "先成立或加入公司".
 */
public final class SoloRegression {
    public static void main(String[] a) {
        MinecraftServer server = new MinecraftServer();
        ServerPlayer p = new ServerPlayer(server, "Solo");
        CampaignStrikeSites.SITES.add(new CampaignStrikeSite(2, "Rivertown", 1000, 1000, 120, 70,
                new int[]{1000, 940}, new int[]{1000, 960}, new String[]{"广场", "A区"}, new String[]{"", "A"}));
        CompanySnapshot s = CompanyOps.snapshot(p);
        int fails = 0;
        if (!s.hasCompany) { System.out.println("FAIL solo_snapshot_has_contract_board (hasCompany=false)"); fails++; }
        CompanyOffer bomb = null;
        for (CompanyOffer o : s.offers) if (o.kind == CompanyContract.Kind.BOMB) bomb = o;
        if (bomb == null) { System.out.println("FAIL solo_gets_bomb_offer (" + s.offers.size() + " offers)"); fails++; }
        else {
            String msg = CompanyOps.acceptOffer(p, bomb.id);
            if (msg == null || !msg.startsWith("§a")) { System.out.println("FAIL solo_accepts_offer: " + msg); fails++; }
        }
        System.out.println("CALL-1 solo regression: " + (fails == 0 ? "PASS" : fails + " failed"));
        System.exit(fails == 0 ? 0 : 1);
    }
}
