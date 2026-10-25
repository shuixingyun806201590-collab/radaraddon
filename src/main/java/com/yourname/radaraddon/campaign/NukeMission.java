package com.yourname.radaraddon.campaign;

/**
 * The stronghold side mission after wave AT_WAVE (CZ-1, user 10-25 "在第四波结束就会要求拦截敌方核弹机", in place of the bombing-zone
 * side mission there): one jh17-nuke comes in from ENTRY_R out, flown by the ground-attack AI once real (GA-7 low run-in and over-the-
 * shoulder toss at the node's centre), straight in at the node while virtual. Rules only, no Minecraft types (the tests compile it
 * alone); CampaignFront.nukeSide feeds {@link #step} once a second and acts on the transitions.
 * <ul>
 * <li>Won: the bomber shot down before it lets go (pool POOL by presence, its killer's bounty x KILL_MULT), or the bomb gone without a
 * detonation by DUD after its expected impact (shot down / a dud).</li>
 * <li>Lost: the bomb detonates (AiNukeTag.NODE: CampaignFront.nukeHit), or, dropped while virtual, at its impact time: this contest is
 * lost and the node rebuilds after {@link #repair} (user 10-25 "只不过会晚一点再重新建立PAC系统": no permanent nuclear ruin).</li>
 * <li>Withdrawn: not dropped within {@link #timeout}, or the hull gone without a kill: the mission ends without a reward.</li>
 * </ul>
 * Top-level class.
 */
public final class NukeMission {
    /** Site nukeState: none, approaching, low run-in (inside RUNIN_R), pulling up, bomb away, over (won or withdrawn), the bomb went off. */
    public static final int NONE=0,INBOUND=1,RUNIN=2,TOSS=3,AWAY=4,DONE=5,FAILED=6;
    /** The wave whose end starts it. */
    public static final int AT_WAVE=4;
    public static final String BLUEPRINT="default:jh17-nuke";
    /** Entry: ENTRY_R m out (the slot types come in at 2.6 km: time to intercept), ENTRY_ALT m over the node. */
    public static final double ENTRY_R=6000,ENTRY_ALT=220;
    /** The low run-in starts inside RUNIN_R m; a virtual bomber inside VIRTUAL_DROP_R m counts as having tossed. */
    public static final double RUNIN_R=2500,VIRTUAL_DROP_R=1500;
    /** The bomber's hit points against a normal fighter's. */
    public static final double HP_SCALE=1.5;
    /**
     * Bomb flight time from release to burst and the wait after it before the bomb counts as stopped (ticks). 10-25 log: released
     * 20:47:30.4, burst 20:47:48.9 at about 16 TPS = about 295 ticks; the 22 s first guess (GaPlanner.NUKE_TOF) left 7 s on the clock.
     */
    public static final long TOF=15*20,DUD=60*20;
    /** Reward pool (cheques, split by presence) and the killer's bounty multiplier. */
    public static final int POOL=8000,KILL_MULT=3;

    private NukeMission(){}

    /** No toss by then: the bomber withdraws (ticks). */
    public static long timeout(boolean fast){return fast?4*60*20:10*60*20;}
    /** The node rebuilds this long after the bomb went off (ticks; the normal loss is CampaignSiege.repairTicks). */
    public static long repair(boolean fast){return fast?90*20:15*60*20;}
    public static boolean active(int state){return state>=INBOUND&&state<=AWAY;}

    /**
     * This second's state. destroyed: the bomber was shot down; gone: it is no longer flying (shot down, removed, vanished); live: a real
     * hull; dropped / tossing: the AI flying it has let the bomb go / is pulling up; dist: flat metres to the node; impact: the bomb's
     * expected impact clock (AWAY); virtualBomb: dropped while virtual (no bomb entity, the detonation is the campaign's).
     */
    public static int step(int state,boolean destroyed,boolean gone,boolean live,boolean dropped,boolean tossing,double dist,long clock,long start,long impact,boolean virtualBomb,boolean fast){
        if(state==AWAY){
            if(virtualBomb)return clock>=impact?FAILED:AWAY;
            return clock>=impact+DUD?DONE:AWAY;
        }
        if(!active(state))return state;
        if(dropped)return AWAY;
        if(destroyed||gone)return DONE;
        if(!live&&dist<=VIRTUAL_DROP_R)return AWAY;
        if(clock-start>=timeout(fast))return DONE;
        int at=tossing?TOSS:dist<=RUNIN_R?RUNIN:INBOUND;
        return Math.max(state,at);
    }

    /** Won (a reward) on the way to DONE: shot down before the bomb was away, or the bomb stopped. */
    public static boolean won(int was,boolean destroyed){return was==AWAY||destroyed;}
}
