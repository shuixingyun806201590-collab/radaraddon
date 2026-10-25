package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import java.util.*;

public final class CampaignRewards {
    private CampaignRewards(){}
    /** Settles the kill once; every online contributor gets a kill notice (largest damage share = the kill, the rest assists). */
    public static void destroyed(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.settled)return;u.settled=true;u.destroyed=true;u.hp=0;u.radiating=false;u.pending=new CompoundTag();if(u.ace)CampaignAce.downed(l,u);
        for(var known:d.intel.entrySet()){CompoundTag c=known.getValue().get(u.contact);if(c!=null&&(d.clock-c.getLong("seen")<=60||u.damage.containsKey(known.getKey()))){c.putBoolean("destroyed",true);c.putLong("seen",d.clock);}}
        double total=u.damage.values().stream().mapToDouble(Double::doubleValue).sum();if(total<=0){d.setDirty();return;}
        String key=u.kind.rewardKey();int bounty=u.ace?CampaignAce.REWARD_MULT:CampaignFront.nukeBomber(d,u)?NukeMission.KILL_MULT:1;int money=(int)d.config.get(key+"_cheques")*bounty,rp=(int)d.config.get(key+"_rp")*bounty,remainingMoney=money,remainingRp=rp;
        List<Map.Entry<UUID,Double>> shares=new ArrayList<>(u.damage.entrySet());shares.sort(Map.Entry.comparingByKey());
        int top=0;for(int i=1;i<shares.size();i++)if(shares.get(i).getValue()>shares.get(top).getValue())top=i;
        boolean notify=l!=null&&KillFeed.claim(l,u.shipId); // one notice per hull: TAOV's destruction hook may report the same kill
        for(int i=0;i<shares.size();i++){var s=shares.get(i);boolean last=i==shares.size()-1;int m=last?remainingMoney:(int)Math.floor(money*s.getValue()/total),r=last?remainingRp:(int)Math.floor(rp*s.getValue()/total);remainingMoney-=m;remainingRp-=r;
            UUID id=UUID.nameUUIDFromBytes((u.id+":"+s.getKey()).getBytes(java.nio.charset.StandardCharsets.UTF_8));CompoundTag w=new CompoundTag();w.putUUID("player",s.getKey());w.putInt("money",m);w.putInt("rp",r);w.putBoolean("paid",false);d.rewards.putIfAbsent(id,w);
            ServerPlayer killer=!notify?null:l.getServer().getPlayerList().getPlayer(s.getKey());if(killer!=null)CampaignNetwork.sendKill(killer,new CampaignKillPacket((byte)u.kind.ordinal(),CampaignKillPacket.visual(u),i!=top,m,r));
        }d.setDirty();
    }
    private static boolean room(ServerPlayer p,int points){
        int big=points/com.yourname.radaraddon.shipyard.ShipYardConfig.STACK_TO_CHEQUE,small=points%com.yourname.radaraddon.shipyard.ShipYardConfig.STACK_TO_CHEQUE,empty=0;
        for(var item:p.getInventory().items){if(item.isEmpty()){empty++;continue;}if(item.hasTag())continue;int free=Math.max(0,item.getMaxStackSize()-item.getCount());if(item.is(ChequeCurrency.stackItem()))big=Math.max(0,big-free);else if(item.is(ChequeCurrency.chequeItem()))small=Math.max(0,small-free);}
        return (big+63)/64+(small+63)/64<=empty;
    }
    public static void deliver(ServerLevel l,CampaignSavedData d){
        boolean changed=false;
        // Paid rows are dropped: the player's persisted receipts already block a repeat, and a settled unit never re-issues rewards.
        for(var it=d.rewards.entrySet().iterator();it.hasNext();){var row=it.next();
            CompoundTag w=row.getValue();if(w.getBoolean("paid")){it.remove();d.setDirty();continue;}ServerPlayer p=l.getServer().getPlayerList().getPlayer(w.getUUID("player"));if(p==null)continue;
            CompoundTag persisted=p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);CompoundTag receipts=persisted.getCompound("CampaignRewards");String key=row.getKey().toString();CompoundTag before=receipts.copy();
            // Money and research points settle independently: a full inventory no longer holds the points back, and a missing bridge/currency never blocks forever.
            if(!receipts.getBoolean(key+"m")){int money=w.getInt("money");
                if(money<=0||!ChequeCurrency.itemsPresent()){receipts.putBoolean(key+"m",true);w.putInt("money",0);} // nothing to give without the currency mod
                else if(room(p,money)){ChequeCurrency.giveChequePoints(p,money);receipts.putBoolean(key+"m",true);}
                else if(!w.getBoolean("fullNotified")){w.putBoolean("fullNotified",true);d.setDirty();p.sendSystemMessage(Component.literal("§e战役战果：背包已满，"+money+" 券待领（腾出空位后自动发放）"));}}
            if(!receipts.getBoolean(key+"r")){int rp=w.getInt("rp");if(rp<=0||TaovFactionBridge.giveResearchPoints(p,rp))receipts.putBoolean(key+"r",true);else if(!TaovFactionBridge.available()){receipts.putBoolean(key+"r",true);w.putInt("rp",0);}} // the message reports only what was given
            persisted.put("CampaignRewards",receipts);p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG,persisted);
            changed|=!before.equals(receipts);
            if(receipts.getBoolean(key+"m")&&receipts.getBoolean(key+"r")){w.putBoolean("paid",true);p.sendSystemMessage(Component.literal("战役战果：+"+w.getInt("money")+" 券，+"+w.getInt("rp")+" 研发点"));it.remove();d.setDirty();}
        }
        if(changed)l.getServer().getPlayerList().saveAll();
    }
}
