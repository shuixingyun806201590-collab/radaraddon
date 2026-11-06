import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.campaign.soldier.SoldierRoster;
import com.yourname.radaraddon.campaign.soldier.SoldierSquads;

/**
 * PL-016 S8: SiegeSim (tools/ai/siege-tests, S1's offline director model) with infantry switched on and the siege's rules as
 * they run in the game (opening garrison of a squad per sector; ground orders to the players' sector while nothing is held). Same model numbers as SiegeSim for tanks, helicopters, jets and bombers; added
 * (SOLDIER-1's own simplification, not a prediction of play): a squad ordered arrives at the target sector 45 s later; soldiers
 * count as enemies in their sector's capture (E, so five block a capture as in the game); a soldier in the players' sector dies
 * with 1-exp(-0.02 x present x skill) a second and each soldier there costs each present player 0.0012 / skill of a health bar a
 * second. At most 24 soldiers at once; the director is told infantry exists while a whole squad fits (as the runtime does).
 */
final class SoldierSiegeSim {
    final int players, sectors;
    final double skill;
    final boolean capital;
    final java.util.Random r;
    double time = -1, maxGap;
    int opening;
    int maxFoot, footOrders;

    SoldierSiegeSim(int players, double skill, boolean capital, long seed) {
        this.players = players;
        this.skill = skill;
        this.capital = capital;
        this.sectors = capital ? 8 : 6;
        this.r = new java.util.Random(seed);
        run(seed);
    }

    private void run(long seed) {
        SiegeCapture[] cap = new SiegeCapture[sectors];
        for (int i = 0; i < sectors; i++) cap[i] = new SiegeCapture();
        int[] tanks = new int[sectors], foot = new int[sectors];
        int garrison = SiegeDirector.garrison(players, capital);
        for (int i = 0; i < garrison; i++) tanks[i % sectors]++;
        // the siege's opening infantry garrison as in the game (SiegeCity.garrisonSquads, fix/siege-garrison ef96ecd5; user 11-06
        // kept it): a squad of 4 in each sector, the square first (the capital's square is this model's last sector), until 24 are
        // placed; each squad through the same consumer rule as the director's (SoldierRoster.squad)
        opening = 0;
        for (int i = sectors - 1; i >= 0; i--) {
            int n = SoldierRoster.squad(SiegeDirector.SQUAD_MIN, players, opening, false).length;
            if (n < SiegeDirector.SQUAD_MIN) break;
            foot[i] += n;
            opening += n;
        }
        java.util.List<double[]> enRoute = new java.util.ArrayList<>(), footRoute = new java.util.ArrayList<>();
        java.util.List<Double> helis = new java.util.ArrayList<>();
        double jetUntil = -1, bombUntil = -1;
        double[] hp = new double[players], back = new double[players];
        SiegeDirector dir = new SiegeDirector(seed);
        SiegeDirectorInput in = new SiegeDirectorInput();
        in.players = players; in.sectors = sectors; in.capital = capital;
        int target = 0, lastTaken = -1, taken = 0, lost = 0, dDeaths = 0, orders = 0;
        double dDamage = 0, arrive = 30, lastEvent = 0, idleFrom = 0;
        for (int t = 0; t < 120 * 60; t++) {
            int heldNow = 0;
            for (SiegeCapture c : cap) if (c.holder == SiegeCapture.OURS) heldNow++;
            if (heldNow == sectors) { time = t; break; }
            int want = -1;
            for (int i = 0; i < sectors; i++) if (cap[i].holder != SiegeCapture.FOE && tanks[i] + foot[i] > 0 && cap[i].v > -1) { want = i; break; }
            if (want < 0) for (int i = 0; i < sectors; i++) if (cap[i].holder != SiegeCapture.OURS) { want = i; break; }
            if (want < 0) { time = t; break; }
            if (want != target) { target = want; arrive = t + 30; }
            int present = 0;
            for (int p = 0; p < players; p++) if (back[p] <= t && arrive <= t) present++;
            if (present > 0) {
                int k = 0;
                for (int j = 0; j < tanks[target]; j++) if (r.nextDouble() < 1 - Math.exp(-0.0075 * present * skill)) k++;
                tanks[target] -= k;
                k = 0;
                for (int j = 0; j < foot[target]; j++) if (r.nextDouble() < 1 - Math.exp(-0.02 * present * skill)) k++;
                foot[target] -= k;
                final double pk = 0.004 * present * skill;
                helis.removeIf(u -> r.nextDouble() < pk);
            }
            final int now = t;
            helis.removeIf(u -> u <= now);
            double hurt = (0.004 * tanks[target] + 0.0012 * foot[target] + 0.0035 * helis.size() + (jetUntil > t ? 0.012 : 0) + (bombUntil > t ? 0.03 : 0)) / skill;
            for (int p = 0; p < players; p++) {
                if (back[p] > t || arrive > t) continue;
                hp[p] += hurt;
                dDamage += hurt;
                if (hp[p] >= 1) { hp[p] = 0; back[p] = t + 45 + 30; dDeaths++; }
            }
            for (java.util.Iterator<double[]> it = enRoute.iterator(); it.hasNext(); ) {
                double[] e = it.next();
                if (e[0] <= t) { tanks[(int) e[1]]++; it.remove(); }
            }
            for (java.util.Iterator<double[]> it = footRoute.iterator(); it.hasNext(); ) {
                double[] e = it.next();
                if (e[0] <= t) { foot[(int) e[1]] += (int) e[2]; it.remove(); }
            }
            int aliveFoot = 0;
            for (int v : foot) aliveFoot += v;
            for (double[] e : footRoute) aliveFoot += (int) e[2];
            maxFoot = Math.max(maxFoot, aliveFoot);
            for (int i = 0; i < sectors; i++) {
                int took = cap[i].step(i == target ? present : 0, tanks[i] + foot[i], SiegeCapture.BASE * (capital && i == sectors - 1 ? SiegeCapture.CAPITAL_SQUARE : 1), 1);
                if (took > 0) { taken++; lastTaken = i; }
                if (took < 0) lost++;
            }
            int live = enRoute.size();
            for (int v : tanks) live += v;
            int near = present > 0 ? tanks[target] + foot[target] + helis.size() : 0;
            if (near > 0) idleFrom = t;
            if (t % 5 == 4) {
                int held = 0;
                for (SiegeCapture c : cap) if (c.holder == SiegeCapture.OURS) held++;
                in.held = held; in.newTaken = taken; in.newLost = lost; in.newDeaths = dDeaths; in.newDamage = dDamage;
                in.enemiesNear = near;
                in.liveTanks = live;
                in.infantry = SoldierSquads.canOrder(aliveFoot);
                in.liveInfantry = aliveFoot;
                in.frontTarget = lastTaken >= 0 && cap[lastTaken].holder == SiegeCapture.OURS ? lastTaken : held > 0 ? firstHeld(cap) : -1;
                // CampaignCitySiege (fix/siege-garrison): with nothing held yet, ground orders (tanks and infantry) go to the sector
                // the players are in (SiegeCity.busiest)
                if (in.frontTarget < 0 && present > 0) in.frontTarget = target;
                taken = lost = dDeaths = 0;
                dDamage = 0;
                SiegeOrder o = dir.step(in, 5);
                if (o != null) {
                    orders++;
                    double gap = t - Math.max(lastEvent, idleFrom);
                    if (orders > 1) maxGap = Math.max(maxGap, gap);
                    lastEvent = t;
                    idleFrom = t;
                    if (o.kind == SiegeDirector.TANKS && o.target >= 0) for (int j = 0; j < o.count; j++) enRoute.add(new double[]{t + 60, o.target});
                    else if (o.kind == SiegeDirector.INFANTRY && o.target >= 0) {
                        int n = Math.min(SoldierSquads.size(o.count, players), SoldierSquads.room(aliveFoot));
                        if (n > 0) { footRoute.add(new double[]{t + 45, o.target, n}); footOrders++; }
                    }
                    else if (o.kind == SiegeDirector.GUN_HELI || o.kind == SiegeDirector.AA_HELI) for (int j = 0; j < o.count; j++) helis.add(t + 180.0);
                    else if (o.kind == SiegeDirector.JET) jetUntil = t + 30;
                    else if (o.kind == SiegeDirector.BOMBERS) bombUntil = t + 20;
                }
            }
        }
    }

    private static int firstHeld(SiegeCapture[] cap) {
        for (int i = 0; i < cap.length; i++) if (cap[i].holder == SiegeCapture.OURS) return i;
        return -1;
    }
}
