package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.campaign.front.FrontRole;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Call counts at the boundary with CBC. Never installs an actual game mod. */
public class ActionsCheck {
    static int checks;
    static final ServerLevel l = new ServerLevel();
    static final FrontSite s = new FrontSite();
    static int calls() { return CampaignTankGun.count + CampaignGepardGun.LIGHT.size() + l.added.size(); }
    static void check(boolean ok) { if (!ok) throw new AssertionError("case " + (checks + 1)); checks++; }
    static void expect(FrontRole role, int expected) {
        int before = calls();
        s.role = role;
        FrontActions.act(l, CampaignSavedData.D, s, 0);
        check(calls() == before + expected);
    }
    public static void main(String[] args) {
        var p = new ServerPlayer();
        var light = FrontRole.LIGHT;
        var heavy = FrontRole.HEAVY;
        var ground = FrontRole.GROUND;
        expect(light, 0);
        l.players.add(new FakePlayer());
        expect(heavy, 0);
        l.players.add(p);
        p.exempt = true;
        expect(light, 0);
        p.exempt = false;
        p.dead = true;
        expect(heavy, 0);
        p.dead = false;
        expect(light, 1);
        expect(heavy, 1);
        check(CampaignTankGun.count == 1 && CampaignGepardGun.LIGHT.size() == 1);
        expect(ground, 0);
        CampaignCiws.hull = new CiwsVsTargeting.Aim(11, new Vec3(40,70,0), Vec3.ZERO, false,40);
        expect(ground, 0);
        p.ship = 12;
        expect(ground, 0);
        expect(light, 0);
        p.ship = 11;
        expect(ground, 1);
        check(CampaignTankGun.count == 2 && CampaignTankGun.source < 0);
        CampaignGepardGun.blocked = true;
        expect(ground, 0);
        CampaignGepardGun.blocked = false;
        l.ticking = pos -> pos.getX() < 16;
        expect(ground, 0);
        l.ticking = pos -> true;
        l.open = false;
        expect(ground, 0);
        l.open = true;
        CampaignTankGun.present = false;
        expect(ground, 0);
        CampaignTankGun.present = true;
        CampaignCiws.hull = null;
        CampaignCiws.AIR.add(new CiwsVsTargeting.Aim(21,new Vec3(8,160,0),Vec3.ZERO,true,90));
        expect(light, 0);
        CampaignCiws.AIR.add(new CiwsVsTargeting.Aim(11,new Vec3(40,230,0),Vec3.ZERO,true,165));
        expect(ground, 0);
        expect(light, 1);
        check(CampaignGepardGun.LIGHT.get(1)[1].x > 30);
        p.ship = 0;
        l.solid.add(ServerLevel.key(12,70,0));
        expect(light, 0);
        expect(heavy, 0);
        l.solid.clear();
        for(int i=0;i<CampaignCityFlak.IN_FLIGHT;i++)CampaignCityFlak.account(0,true);
        expect(heavy, 0);
        l.time=500;
        expect(heavy, 1);
        System.out.println("FrontActions checks passed " + checks);
    }
}
class FrontSite {
    long id = 1;
    FrontRole role;
    BlockPos top() {return new BlockPos(0,69,0);}
}
class CampaignVehicleBlockEntity {static final int T72_RELOAD = 160;}
class CampaignTankGun {
    static int count;
    static long source;
    static boolean present = true;
    static boolean fire(ServerLevel l, Vec3 m, Vec3 at, Vec3 vel, long from) {
        if (!present) return false;
        source = from;
        count++;
        return true;
    }
}
