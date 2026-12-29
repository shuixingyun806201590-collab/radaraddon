package com.yourname.radaraddon.campaign;

import java.util.Random;

/** Serial dispatch policy. No world, entities or random reroll on polling. */
public final class CampaignReinforcements {
    private CampaignReinforcements(){}
    public static void engage(CampaignNode n,long now,long seed,CampaignConfig config){
        n.lastCombat=now;
        if(n.battleStart>=0){
            // A battle opened during cooldown draws its single allowance once the cooldown expires; cooldownUntil is then spent.
            if(n.battleStart<n.cooldownUntil&&now>=n.cooldownUntil){n.reinforcementBudget=config.reinforcementBudget(new Random(seed ^ ((long)n.id<<32) ^ n.cooldownUntil));n.cooldownUntil=n.battleStart;}
            return;
        }
        n.battleStart=now;n.dispatched=0; // Only arrived() can release an outstanding dispatch.
        n.reinforcementBudget=now<n.cooldownUntil?0:config.reinforcementBudget(new Random(seed ^ ((long)n.id<<32) ^ now));
    }
    public static boolean ready(CampaignNode n,long now,CampaignConfig c){return n.battleStart>=0&&!n.disabled&&n.inTransit==null&&n.dispatched<n.reinforcementBudget&&n.dispatched<CampaignConfig.MAX_REINFORCEMENTS&&now-n.battleStart>=c.ticks("reinforcement_delay")&&now>=n.nextReinforcement;}
    public static void arrived(CampaignNode n,long now,CampaignConfig c){n.inTransit=null;n.nextReinforcement=now+c.ticks("reinforcement_gap");}
    public static void end(CampaignNode n,long now,CampaignConfig c){n.battleStart=-1;n.cooldownUntil=now+c.ticks("reinforcement_cooldown");n.reinforcementBudget=-1;/* in-flight units are ordered home by scheduler */}
}
