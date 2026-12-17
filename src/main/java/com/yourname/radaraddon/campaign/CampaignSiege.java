package com.yourname.radaraddon.campaign;

/**
 * 波次防守的数值表（用户 10-23，docs/ai/tasks/2026-10-23-strikezone-capture.md）。只放常量与按快速测试缩放的时长；
 * 状态机在 CampaignFront。机种下标存档（SiegeSlot.type、CampaignSite.ready），只能在末尾追加。
 */
public final class CampaignSiege {
    private CampaignSiege(){}
    public static final int WAVES=5;
    /**
     * 机种：0 FOX2、1 FOX3、2 机炮直升机、3 AGM 直升机（空中栏位）；4 炸弹、5 AGM、6 反辐射、7 精确制导（轰炸机栏位）；
     * CZ-1（用户 10-25 "把这些都接进战区争夺"）追加：8 对地攻击机 jh17、9 S-25O 攻击机、10 火箭直升机、11 防空直升机（空中栏位）；
     * 12 低空高阻弹、13 JDAM 抛投（轰炸机栏位，jh17 / noxes 按单位交替）。8 起与 2、3 号由新 AI（对地攻击 / 攻击直升机）驾驶（NEW_AI）。
     */
    public static final int TYPES=14;
    static final String[] NAME={"FOX2 战斗机","FOX3 战斗机","机炮直升机","AGM 直升机","炸弹轰炸机","AGM 轰炸机","反辐射轰炸机","精确制导轰炸机",
            "对地攻击机","S-25O 攻击机","火箭直升机","防空直升机","低空高阻弹攻击机","JDAM 抛投攻击机"};
    static final String[] BLUEPRINT={"default:noxes-FOX2","default:noxes-FOX3","default:rseji","default:rseji-AGM","default:il-28bomb","default:il-28AGM","default:il-28ARM","default:il-28jdam",
            "default:jh17","default:jh17-s25","default:rseji-rk","default:rseji-aa","default:jh17-bomb","default:jh17-jdam"};
    /** The other airframe of a type that alternates by unit (jh17 / noxes), or null. */
    static final String[] BLUEPRINT_ALT={null,null,null,null,null,null,null,null,null,null,null,null,"default:noxes-bomb","default:noxes-jdam"};
    static final CampaignKind[] KIND={CampaignKind.FIGHTER,CampaignKind.FIGHTER,CampaignKind.HELI,CampaignKind.HELI,CampaignKind.BOMBER,CampaignKind.BOMBER,CampaignKind.BOMBER,CampaignKind.BOMBER,
            CampaignKind.FIGHTER,CampaignKind.FIGHTER,CampaignKind.HELI,CampaignKind.HELI,CampaignKind.FIGHTER,CampaignKind.FIGHTER};
    /** 机种冷却（秒），死亡或返航后开始计；每过一波所有机种 −15 秒，逐波叠加。 */
    static final int[] COOLDOWN={240,360,180,360,180,360,360,360,240,300,240,300,300,360};
    /** 机种从第几波开放（定稿表）。 */
    static final int[] FROM_WAVE={1,2,1,3,2,3,4,5,1,3,2,2,2,3};
    /** Which slot a type fills: the bomber slot for 4..7, 12 and 13. */
    static final boolean[] BOMBER_SLOT={false,false,false,false,true,true,true,true,false,false,false,false,true,true};
    /**
     * What a type can attack (CZ-1, user 10-25 "如果一个机型长时间没有合适目标 比如说战斗机没有对面的玩家战斗机在空中就自行撤离 消失 替换成对地机型"):
     * ROLE_AIR players flying VS aircraft, ROLE_GROUND players on foot and their ground / sea VS vehicles. pick() prefers a type with
     * something to attack now.
     */
    static final int ROLE_AIR=1,ROLE_GROUND=2;
    static final int[] ROLE={ROLE_AIR,ROLE_AIR,ROLE_GROUND,ROLE_GROUND,ROLE_GROUND,ROLE_GROUND,ROLE_GROUND,ROLE_GROUND,
            ROLE_GROUND,ROLE_GROUND,ROLE_GROUND,ROLE_AIR|ROLE_GROUND,ROLE_GROUND,ROLE_GROUND};
    /** Types flown by the new AIs (GaDriver / HeliDriver adopt the hull): the attack helicopters 2, 3 and everything from 8. */
    static boolean newAi(int type){return type==2||type==3||type>=8;}
    static boolean bomber(int type){return type>=0&&type<TYPES&&BOMBER_SLOT[type];}
    /** The blueprint a unit of this type flies (types with two airframes alternate by the unit's contact number). */
    static String blueprint(int type,long contact){String alt=BLUEPRINT_ALT[type];return alt!=null&&Math.floorMod(contact,2L)==1?alt:BLUEPRINT[type];}
    static final String TRANSPORT="default:ch53-2",TRANSPORT_OLD="default:ch53"; // ch53-2: the ch53 turned to the common layout (nose +Z, jets forward; 10-24 it flew sideways)
    /** The transport's campaign hit points as a multiple of a helicopter's. */
    static final int TRANSPORT_HP=2;
    static final int AIR_SLOTS=2,BOMBER_SLOTS=1,CD_STEP=15;
    /** 券池：每守住一波 5000，第 5 波 15000（按本波在节点内的时长分）。 */
    static final int WAVE_POOL=5000,FINAL_POOL=15000;
    /** 运输机在节点中心这么近（水平）就开始悬停投放；轰炸机编队每架 6 枚。 */
    static final double HOVER_RANGE=100,ARRIVE=1500,SIDE_MIN=1200,SIDE_MAX=4000,SIDE_GAP=600;
    static final int FORMATION=2,FORMATION_PUNISHED=3;

    // ---- 时长（tick），快速测试另一套 ----
    static long waveTicks(CampaignSite s){return s.fast?3*60*20:12*60*20;} // 12 min (user 10-25, was 20); a running wave is clamped on load
    static long hoverTicks(CampaignSite s){return s.fast?10*20:30*20;}
    /** A transport that has not started its drop this long after taking off is replaced (it can never get there: no live slot, stuck on terrain). */
    static long transportTimeout(CampaignSite s){return s.fast?4*60*20:12*60*20;}
    static long sideTicks(CampaignSite s){return s.fast?2*60*20:8*60*20;}
    static long sideBreak(CampaignSite s){return s.fast?10*20:60*20;}
    static long repairTicks(CampaignSite s){return s.fast?30*20:5*60*20;}
    static long invulnTicks(CampaignSite s){return s.fast?60*20:10*60*20;}
    static long graceTicks(CampaignSite s){return s.fast?20*20:60*20;}
    static long noTargetTicks(CampaignSite s){return s.fast?60*20:3*60*20;}
    static long formationCooldown(CampaignSite s){return s.fast?60*20:3*60*20;}
    /** 编队成功投弹后本波结尾推后：5 分钟，支线失败过 7 分钟。 */
    static long extendTicks(CampaignSite s){long m=s.failures>0?7:5;return s.fast?m*6*20:m*60*20;}
    static long cooldown(CampaignSite s,int type){long sec=Math.max(30,COOLDOWN[type]-(long)CD_STEP*Math.max(0,s.wave-1));return s.fast?Math.max(10,sec/4)*20:Math.min(180,sec)*20;}
    static int airCap(CampaignSite s){return AIR_SLOTS+s.airExtra;}
    static int bomberCap(CampaignSite s){return BOMBER_SLOTS+s.bomberExtra;}
}
