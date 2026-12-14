package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Run with the mod's development classpath. A null level makes any attempted block placement fail. */
public final class WreckChecks {
    public static void main(String[] args) {
        CampaignSavedData data = new CampaignSavedData();
        for (String name : new String[]{"z90m", "ifv8", "n90m"}) {
            CampaignUnit u = defender();
            u.blueprint = "radaraddon:" + name;
            u.gvTel = 42;
            u.gvBuild = 43;
            for (int i = 0; i < 3; i++) {
                if (i == 2) u = CampaignUnit.load(u.save());
                if (CampaignGroundTanks.usesLegacyWreck(u)) throw new AssertionError(name);
                CampaignGroundTanks.died(null, data, u);
                if (u.gvTel != 0 || u.gvBuild != 0 || CampaignGroundTanks.WRECK_LAID.equals(u.diagnostic))
                    throw new AssertionError(name + " cleanup pass " + i);
            }
        }
        CampaignUnit original = defender();
        if (!CampaignGroundTanks.usesLegacyWreck(original)) throw new AssertionError("original T72");
        original.diagnostic = CampaignGroundTanks.WRECK_LAID;
        CampaignGroundTanks.died(null, data, original);
        CampaignUnit other = new CampaignUnit(UUID.randomUUID(), 2, 1, 0, CampaignKind.TOR, Vec3.ZERO);
        if (!CampaignGroundTanks.usesLegacyWreck(other)) throw new AssertionError("other static vehicle");
        System.out.println("PASS wreck cleanup: three variants, repeat destroy, save/load, T72 and static controls");
    }

    private static CampaignUnit defender() {
        CampaignUnit u = new CampaignUnit(UUID.randomUUID(), 1, 1, 0, CampaignKind.T72, Vec3.ZERO);
        u.group = SiegeTankPlan.group(1);
        u.hp = 0;
        return u;
    }
}
