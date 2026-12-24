package com.yourname.radaraddon.campaign;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** A private ledger per ongoing siege. Repeated one-cheque holding awards carry
 * each contributor's unpaid fraction into the next distribution. */
final class SiegePayouts {
    private SiegePayouts() {}
    private record Fraction(UUID owner, double credit) {}

    static UUID receipt(UUID battle,int slot,String event,long second,UUID player){
        String key="siege92:"+battle+":"+slot+":"+event+":"+second+":"+player;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    static Map<UUID,Integer> allocate(CompoundTag ledger,String event,long second,
                                      Map<UUID,Integer> weights,int pool){
        if(pool<=0 || weights==null || weights.isEmpty())return Map.of();
        // Store the last paid second separately for each sector, holding and victory.
        // A replay must not rotate a rounding remainder to a different player.
        var paid=ledger.getCompound("paid");
        if(paid.contains(event) && (second<=paid.getLong(event) || event.equals("win")))return Map.of();
        long total=0;
        for(int weight:weights.values())if(weight>0)total+=weight;
        if(total==0)return Map.of();
        boolean holding=event.equals("hold");
        var balance=holding?ledger.getCompound("carry"):new CompoundTag();
        var pending=new ArrayList<Fraction>();
        var shares=new LinkedHashMap<UUID,Integer>();
        int left=pool;
        for(var entry:weights.entrySet()){
            int weight=entry.getValue();
            if(weight<=0)continue;
            UUID owner=entry.getKey();
            long numerator=(long)pool*weight;
            int part=(int)(numerator/total);
            left-=part;
            if(part>0)shares.put(owner,part);
            double old=balance.getDouble(owner.toString());
            pending.add(new Fraction(owner,(Double.isFinite(old)?old:0)+(numerator%total)/(double)total));
        }
        pending.sort(Comparator.comparingDouble(Fraction::credit).reversed().thenComparing(Fraction::owner));
        for(int i=0;i<pending.size();i++){
            var part=pending.get(i);
            if(i<left)shares.merge(part.owner(),1,Integer::sum);
            if(holding)balance.putDouble(part.owner().toString(),part.credit()-(i<left?1:0));
        }
        if(holding)ledger.put("carry",balance);
        paid.putLong(event,second);ledger.put("paid",paid);
        return shares;
    }
}
