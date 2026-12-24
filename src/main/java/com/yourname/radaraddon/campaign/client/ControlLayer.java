package com.yourname.radaraddon.campaign.client;

import java.util.BitSet;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.client.gui.GuiGraphics;

final class ControlLayer {
    final int x,z,w,h,step;
    final BitSet blue;
    ControlLayer(CompoundTag t){
        x=t.getInt("x");z=t.getInt("z");w=t.getInt("w");h=t.getInt("h");
        step=t.getInt("step");blue=BitSet.valueOf(t.getLongArray("bits"));
    }
    void runs(double worldZ,BiConsumer<Integer,Integer> draw){
        if(step<1||w<1||h<1||(long)w*h>524288 || blue.isEmpty())return;
        int row=(int)Math.floor((worldZ-z)/step);
        if(row<0||row>=h)return;
        int end=(row+1)*w;
        for(int i=blue.nextSetBit(row*w);i>=0 && i<end;){
            int next=Math.min(end,blue.nextClearBit(i));
            draw.accept(x+(i-row*w)*step,x+(next-row*w)*step);
            i=blue.nextSetBit(next);
        }
    }
    void draw(GuiGraphics g,OperationView map){
        for(int y=map.y;y<map.y+map.h;y++){
            final int line=y;
            runs(map.wz(y),(start,end)->{
                int a=Math.max(map.x,map.sx(start)),b=Math.min(map.x+map.w,map.sx(end));
                if(b>a)g.fill(a,line,b,line+1,0x915090ed);
            });
        }
    }
}
