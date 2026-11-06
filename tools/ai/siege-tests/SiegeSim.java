import com.yourname.radaraddon.campaign.siege.*;

/**
 * PL-016 4.5 offline model of one siege, to check the director, not to predict play. A team of n players of one skill takes the
 * town's sectors in order (and turns back to defend a held one under attack); the enemy starts with the director's garrison of tanks and
 * gets what the director orders. Model numbers (per second): a tank in the players' sector dies with 1-exp(-0.0075 x present x
 * skill); a helicopter with 0.004 x present x skill; each present player loses (0.004 x tanks + 0.0035 x helicopters + jet /
 * bomber bursts) / skill of a health bar and dies at a full bar (back after 45 s, then 30 s on the way). Tanks ordered arrive
 * 60 s later; helicopters stay up to 180 s; a jet pass hurts for 30 s, a bomber pass for 20 s. The idle gap is time with no
 * order and no enemy near the team.
 */
final class SiegeSim {
    final int players, sectors;
    final double skill;
    final boolean capital;
    final java.util.Random r;
    // results
    double time = -1, maxGap, mMin = 9, mMax = 0, firstGap;
    int maxTanks, deaths, orders, forced;

    SiegeSim(int players, double skill, boolean capital, long seed) {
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
        int[] tanks = new int[sectors];
        int garrison = SiegeDirector.garrison(players, capital);
        for (int i = 0; i < garrison; i++) tanks[i % sectors]++;
        java.util.List<double[]> enRoute = new java.util.ArrayList<>();   // {arrive, target}
        java.util.List<Double> helis = new java.util.ArrayList<>();        // until
        double jetUntil = -1, bombUntil = -1;
        double[] hp = new double[players], back = new double[players];
        SiegeDirector dir = new SiegeDirector(seed);
        SiegeDirectorInput in = new SiegeDirectorInput();
        in.players = players; in.sectors = sectors; in.capital = capital;
        int target = 0, lastTaken = -1, taken = 0, lost = 0, dDeaths = 0;
        double dDamage = 0, arrive = 30, lastEvent = 0, idleFrom = 0;
        for (int t = 0; t < 120 * 60; t++) {
            // where the team goes: a held sector under attack first, else the first one not held
            int heldNow = 0;
            for (SiegeCapture c : cap) if (c.holder == SiegeCapture.OURS) heldNow++;
            if (heldNow == sectors) { time = t; break; }   // every sector held at once: the town is taken for good
            int want = -1;
            for (int i = 0; i < sectors; i++) if (cap[i].holder != SiegeCapture.FOE && tanks[i] > 0 && cap[i].v > -1) { want = i; break; }
            if (want < 0) for (int i = 0; i < sectors; i++) if (cap[i].holder != SiegeCapture.OURS) { want = i; break; }
            if (want < 0) { time = t; break; }
            if (want != target) { target = want; arrive = t + 30; }
            int present = 0;
            for (int p = 0; p < players; p++) if (back[p] <= t && arrive <= t) present++;
            // fighting in the players' sector
            if (present > 0) {
                int k = 0;
                for (int j = 0; j < tanks[target]; j++) if (r.nextDouble() < 1 - Math.exp(-0.0075 * present * skill)) k++;
                tanks[target] -= k;
                final double pk = 0.004 * present * skill;
                helis.removeIf(u -> r.nextDouble() < pk);
            }
            final int now = t;
            helis.removeIf(u -> u <= now);
            double hurt = (0.004 * tanks[target] + 0.0035 * helis.size() + (jetUntil > t ? 0.012 : 0) + (bombUntil > t ? 0.03 : 0)) / skill;
            for (int p = 0; p < players; p++) {
                if (back[p] > t || arrive > t) continue;
                hp[p] += hurt;
                dDamage += hurt;
                if (hp[p] >= 1) { hp[p] = 0; back[p] = t + 45 + 30; deaths++; dDeaths++; }
            }
            // ordered tanks arrive
            for (java.util.Iterator<double[]> it = enRoute.iterator(); it.hasNext(); ) {
                double[] e = it.next();
                if (e[0] <= t) { tanks[(int) e[1]]++; it.remove(); }
            }
            // capture
            for (int i = 0; i < sectors; i++) {
                int took = cap[i].step(i == target ? present : 0, tanks[i], SiegeCapture.BASE * (capital && i == sectors - 1 ? SiegeCapture.CAPITAL_SQUARE : 1), 1);
                if (took > 0) { taken++; lastTaken = i; }
                if (took < 0) lost++;
            }
            int live = enRoute.size();
            for (int v : tanks) live += v;
            maxTanks = Math.max(maxTanks, live);
            int near = present > 0 ? tanks[target] + helis.size() : 0;
            if (near > 0) idleFrom = t;
            // the director every 5 s
            if (t % 5 == 4) {
                int held = 0;
                for (SiegeCapture c : cap) if (c.holder == SiegeCapture.OURS) held++;
                in.held = held; in.newTaken = taken; in.newLost = lost; in.newDeaths = dDeaths; in.newDamage = dDamage;
                in.enemiesNear = present > 0 ? tanks[target] + helis.size() : 0;
                in.liveTanks = live;
                in.frontTarget = lastTaken >= 0 && cap[lastTaken].holder == SiegeCapture.OURS ? lastTaken : held > 0 ? firstHeld(cap) : -1;
                if (in.frontTarget < 0 && present > 0) in.frontTarget = target;   // as the runtime (a237a6b8): nothing held -> where the players are
                taken = lost = dDeaths = 0;
                dDamage = 0;
                SiegeOrder o = dir.step(in, 5);
                mMin = Math.min(mMin, dir.m);
                mMax = Math.max(mMax, dir.m);
                if (o != null) {
                    orders++;
                    if (o.forced) forced++;
                    double gap = t - Math.max(lastEvent, idleFrom);
                    if (orders == 1) firstGap = gap; else maxGap = Math.max(maxGap, gap);
                    lastEvent = t;
                    idleFrom = t;
                    if (o.kind == SiegeDirector.TANKS && o.target >= 0) for (int j = 0; j < o.count; j++) enRoute.add(new double[]{t + 60, o.target});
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
