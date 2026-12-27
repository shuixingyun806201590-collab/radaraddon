package com.yourname.radaraddon.client.screen;

import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Maximum CJK glyph widths and hostile inputs. Does not initialise Minecraft. */
public final class DispatchLayoutChecks {
    static int assertions;
    static void check(boolean pass,String why) {
        assertions++;
        if(!pass) throw new AssertionError(why);
    }
    static String prefix(String line,int width) {
        int used=0;
        int i=0;
        for(;i<line.length();i++) {
            used+=line.charAt(i)<128?6:9;
            if(used>width) break;
        }
        return line.substring(0,i);
    }
    static void checkBlock(DispatchBox area,int head,String text) {
        var item=DispatchTypeset.fit(List.of(text),area.w()-16,area.h()-head-10,18,DispatchLayoutChecks::prefix);
        check(item.lines().size()*item.step()+head+10<=area.h()+.01,"vertical overflow");
        check(String.join("",item.lines()).replace(" ","").equals(text.replace(" ","")),"lost text");
        for(String line:item.lines())
            check(prefix(line,(int)((area.w()-16)*9/item.size())).equals(line),"horizontal overflow");
    }
    public static void main(String[] args) {
        Set<DispatchBox> pictures=new HashSet<>();
        CompoundTag b=new CompoundTag();
        for(String k:List.of("cities","total","remaining","ships","armor","planes","special","limbs"))
            b.putInt(k,123456789);
        b.putString("research","实验型机动式防空雷达探测项目");
        b.putString("enemy","车队接近");
        for(int i=1;i<=10;i++) {
            var layout=DispatchLayout.get(i);
            check(pictures.add(layout.photo()),"duplicate composition "+i);
            var picture=layout.photo();
            check((picture.w()-2)*110==(picture.h()-2)*176,"non-square texels "+i);
            var pieces=List.of(layout.photo(),layout.lead(),layout.board(),layout.wires(),layout.gossip(),
                    new DispatchBox(541,584,219,48));
            for(var a:pieces) {
                check(a.x()>=32 && a.right()<=776 && a.y()>=178 && a.bottom()<=640,"margins "+i);
                for(var c:pieces) if(c!=a)
                    check(a.right()<=c.x() || c.right()<=a.x() || a.bottom()<=c.y() || c.bottom()<=a.y(),"collision "+i);
            }
            for(int n=1;n<=30;n++)
                checkBlock(layout.board(),24,DispatchColumn.prose(n,b,"31:25"));
            checkBlock(layout.lead(),0,"本报讯。".repeat(32));
            checkBlock(layout.gossip(),18,"后方花边。".repeat(30));
            checkBlock(layout.wires(),24,"第102日 12:09 城镇1近郊[12000, -30000] · 测试者 · 双机编队完成对地打击。".repeat(4));
        }
        System.out.println("DispatchLayoutChecks OK "+assertions+" (10 layouts, 30 columns)");
    }
}
