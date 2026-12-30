package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import com.yourname.radaraddon.shipyard.ShipYardConfig;
import net.minecraft.world.entity.player.Player;
import java.util.*;

public final class CampaignRewards {
    private CampaignRewards(){}
    /** Settles the kill once; every online contributor gets a kill notice (largest damage share = the kill, the rest assists). */
    public static void destroyed(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.settled)return;u.settled=true;u.destroyed=true;u.hp=0;u.radiating=false;u.pending=new CompoundTag();if(u.ace&&u.air==null)CampaignAce.downed(l,u);
        for(var known:d.intel.entrySet()){CompoundTag c=known.getValue().get(u.contact);if(c!=null&&(d.clock-c.getLong("seen")<=60||u.damage.containsKey(known.getKey()))){c.putBoolean("destroyed",true);c.putLong("seen",d.clock);}}
        double total=u.damage.values().stream().mapToDouble(Double::doubleValue).sum();
        if(total<=0) {
            DispatchLoss.campaign(l,u,null);
            d.setDirty();
            return;
        }
        String key=u.kind.rewardKey();int bounty=u.ace&&u.air==null?CampaignAce.REWARD_MULT:CampaignFront.nukeBomber(d,u)?NukeMission.KILL_MULT:1;int money=(int)d.config.get(key+"_cheques")*bounty,rp=(int)d.config.get(key+"_rp")*bounty,remainingMoney=money,remainingRp=rp;
        List<Map.Entry<UUID,Double>> shares=new ArrayList<>(u.damage.entrySet());shares.sort(Map.Entry.comparingByKey());
        int top=0;for(int i=1;i<shares.size();i++)if(shares.get(i).getValue()>shares.get(top).getValue())top=i;
        boolean notify=l!=null&&KillFeed.claim(l,u.shipId); // one notice per hull: TAOV's destruction hook may report the same kill
        if(notify) {
            UUID credited=shares.get(top).getKey();
            if(u.shipId>0)com.yourname.radaraddon.combat.HitMarkerServer.vehicle(l,credited,0,u.shipId,true);
            else if(CampaignIff.hostile(l,d,d.nodes.get(u.node),CampaignIff.station(l,u),l.getServer().getPlayerList().getPlayer(credited)))
                com.yourname.radaraddon.combat.HitMarkerServer.confirmed(l,credited);
            DispatchCombat.kill(l,CampaignKillPacket.visual(u),credited);
            DispatchLoss.campaign(l,u,credited);
        }
        for(int i=0;i<shares.size();i++){var s=shares.get(i);boolean last=i==shares.size()-1;int m=last?remainingMoney:(int)Math.floor(money*s.getValue()/total),r=last?remainingRp:(int)Math.floor(rp*s.getValue()/total);remainingMoney-=m;remainingRp-=r;
            UUID id=UUID.nameUUIDFromBytes((u.id+":"+s.getKey()).getBytes(java.nio.charset.StandardCharsets.UTF_8));CompoundTag w=new CompoundTag();w.putUUID("player",s.getKey());w.putInt("money",m);w.putInt("rp",r);w.putBoolean("paid",false);if(m>0||r>0)d.rewards.putIfAbsent(id,w);
            ServerPlayer killer=!notify?null:l.getServer().getPlayerList().getPlayer(s.getKey());if(killer!=null)CampaignNetwork.sendKill(killer,new CampaignKillPacket(
                    u.air!=null&&u.air.role==AirMission.SUPPORT?CampaignTargetNotice.kind(CampaignTargetNotice.SUPPORT):(byte)u.kind.ordinal(),CampaignKillPacket.visual(u),i!=top,m,r));
        }d.setDirty();
    }
    public record Balance(long money, long research) {}

    private static CompoundTag receipts(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("CampaignRewards");
    }

    // Legacy deliveries could already have paid either half. Keep the original row immutable
    // until both halves are complete, including when only part of a large balance fits.
    private static int owing(CompoundTag row, CompoundTag book, String key, String field) {
        String part = key + field.charAt(0);
        if (book.getBoolean(part)) return 0;
        return Math.max(0, row.getInt(field) - Math.max(0, book.getInt(part + "Taken")));
    }

    private static boolean mine(CompoundTag row, UUID player) {
        return !row.getBoolean("paid") && row.hasUUID("player") && player.equals(row.getUUID("player"));
    }

    public static Balance pending(ServerPlayer player) {
        var data = CampaignSavedData.get(player.server.overworld());
        CompoundTag book = receipts(player);
        long money = 0, research = 0;
        for (var entry : data.rewards.entrySet()) {
            CompoundTag row = entry.getValue();
            if (!mine(row, player.getUUID())) continue;
            String key = entry.getKey().toString();
            money += owing(row, book, key, "money");
            research += owing(row, book, key, "rp");
        }
        return new Balance(money, research);
    }

    // Match giveChequePoints: packed stacks first, then the remainder in loose cheques.
    static int fits(ServerPlayer player, long total) {
        if (total <= 0 || !ChequeCurrency.itemsPresent()) return 0;
        int empty = 0, packed = 0, loose = 0;
        for (var item : player.getInventory().items) {
            if (item.isEmpty()) { empty++; continue; }
            if (item.hasTag()) continue;
            int free = Math.max(0, item.getMaxStackSize() - item.getCount());
            if (item.is(ChequeCurrency.stackItem())) packed += free;
            else if (item.is(ChequeCurrency.chequeItem())) loose += free;
        }
        int rate = ShipYardConfig.STACK_TO_CHEQUE;
        int size = Math.min(64, ChequeCurrency.stackItem().getMaxStackSize());
        int big = (int)Math.min(total / rate, packed + empty * size);
        int slots = empty - (Math.max(0, big - packed) + size - 1) / size;
        int small = (int)Math.min(total - (long)big * rate, rate - 1);
        return big * rate + Math.min(small, loose + slots * ChequeCurrency.chequeItem().getMaxStackSize());
    }

    private static int debit(CompoundTag book, String part, int due, int available) {
        int take = Math.min(due, available);
        if (take == due) {
            book.putBoolean(part, true);
            book.remove(part + "Taken");
        } else if (take > 0) {
            book.putInt(part + "Taken", book.getInt(part + "Taken") + take);
        }
        return available - take;
    }

    /** Only called by the server after validating the company hall and the sender. */
    public static Balance claim(ServerPlayer player) {
        Balance due = pending(player);
        int money = fits(player, due.money());
        int rp = (int)Math.min(due.research(), Integer.MAX_VALUE - Math.max(0, TaovFactionBridge.researchPoints(player)));
        if (rp > 0 && !TaovFactionBridge.giveResearchPoints(player, rp)) rp = 0;
        if (money > 0) ChequeCurrency.giveChequePoints(player, money);
        Balance granted = new Balance(money, rp);
        if (money == 0 && rp == 0) return granted;

        var data = CampaignSavedData.get(player.server.overworld());
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag book = persisted.getCompound("CampaignRewards");
        for (var it = data.rewards.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            CompoundTag row = entry.getValue();
            if (!mine(row, player.getUUID())) continue;
            String key = entry.getKey().toString();
            money = debit(book, key + "m", owing(row, book, key, "money"), money);
            rp = debit(book, key + "r", owing(row, book, key, "rp"), rp);
            if (book.getBoolean(key + "m") && book.getBoolean(key + "r")) it.remove();
            if (money == 0 && rp == 0) break;
        }
        persisted.put("CampaignRewards", book);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        data.setDirty();
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.server.getPlayerList().saveAll();
        return granted;
    }
}
