package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import com.yourname.radaraddon.shipyard.ShipYardConfig;
import net.minecraft.world.entity.player.Player;
import java.util.*;

public final class CampaignRewards {
    private CampaignRewards(){}
    private static String friendlyName(CampaignUnit u){
        if(u.ace && u.air==null)return CampaignAce.CALLSIGN;
        if(u.air!=null && u.air.role==AirMission.SUPPORT)
            return CampaignTargetNotice.label(CampaignTargetNotice.kind(CampaignTargetNotice.SUPPORT));
        String armor=DispatchLoss.armor(u.blueprint);
        if(!armor.isEmpty())return armor;
        return switch(u.kind){
            case FIGHTER -> "战斗机";
            case BOMBER -> "轰炸机";
            case HELI -> "武装直升机";
            case SHIP -> CampaignKillPacket.visual(u)==5?"战列舰":"舰船";
            case RADAR -> "雷达站";
            case COMMAND -> "指挥所";
            case SUPPLY -> "补给站";
            case ASM -> "岸舰导弹车";
            case ENGINEER -> "工程车";
            case CIWS -> "近防炮";
            case TRUCK -> "卡车";
            default -> CampaignKillPacket.visual(u)==6?"装甲车辆":"防空阵地";
        };
    }

    /** Settles once. Highest share receives the kill, other eligible contributors receive assists. */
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
        // Keep the original shares. A friendly contributor's part is forfeited, never reassigned to another player.
        Set<UUID> friendly=new HashSet<>();
        var station=l!=null && u.shipId<=0?CampaignIff.station(l,u):null;
        if(l!=null)for(var share:shares){
            ServerPlayer player=l.getServer().getPlayerList().getPlayer(share.getKey());
            if(u.shipId>0 ? HitMarkerServer.friendlyHull(l,player,0,u.shipId)
                    : player!=null && player.serverLevel()==l && station.friendly(l,CampaignIntel.playerShip(player)))
                friendly.add(share.getKey());
        }
        boolean notify=l!=null&&KillFeed.claim(l,u.shipId); // one notice per hull: TAOV's destruction hook may report the same kill
        if(notify) {
            UUID credited=shares.get(top).getKey();
            if(friendly.contains(credited)){
                HitMarkerServer.confirmed(l,credited,u.shipId,true,friendlyName(u));
            }else{
                if(u.shipId>0 || CampaignIff.hostile(l,d,d.nodes.get(u.node),station,l.getServer().getPlayerList().getPlayer(credited)))
                    HitMarkerServer.confirmed(l,credited,u.shipId,false,"");
                DispatchCombat.kill(l,CampaignKillPacket.visual(u),credited);
                DispatchLoss.campaign(l,u,credited);
            }
        }
        for(int i=0;i<shares.size();i++){var s=shares.get(i);boolean last=i==shares.size()-1;int m=last?remainingMoney:(int)Math.floor(money*s.getValue()/total),r=last?remainingRp:(int)Math.floor(rp*s.getValue()/total);remainingMoney-=m;remainingRp-=r;
            if(friendly.contains(s.getKey()))continue;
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
        return claim(player, null);
    }

    public static Balance claim(ServerPlayer player, com.yourname.radaraddon.company.CompanyProfile profile) {
        Balance due = pending(player);
        if (profile != null && profile.isFounder(player.getUUID()))
            due = new Balance(due.money() + profile.pendingMissionCheque, due.research() + profile.pendingMissionRp);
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
        if (profile != null && profile.isFounder(player.getUUID())) {
            profile.pendingMissionCheque -= money;
            profile.pendingMissionRp -= rp;
            com.yourname.radaraddon.company.CompanySavedData.get(player.server).setDirty();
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
