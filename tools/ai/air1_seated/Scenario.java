package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/** AIR-1: the real legalShip / legalPlayer / roles bodies (transplanted by the test) judged on world positions, not shipyard ones. */
public final class Scenario {
    static int fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fail++; }
    static final double YARD = 28_700_000;

    public static void main(String[] a) {
        Vec3 site = new Vec3(1000, 64, 2000);
        CampaignAiPilots.fly(77L, site);
        // seated in a VS car 800 m from the site: raw position in the shipyard, playerPos converts it
        ServerPlayer seated = new ServerPlayer(new Vec3(YARD + 12, 70, YARD - 40), new Vec3(1800, 65, 2000), 501L, false, false);
        // standing on a VS deck 900 m out: raw already world
        ServerPlayer deck = new ServerPlayer(new Vec3(1000, 66, 2900), new Vec3(1000, 66, 2900), 502L, false, false);
        // seated, but really 3.5 km out (outside RANGE 3000): the converted position must still reject it
        ServerPlayer far = new ServerPlayer(new Vec3(YARD + 3, 70, YARD + 3), new Vec3(4500, 65, 2000), 503L, false, false);
        // seated, exempt
        ServerPlayer exempt = new ServerPlayer(new Vec3(YARD, 70, YARD), new Vec3(1100, 65, 2000), 504L, true, false);
        // on foot 500 m out
        ServerPlayer foot = new ServerPlayer(new Vec3(1500, 64, 2000), new Vec3(1500, 64, 2000), 0L, false, false);
        // seated in a VS jet 1 km out, airborne
        ServerPlayer pilot = new ServerPlayer(new Vec3(YARD - 9, 300, YARD + 9), new Vec3(1000, 300, 3000), 505L, false, true);
        ServerLevel l = new ServerLevel();
        l.list.add(seated); l.list.add(deck); l.list.add(far); l.list.add(exempt); l.list.add(foot); l.list.add(pilot);

        check(CampaignAiPilots.legalShip(l, 77L, 501L), "legalShip: a seated player's VS vehicle 800 m from the site is a target (shipyard raw position)");
        check(CampaignAiPilots.legalShip(l, 77L, 502L), "legalShip: a vehicle whose player stands on the deck is a target");
        check(!CampaignAiPilots.legalShip(l, 77L, 503L), "legalShip: a seated player's vehicle 3.5 km out stays out of reach");
        check(!CampaignAiPilots.legalShip(l, 77L, 504L), "legalShip: an exempt player's vehicle is never a target");
        check(CampaignAiPilots.legalShip(l, 77L, 505L), "legalShip: a seated pilot's VS jet 1 km out is a target (HeliSense air path)");
        check(!CampaignAiPilots.legalShip(l, 99L, 501L), "legalShip: a hull the campaign does not fly has no targets");
        check(!CampaignAiPilots.legalShip(l, 77L, 999L), "legalShip: a ship nobody is aboard is not a target");
        check(CampaignAiPilots.legalPlayer(l, 77L, foot), "legalPlayer: a player on foot 500 m out is a target");
        check(!CampaignAiPilots.legalPlayer(l, 77L, seated), "legalPlayer: a seated player is left to their vehicle (playerShip != 0)");

        // roles(): who is within ROLE_RANGE of the site decides which slot type is picked (CZ-1)
        CampaignSite s = new CampaignSite(site);
        ServerLevel onlyPilot = new ServerLevel(); onlyPilot.list.add(pilot);
        check(CampaignFront.roles(onlyPilot, CampaignSavedData.ONE, s) == CampaignSiege.ROLE_AIR, "roles: a seated pilot flying 1 km out brings ROLE_AIR (fighters first)");
        ServerLevel onlySeated = new ServerLevel(); onlySeated.list.add(seated);
        check(CampaignFront.roles(onlySeated, CampaignSavedData.ONE, s) == CampaignSiege.ROLE_GROUND, "roles: a seated driver 800 m out brings ROLE_GROUND");
        ServerLevel onlyFar = new ServerLevel(); onlyFar.list.add(far);
        check(CampaignFront.roles(onlyFar, CampaignSavedData.ONE, s) == 0, "roles: a seated player 3.5 km out brings nothing");
        System.out.println(fail == 0 ? "SCENARIO OK" : "SCENARIO FAIL " + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
