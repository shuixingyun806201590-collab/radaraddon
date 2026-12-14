package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.RegionLink;
import com.yourname.radaraddon.network.RegionRequest;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.util.ArrayList;
import java.util.List;
import static com.yourname.radaraddon.client.screen.RadarWorkstationUi.*;

/** The strategic map's point menu stays on the map just like the station's marker menu. */
public final class RegionMapMenu {
    private final RegionLink link;
    private final BlockPos point;
    private final int px,py;
    private int x,y,page;
    private boolean confirm;
    private final List<String> labels=new ArrayList<>();
    private final List<Runnable> actions=new ArrayList<>();
    public boolean closed;

    public RegionMapMenu(BlockPos station,BlockPos point,int x,int y) {
        this.point=point;px=x;py=y;
        link=new RegionLink(RegionRequest.HALL,station);
    }

    public void tick(){link.tick();}
    private void add(String label,Runnable action){labels.add(label);actions.add(action);}
    private void issue(String op){closed=link.send(op,point,"");}

    public void draw(GuiGraphics g,Font f,int width,int height,int mx,int my) {
        labels.clear();actions.clear();
        if(link.mayOrder())for(int i=0;i<4;i++) {
            int mode=i;
            add(RegionLink.PRESETS[i]+"    "+point.getX()+", "+point.getZ(),()->issue(RegionLink.ORDERS[mode]));
        }
        if(link.active()) {
            if(link.leader())add(confirm?"确认取消":"取消任务",()->{if(confirm)issue("cancel");else confirm=true;});
            else add("退出编组",()->issue("leave"));
        }
        if(!link.options().isEmpty()) {
            CompoundTag option=link.options().getCompound(page%link.options().size());
            add("加入 "+option.getString("name")+"   "+option.getInt("x")+", "+option.getInt("z"),()->closed=link.join(option));
            if(link.options().size()>1)add("下一队",()->page++);
        }
        add("返回",()->closed=true);
        int h=20+16*labels.size();
        x=Math.max(3,Math.min(width-199,px));y=Math.max(3,Math.min(height-h-3,py));
        RadioNatoMenu.frame(g,f,x,y,196,h,"区域指挥 · "+link.status());
        for(int i=0;i<labels.size();i++) {
            int top=y+16+i*16;
            boolean over=mx>=x && mx<x+196 && my>=top && my<top+16;
            if(over)g.fill(x+3,top,x+196,top+16,0x88C87818);
            g.drawString(f,f.plainSubstrByWidth(labels.get(i),182),x+8,top+4,
                over?MIL_AMBER:i==labels.size()-1?MIL_MUTED:MIL_TEXT,false);
        }
    }

    public void click(double mx,double my,int button) {
        int i=(int)Math.floor((my-y-16)/16);
        if(button!=0 || mx<x || mx>=x+196 || i<0 || i>=actions.size())closed=true;
        else actions.get(i).run();
    }
}
