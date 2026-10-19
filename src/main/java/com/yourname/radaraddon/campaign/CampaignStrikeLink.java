package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import java.util.UUID;

/** 空袭战区 → 战役打击节点的回调（StrikeZoneOps 调用；不反向持有战区状态）。 */
public final class CampaignStrikeLink {
    private CampaignStrikeLink(){}
    private static CampaignNode node(ServerLevel l,int id){
        if(l==null||l.dimension()!=Level.OVERWORLD||!CampaignRuntime.enabled(l))return null;
        CampaignNode n=CampaignSavedData.get(l).nodes.get(id);return n!=null&&n.strike()&&!n.disabled?n:null;
    }
    /** 打击节点受击：记下凶手并开战，由战役统一调拦截机增援。 */
    public static void damaged(ServerLevel l,int id,UUID who){
        CampaignNode n=node(l,id);if(n==null)return;CampaignSavedData d=CampaignSavedData.get(l);
        if(who!=null){n.strikeHostile=who;ServerPlayer p=l.getServer().getPlayerList().getPlayer(who);n.strikePos=p!=null&&p.serverLevel()==l?CampaignIntel.playerPos(p):n.pos;n.strikeSeen=d.clock;}
        CampaignReinforcements.engage(n,d.clock,l.getSeed(),d.config);d.setDirty();
    }
    /** 打击节点被摧毁（结算已由 StrikeZoneOps.pay 完成）：转入重建计时，重建时换位置、随机类型。 */
    public static void destroyed(ServerLevel l,int id){
        CampaignNode n=node(l,id);if(n==null)return;CampaignSavedData d=CampaignSavedData.get(l);
        n.disabled=true;n.recoverAt=d.clock+d.config.ticks("recovery");d.setDirty();
    }
}
