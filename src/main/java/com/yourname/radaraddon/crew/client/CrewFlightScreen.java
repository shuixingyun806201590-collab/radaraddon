package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import java.util.*;

/** Six visible cards per packet, no vehicle-wide flight count limit. */
public final class CrewFlightScreen extends Screen {
    private final long ship;
    private final Level world;
    private CrewFlightPagePacket data;
    private long received;
    private int page,ticks,left,top,w;
    private final Map<Button,CrewFlightOption> actions=new HashMap<>();
    public CrewFlightScreen(long ship){super(tr("flight_title"));this.ship=ship;world=Minecraft.getInstance().level;}
    private static Component tr(String key,Object...args){return Component.translatable("crew.radaraddon."+key,args);}
    private boolean context(){return world!=null&&Minecraft.getInstance().level==world&&CrewCombatHud.ship()==ship;}
    private boolean fresh(){return context()&&data!=null&&world.getGameTime()>=received&&world.getGameTime()-received<=40;}
    @Override protected void init(){rebuild();query(page);}
    private void query(int n){if(context())CrewFlightClient.request(ship,CrewFlightPacket.QUERY,n,null);}
    public void update(CrewFlightPagePacket p){if(!context()||p.ship()!=ship)return;data=p;page=p.page();received=world.getGameTime();rebuild();}
    private void rebuild(){
        clearWidgets();actions.clear();w=Math.min(490,width-16);left=(width-w)/2;top=Math.max(2,(height-226)/2);
        if(data!=null)for(int i=0;i<data.entries().size();i++){
            var row=data.entries().get(i);var button=addRenderableWidget(Button.builder(tr("flight_follow"),b->{if(fresh()&&row.status()==0)CrewFlightClient.request(ship,CrewFlightPacket.WATCH,page,row.id());}).bounds(left+w-69,top+43+i*25,60,19).build());
            button.setTooltip(Tooltip.create(row.name()));actions.put(button,row);
        }
        var prev=addRenderableWidget(Button.builder(Component.literal("<"),b->query(page-1)).bounds(left+7,top+202,23,18).build());prev.active=page>0;
        var next=addRenderableWidget(Button.builder(Component.literal(">"),b->query(page+1)).bounds(left+33,top+202,23,18).build());next.active=data!=null&&page<CrewFlightPagePacket.lastPage(data.total());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(left+w-69,top+202,60,18).build());refresh();
    }
    private void refresh(){actions.forEach((button,row)->button.active=fresh()&&!CrewFlightClient.pending()&&row.status()==0);}
    @Override public void tick(){if(!context()){minecraft.setScreen(null);return;}if(++ticks%20==0)query(page);refresh();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(context()?new CrewWeaponScreen(ship):null);}
    @Override public void removed(){CrewFlightClient.cancelPage();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);g.fill(left,top,left+w,top+226,0xF01B2222);g.fill(left,top,left+w,top+2,0xFF62766D);
        CrewHudIcons.draw(g,CrewHudIcons.MISSILE,left+8,top+8,2,CrewCombatPanel.GOOD);
        g.drawString(font,title,left+31,top+10,CrewCombatPanel.TEXT,false);
        g.drawString(font,font.plainSubstrByWidth(tr("flight_help",CrewGunKeys.WEAPONS.getTranslatedKeyMessage()).getString(),w-16),left+8,top+28,CrewCombatPanel.DIM,false);
        if(!fresh()||data.entries().isEmpty())g.drawCenteredString(font,tr(fresh()?"flight_none":"weapon_wait"),width/2,top+100,CrewCombatPanel.DIM);
        else for(int i=0;i<data.entries().size();i++){
            var row=data.entries().get(i);int y=top+41+i*25;g.fill(left+6,y,left+w-6,y+23,0xFF101818);
            CrewHudIcons.draw(g,CrewHudIcons.MISSILE,left+10,y+7,1,row.status()==0?CrewCombatPanel.GOOD:CrewCombatPanel.WAIT);
            g.drawString(font,font.plainSubstrByWidth((page*CrewFlightPagePacket.PAGE_SIZE+i+1)+". "+row.name().getString(),w-105),left+23,y+2,CrewCombatPanel.TEXT,false);
            var detail=row.status()==0?tr("flight_telemetry",Math.round(row.distance()),Math.round(row.speed())):tr("flight_status."+row.status());
            g.drawString(font,font.plainSubstrByWidth(detail.getString(),w-105),left+23,y+13,CrewCombatPanel.DIM,false);
        }
        if(data!=null)g.drawCenteredString(font,tr("weapon_page",page+1,CrewFlightPagePacket.lastPage(data.total())+1,data.total()),left+w/2,top+207,CrewCombatPanel.DIM);
        super.render(g,mx,my,partial);
    }
}
