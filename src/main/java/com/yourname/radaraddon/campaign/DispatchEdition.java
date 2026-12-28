package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Bind the layout and illustration to an edition, not a reader's local RNG or the current date. */
public final class DispatchEdition {
    public static final int PLATES=44;
    private DispatchEdition() {}

    static void style(CompoundTag page,CompoundTag previous) {
        long issue=page.getLong("no");
        int layout=1+(int)Math.floorMod(issue-1,10L);
        boolean flash=page.getBoolean("urgent");
        String category=page.getString("category");
        if(flash) layout="nuclear".equals(category)?2:10;
        if(previous!=null && layout==previous.getInt("layout"))
            layout=flash?(layout==2?10:2):layout%10+1;
        page.putInt("layout",layout);
        illustrate(page,previous);
    }

    static void illustrate(CompoundTag page,CompoundTag previous) {
        int prev=previous==null?0:previous.getInt("plate");
        String topic=page.getString("headline");
        String category=page.getString("category");
        int picture;
        // The routine body always lists the score, including zero kills. Only match the headline and newest wire.
        if(category.equals("front") && !page.getBoolean("urgent")) {
            var wires=page.getList("bulletins",Tag.TAG_STRING);
            if(!wires.isEmpty()) topic+=" "+wires.getString(0);
        } else topic+=" "+page.getString("body");
        if(category.equals("nuclear")) picture=prev==2?17:2;
        else if(topic.contains("黑雨")) picture=prev==17?3:17;
        else if(topic.contains("S50")) picture=prev==4?18:4;
        else if(topic.contains("N1000")) picture=prev==5?18:5;
        else if(topic.contains("殉爆")) picture=prev==18?5:18;
        else if(topic.contains("伞兵") || topic.contains("空降")) picture=prev==24?11:24;
        else if(topic.contains("浮桥")) picture=prev==26?28:26;
        else if(topic.contains("潜艇")) picture=prev==29?30:29;
        else if(topic.contains("护航")) picture=prev==30?36:30;
        else if(topic.contains("航母") || topic.contains("舰载机")) picture=prev==31?35:31;
        else if(topic.contains("炮击") || topic.contains("齐射")) picture=prev==21?23:21;
        else if(topic.contains("烟幕")) picture=prev==25?6:25;
        else if(topic.contains("城区") || topic.contains("城防")) picture=prev==16?14:16;
        else if(topic.contains("防线")) picture=prev==6?12:6;
        else if(topic.contains("轰炸") || topic.contains("重弹")) picture=prev==11?1:11;
        else if(topic.contains("沉没")) picture=prev==8?7:8;
        else if(topic.contains("双机") || topic.contains("投弹")) picture=prev==1?11:1;
        else if(topic.contains("击落敌机") || topic.contains("敌机被击落")) picture=prev==10?9:10;
        else {
            int[] choices=switch(category) {
                case "air" -> AIR;
                case "land" -> LAND;
                case "sea" -> SEA;
                case "industry" -> DESK;
                default -> DAILY;
            };
            int pick=(int)Math.floorMod(page.getLong("no")-1,(long)choices.length);
            picture=choices[pick];
            if(prev==picture) picture=choices[(pick+1)%choices.length];
        }
        page.putInt("plate",picture);
    }

    private static final int[] AIR={11,1,10,9,3,22,24,31,35,40};
    private static final int[] LAND={4,5,6,12,14,16,18,19,20,21,23,25,26,27,28,33,37,39};
    private static final int[] SEA={7,8,9,29,30,31,34,36};
    private static final int[] DESK={13,14,15,19,32,33,34,35,38,41,42,43,44};
    private static final int[] DAILY={
            1,7,4,16,22,32,40,5,38,11,23,13,29,6,24,34,9,18,42,26,31,17,
            21,35,8,37,39,3,28,14,30,12,20,36,2,19,44,10,27,41,25,15,43,33};
}
