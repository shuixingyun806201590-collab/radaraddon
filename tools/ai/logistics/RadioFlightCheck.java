package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.radionet.AirSupportCatalog;
import com.yourname.radaraddon.logistics.SupplyRules;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/** Offline. Feed fired-round counters into the production pilot hooks and receipt reader. */
public final class RadioFlightCheck {
    private static int checks;
    private static void check(boolean ok,String why) {
        if (!ok) throw new AssertionError(why);
        checks++;
    }

    @SuppressWarnings("unchecked")
    private static void receipt(int driver,Object pilot,Map<String,Integer> expected) throws Exception {
        var field = (driver == GaSupport.GA ? GaDriver.class : TacDriver.class).getDeclaredField("PILOTS");
        field.setAccessible(true);
        var pilots = (Map<Long,Object>)field.get(null);
        if (pilots.putIfAbsent(123L,pilot) != null) throw new AssertionError("not offline");
        try {
            var actual = SupportDrivers.expenditure(driver,123L);
            check(actual.equals(expected),"receipt " + actual);
            check(actual.keySet().stream().allMatch(SupplyRules::ammunition),"unstockable ammo");
        } finally {
            pilots.remove(123L);
        }
    }

    public static void main(String[] args) throws Exception {
        var models = Map.of("jh17","attack","jh17-cbu","attack","noxes-jdam","attack",
                "noxes-FOX2","fighter","rseji-AGM","rseji","ch53-lift","ch53");
        for (var e : models.entrySet())
            check(e.getValue().equals(AirSupportCatalog.model(AirSupportCatalog.BLUEPRINTS.indexOf(e.getKey()))),e.getKey());
        check(AirSupportCatalog.model(-1).isEmpty() && AirSupportCatalog.model(6).isEmpty(),"bad index");

        String belt = "createbigcannons:autocannon_cartridge";
        var g = new GaSupport(123,Vec3.ZERO);
        var a = new GaPilot(123,GaRoster.loadout("jh17"));
        a.agm.rounds = 1;
        g.before(a,1);
        check(a.agm.rounds == GaAgmStock.ROUNDS,"non-radio regression");
        a.support = g;
        g.useBaseStores(new Vec3(-500,64,0));
        a.agm.rounds = 0;
        a.shotsAgm = GaAgmStock.ROUNDS;
        a.rockets = GaSupport.ROCKETS;
        a.gunRounds = GaSupport.GUN_ROUNDS - 1;
        for (int t=0;t<1000;t++) {
            g.before(a,t);
            check(a.agm.rounds == 0,"AGM restored");
        }
        g.after(a);
        check(!g.outOfAmmo() && GaSupport.gunLeft(g,a.gunRounds) == 1,"last cartridge");
        a.gunRounds++;
        g.after(a);
        check(g.outOfAmmo() && !g.canStrike() && GaSupport.gunLeft(g,a.gunRounds) == 0,"empty attack");
        g.rtb(new Vec3(100,64,0),2000);
        check(g.egress.x < 0,"return toward original base");
        receipt(GaSupport.GA,a,Map.of("radaraddon:agmmissile_1",8,"radaraddon:rockets",28,belt,300));

        for (var name : new String[]{"jh17-cbu","noxes-jdam"}) {
            g = new GaSupport(123,Vec3.ZERO);
            g.useBaseStores(new Vec3(-500,64,0));
            a = new GaPilot(123,GaRoster.loadout(name));
            a.support = g;
            g.after(a);
            check(!g.outOfAmmo(),"fresh "+name);
            if (a.cbu) {
                a.bombsLeft = 3;
                a.bombShots = 5;
                g.after(a);
                check(!g.outOfAmmo(),"early CBU return");
                receipt(GaSupport.GA,a,Map.of("radaraddon:cluster500_bomb",5));
                a.bombsLeft = 0;
                a.bombShots = a.stick();
                receipt(GaSupport.GA,a,Map.of("radaraddon:cluster500_bomb",8));
            } else {
                a.jdamShots = 1;
                receipt(GaSupport.GA,a,Map.of("radaraddon:jdam_2",1));
            }
            g.after(a);
            check(g.outOfAmmo(),"empty "+name);
        }
        var f = new TacPilot(123);
        f.support = new GaSupport(123,GaSupport.TAC,Vec3.ZERO);
        f.support.useBaseStores(new Vec3(-500,64,0));
        f.shotsClose = f.close;
        f.shotsFar = f.far;
        f.close = f.far = 0;
        f.gunRounds = GaSupport.GUN_ROUNDS;
        for (int t=0;t<1000;t++) {
            f.support.beforeTac(f,t);
            check(f.far == 0 && f.close == 0,"fighter restored");
        }
        f.support.afterTac(f,1000);
        check(f.support.outOfAmmo(),"empty fighter");
        receipt(GaSupport.TAC,f,Map.of("radaraddon:far_missile_1",4,"radaraddon:closemissile_1",4,belt,300));
        System.out.println("RadioFlightCheck PASS "+checks);
    }
}
