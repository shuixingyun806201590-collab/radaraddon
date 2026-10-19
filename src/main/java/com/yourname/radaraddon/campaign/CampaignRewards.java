package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import java.util.*;

public final class CampaignRewards {
    private CampaignRewards(){}
    public static void destroyed(CampaignSavedData d,CampaignUnit u){
        if(u.settled)return;u.settled=true;u.destroyed=true;u.hp=0;u.radiating=false;u.pending=new CompoundTag();
        for(var known:d.intel.entrySet()){CompoundTag c=known.getValue().get(u.contact);if(c!=null&&(d.clock-c.getLong("seen")<=60||u.damage.containsKey(known.getKey()))){c.putBoolean("destroyed",true);c.putLong("seen",d.clock);}}
        double total=u.damage.values().stream().mapToDouble(Double::doubleValue).sum();if(total<=0){d.setDirty();return;}
        String key=u.kind.rewardKey();int money=(int)d.config.get(key+"_cheques"),rp=(int)d.config.get(key+"_rp"),remainingMoney=money,remainingRp=rp;
        List<Map.Entry<UUID,Double>> shares=new ArrayList<>(u.damage.entrySet());shares.sort(Map.Entry.comparingByKey());
        for(int i=0;i<shares.size();i++){var s=shares.get(i);boolean last=i==shares.size()-1;int m=last?remainingMoney:(int)Math.floor(money*s.getValue()/total),r=last?remainingRp:(int)Math.floor(rp*s.getValue()/total);remainingMoney-=m;remainingRp-=r;
            UUID id=UUID.nameUUIDFromBytes((u.id+":"+s.getKey()).getBytes(java.nio.charset.StandardCharsets.UTF_8));CompoundTag w=new CompoundTag();w.putUUID("player",s.getKey());w.putInt("money",m);w.putInt("rp",r);w.putBoolean("paid",false);d.rewards.putIfAbsent(id,w);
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
            if(!receipts.getBoolean(key+"m")){if(w.getInt("money")>0&&(!ChequeCurrency.itemsPresent()||!room(p,w.getInt("money"))))continue;ChequeCurrency.giveChequePoints(p,w.getInt("money"));receipts.putBoolean(key+"m",true);}
            if(!receipts.getBoolean(key+"r")&&(w.getInt("rp")==0||TaovFactionBridge.giveResearchPoints(p,w.getInt("rp"))))receipts.putBoolean(key+"r",true);
            persisted.put("CampaignRewards",receipts);p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG,persisted);
            changed|=!before.equals(receipts);
            if(receipts.getBoolean(key+"m")&&receipts.getBoolean(key+"r")){w.putBoolean("paid",true);p.sendSystemMessage(Component.literal("战役战果：+"+w.getInt("money")+" 券，+"+w.getInt("rp")+" 研发点"));it.remove();d.setDirty();}
        }
        if(changed)l.getServer().getPlayerList().saveAll();
    }
}
