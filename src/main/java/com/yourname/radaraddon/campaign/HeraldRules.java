package com.yourname.radaraddon.campaign;

/**
 * CZ-3 (user 11-05: "提示敌方从某方向来，赶过去什么都没有"): when a stronghold aircraft may be announced, and what to do with one that
 * never becomes real. Pure rules (no Minecraft), top-level; CampaignHerald feeds it once a second per inbound stronghold aircraft and
 * tools/ai/test_cz3_incoming_herald.py compiles it on its own.
 *
 * The bearing and ETA are announced only once the unit is a real hull (it was announced the moment the virtual unit was created, at a
 * planned entry point, while the hull could wait minutes on the physics budget or never spawn). Time "stuck" counts only while a player
 * is within its spawn range (it should have become real by then); a unit whose spawns failed moves to a fresh entry bearing a couple of
 * times; past STUCK_GIVE_UP it is given up (no false arrow left behind), except the transport, which the wave's own transport timeout
 * replaces (CampaignFront.transports).
 */
public final class HeraldRules {
    private HeraldRules(){}
    /** Step outcomes. */
    public static final int WAIT=0,ANNOUNCE=1,REROLL=2,GIVE_UP=3,DROP=4;
    /** Stuck ticks (a player in spawn range, not real) before each new entry bearing; at most MAX_REROLL of them. */
    public static final long REROLL_AFTER=30*20;
    public static final int MAX_REROLL=2;
    /** Stuck ticks before an unannounced unit is given up. */
    public static final long STUCK_GIVE_UP=90*20;
    /** An announced unit that went back to virtual (TAOV pooled it, its hull went missing) and stays so this long, stuck, is given up. */
    public static final long LOST_GIVE_UP=60*20;

    /**
     * One step.
     * @param siteWave its stronghold is contested and in a wave (otherwise the wave's own recall/close handles the units)
     * @param alive the unit is alive (not destroyed, not retired)
     * @param leaving it is flying home or away (RETURN / EGRESS)
     * @param live it is a real hull now (CampaignUnit.live)
     * @param settling it is between virtual and real (MATERIALIZING / DEMATERIALIZING): wait, do not move or drop it
     * @param announced its bearing was already announced
     * @param stuck ticks spent not real while a player was in its spawn range (since creation, or since it went back to virtual)
     * @param spawnFailed its own spawns failed (CampaignUnit.spawnFails &gt; 0): a new entry bearing may help; a full physics budget is not helped by one
     * @param rerolls new entry bearings already taken
     * @param mayAbandon false for the transport (its wave's transport timeout replaces it)
     */
    public static int step(boolean siteWave,boolean alive,boolean leaving,boolean live,boolean settling,boolean announced,long stuck,boolean spawnFailed,int rerolls,boolean mayAbandon){
        if(!siteWave||!alive||leaving)return DROP;
        if(live)return announced?WAIT:ANNOUNCE;
        if(settling)return WAIT;
        if(announced)return mayAbandon&&stuck>=LOST_GIVE_UP?GIVE_UP:WAIT;
        if(mayAbandon&&stuck>=STUCK_GIVE_UP)return GIVE_UP;
        if(spawnFailed&&rerolls<MAX_REROLL&&stuck>=REROLL_AFTER*(rerolls+1))return REROLL;
        return WAIT;
    }
    /** ETA in whole seconds (at least 1) at the unit's cruise speed (m/s). */
    public static long etaSeconds(double distance,double speed){return Math.max(1,Math.round(distance/Math.max(1e-3,speed)));}
    /** "约 N 秒" under two minutes, "约 N 分钟" from there (chat). */
    public static String eta(double distance,double speed){long s=etaSeconds(distance,speed);return s<120?"约 "+Math.max(10,Math.round(s/10.0)*10)+" 秒":"约 "+Math.round(s/60.0)+" 分钟";}
    /** Compass word for the offset (dx east, dz south; north = -Z): same rule as CampaignFront.bearing. */
    public static String bearing(double dx,double dz){double deg=Math.toDegrees(Math.atan2(dx,-dz));int i=(int)Math.floorMod(Math.round(deg/45),8L);
        return new String[]{"北","东北","东","东南","南","西南","西","西北"}[i];}
}
