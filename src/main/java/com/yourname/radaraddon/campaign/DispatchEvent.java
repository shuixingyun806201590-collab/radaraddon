package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import java.util.Locale;

/** Receipt time uses monotonic game ticks. The printed date uses the world's adjustable solar clock. */
record DispatchEvent(long tick,long time,String kind,String id,String actor,int x,int z,String place,String result) {
    DispatchEvent {
        kind=clean(kind,16);
        id=clean(id,96);
        actor=clean(actor,24);
        place=clean(place,32);
        result=clean(result,64);
    }

    static String clean(String text,int limit) {
        if(text==null) return "";
        StringBuilder out=new StringBuilder();
        for(int i=0;i<text.length() && limit>0;) {
            int c=text.codePointAt(i);
            i+=Character.charCount(c);
            if(c=='§') { if(i<text.length()) i++; continue; }
            if(Character.isISOControl(c) || Character.getType(c)==Character.FORMAT) continue;
            out.appendCodePoint(c);
            limit--;
        }
        return out.toString().strip();
    }

    int priority() {
        return switch(kind) {
            case "nuclear" -> 5;
            case "city","lost" -> 4;
            case "heavy","cookoff","ship" -> 3;
            case "armor" -> result.contains("S50") || result.contains("N1000") ? 3 : 1;
            default -> 1;
        };
    }

    String line() {
        long min=(Math.floorMod(time,24000L)*60/1000+360)%1440;
        return String.format(Locale.ROOT,"第%d日 %02d:%02d  %s · %s%s。",Math.max(1,time/24000+1),
                min/60,min%60,place,actor.isBlank()?"":actor+" · ",result);
    }

    DispatchCopy story(int nukes) {
        String title=switch(kind) {
            case "nuclear" -> nukes==1?"首次核爆，气象台撤回晴天预报":switch(nukes%3) {
                case 0 -> "核爆再起，测绘科申请新地图";
                case 1 -> "核爆已确认，值班室收到第二次日出";
                default -> "战区核爆，防化班取消休假";
            };
            case "city" -> "城区易手，制图员连夜换旗";
            case "lost" -> "前线告急，守备线出现缺口";
            case "ship" -> "海上急电，舰艇沉没";
            case "heavy" -> "重弹起爆，前线送来震感报告";
            case "cookoff" -> "装甲殉爆，前线确认重大损失";
            default -> "重装战线传来急电";
        };
        String category=switch(kind) {
            case "nuclear" -> "nuclear";
            case "ship" -> "sea";
            case "heavy" -> "air";
            default -> "land";
        };
        return new DispatchCopy(title,line(),category);
    }

    CompoundTag save() {
        var t=new CompoundTag();
        t.putLong("tick",tick); t.putLong("time",time);
        t.putString("kind",kind); t.putString("id",id); t.putString("actor",actor);
        t.putInt("x",x); t.putInt("z",z); t.putString("place",place); t.putString("result",result);
        return t;
    }

    static DispatchEvent read(CompoundTag t) {
        return new DispatchEvent(t.getLong("tick"),t.getLong("time"),t.getString("kind"),t.getString("id"),
                t.getString("actor"),t.getInt("x"),t.getInt("z"),t.getString("place"),t.getString("result"));
    }
}
