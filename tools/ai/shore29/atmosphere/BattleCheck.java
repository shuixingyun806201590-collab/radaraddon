package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.network.SiegeFxPacket.*;
import static com.yourname.radaraddon.campaign.soldier.SoldierShout.*;
import static com.yourname.radaraddon.campaign.siege.SiegeDirector.*;

public final class BattleCheck {
    private static int count;
    private static void require(boolean ok) { if (!ok) throw new AssertionError("case " + count); count++; }

    private static int cadence(int phase, long seed) {
        BattleRhythm r = new BattleRhythm(seed);
        int near = 0, far = 0, signal = 0, bed = 0;
        for (int t = 0; t < 600; t += 20) {
            int flags = r.step(t, phase, 120);
            require((flags & 6) != 6);
            if ((flags & BattleRhythm.SIGNAL) != 0) signal++;
            if ((flags & BattleRhythm.NEAR) != 0) near++;
            if ((flags & BattleRhythm.FAR) != 0) far++;
            if ((flags & BattleRhythm.BED) != 0) bed++;
            require(r.step(t, phase, 120) == 0);
            for (int i = 1; i <= 6; i++) r.record(t + i);
        }
        if (phase == PEAK || phase == BUILD) {
            require(near > far && far > 0 && signal == 1 && bed == 29);
            require(!r.active(606));
        } else require(near + far + signal + bed == 0 && !r.active(580));
        return near + far;
    }

    public static void main(String[] args) {
        var cap=new com.yourname.radaraddon.campaign.siege.SiegeCapture();
        cap.step(14,6,cap.BASE,1);
        require(cap.status==cap.CAPTURING && cap.v > -1);
        double before=cap.v;
        cap.step(4,4,cap.BASE,1);
        require(cap.status==cap.CONTESTED && cap.v==before);
        cap.step(5,5,cap.BASE,1);
        require(cap.status==cap.BLOCKED && cap.v==before);
        cap.step(3,6,cap.BASE,1);
        require(cap.status==cap.BLOCKED && cap.v<before);
        var cfg=new com.yourname.radaraddon.campaign.CampaignConfig();
        require(cfg.get("siege_mortar_rounds")==1 && cfg.get("siege_mortar_power")==0);
        require(cfg.ticks("siege_mortar_cooldown")==120 && !cfg.set("siege_mortar_cooldown",1));
        require(!cfg.set("siege_mortar_power",1.1) && cfg.set("siege_mortar_power",.5));
        require(!cfg.set("siege_mortar_rounds",.5) && !cfg.set("siege_mortar_rounds",5));
        require(cfg.set("siege_mortar_rounds",0) && cfg.set("siege_mortar_rounds",4));
        var timer=new BattleRhythm(7);
        require((timer.step(0,PEAK,120)&BattleRhythm.NEAR)!=0);
        timer.step(20,RELAX,120);
        require((timer.step(40,PEAK,120)&6)==0 && (timer.step(119,PEAK,120)&6)==0);
        require((timer.step(120,PEAK,120)&BattleRhythm.FAR)!=0);
        for (int i = 0; i < 128; i++) {
            require(cadence(PEAK, i) > cadence(BUILD, i));
            require(cadence(RELAX, i) + cadence(-1, i) == 0);
        }
        BattleRhythm front = new BattleRhythm(42);
        front.step(11, BUILD, 120);
        for (int k = 0; k < 5; k++) front.record(13 + k);
        require(front.step(31, BUILD, 120) == 0);
        require(front.step(51, RELAX, 120) == 0);
        require((front.step(71, PEAK, 120) & BattleRhythm.SIGNAL) == 0);
        for (int k = 0; k < 20; k++) front.record(102);
        require((front.step(390, PEAK, 120) & BattleRhythm.BED) == 0);
        BattleBudget a = new BattleBudget(), b = new BattleBudget();
        for (int t = 0; t < 600; t++) {
            for (int i = 0; i < 20; i++) require(a.allow(t, SHOT, 0) == (i < 4));
            require(a.allow(t, SHOT, MG | WALL));
            require(a.allow(t, DUST, MG | WALL));
            require(!a.allow(t, SHOT, MG));
            require(b.allow(t, SHOT, MG));
            require(a.allow(t, BED, 0) == (t % 18 == 0));
            require(a.allow(t, VOICE, 1) == (t % 8 == 0));
            require(!a.allow(t, MORTAR, 0));
            require(!a.allow(t, DISTANT, 0));
            require(a.allow(t, WHISTLE, 0) == (t % 260 == 0));
        }
        require(voice(NONE) == 0 && voice(999) == 0);
        require(voice(RELOAD) == VOICE_REPLY && voice(COVERING) == VOICE_REPLY);
        require(voice(MAN_DOWN) == VOICE_ALARM && voice(GRENADE) == VOICE_ALARM);
        require(voice(SUPPRESS) == VOICE_CHARGE && voice(FLANK) == VOICE_CHARGE);
        require(voice(MOVING) == VOICE_MOVE && showing(encode(MOVING, 20), 59));
        require(!showing(encode(MOVING, 20), 60));
        System.out.println("PASS city FX tempo, expiry, per-viewer caps and voice " + count);
    }
}
