package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.strike.StrikeConfig;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import com.yourname.radaraddon.economy.CommodityIds;

/** A row can be an unsigned offer, a signed contract or a live battlefield instruction. */
record HallOrder(CompanyOffer offer, CompanyContract contract, HallFieldOrder field) {
    StrikeTarget target() {
        return offer!=null ? offer.strike : contract!=null && contract.strike!=null ? contract.strike.target : null;
    }

    CompanyContract.Kind kind() { return offer!=null ? offer.kind : contract.kind; }

    boolean same(HallOrder other) {
        if (other==null) return false;
        if (field!=null) return other.field!=null && field.id().equals(other.field.id());
        if (offer!=null) return other.offer!=null && offer.id.equals(other.offer.id);
        return other.contract!=null && contract.id.equals(other.contract.id);
    }

    String title() {
        if (field!=null) return field.title();
        if (target()!=null) return "摧毁敌军"+target().facility();
        return switch (kind()) {
            case CARGO -> "运送"+CommodityIds.displayName(offer!=null ? offer.itemId : contract.itemId)
                    +" ×"+(offer!=null ? offer.count : contract.count);
            case SWEEP -> "清剿敌舰 "+(offer!=null ? offer.required : contract.required)+" 艘";
            case HOLD -> "驻守 "+(offer!=null ? offer.holdSec : contract.required/20)+" 秒";
            case BOMB -> "待核实目标";
        };
    }

    String place() {
        if (field!=null) return field.place();
        if (target()!=null) return target().city;
        if (kind()==CompanyContract.Kind.CARGO)
            return offer!=null ? offer.fromName+" → "+offer.toName : contract.fromName+" → "+contract.toName;
        return offer!=null ? offer.islandName : contract.islandName;
    }

    String status(long gameTime) {
        if (field!=null) return field.clock();
        if (offer!=null) {
            long seconds=target()!=null ? StrikeConfig.DURATION_TICKS/20 : CompanyOps.CONTRACT_TTL_MS/1000;
            return "限 "+duration(seconds);
        }
        var d=contract.strike;
        if (d!=null) {
            if (d.settled) return d.debt>0 ? "欠 "+d.debt+" 券" : "领 "+d.result.payout+" 券";
            if (d.due(gameTime)) return "待结算";
            if (d.reachedTick>=0) return "已达量";
            return duration((d.remaining(gameTime)+19)/20);
        }
        if (contract.failed) return "已失败";
        if (contract.completed) return "待结算";
        return duration(Math.max(0,(contract.expiresAtMs-System.currentTimeMillis()+999)/1000));
    }

    static String duration(long seconds) {
        long minutes=seconds/60, rest=seconds%60;
        return (minutes>=60 ? minutes/60+":" : "")+two(minutes%60)+":"+two(rest);
    }

    private static String two(long n) { return n<10 ? "0"+n : Long.toString(n); }
}
