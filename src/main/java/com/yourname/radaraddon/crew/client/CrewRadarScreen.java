package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Physical radar returns; GUI input suppresses the gun's trigger and aiming through the existing crew gate. */
public final class CrewRadarScreen extends Screen {
    private final long ship;
    private CrewRadarFramePacket data;
    private int left,top,w;
    public CrewRadarScreen(long ship) { super(Component.translatable("crew.radaraddon.radar_contacts"));this.ship=ship;data=CrewRadarClient.frame(); }
    @Override protected void init() { rebuild();CrewRadarClient.request(CrewRadarActionPacket.QUERY,0,data==null?0:data.page()); }
    public void update(CrewRadarFramePacket p) { if(p.ship()==ship) { data=p;rebuild(); } }
    private void request(int action,long target) { CrewRadarClient.request(action,target,data==null?0:data.page()); }
    private void rebuild() {
        clearWidgets();w=Math.min(470,width-16);left=(width-w)/2;top=Math.max(4,(height-238)/2);
        if(data!=null) for(int i=0;i<data.entries().size();i++) {
            var row=data.entries().get(i);
            String prefix=(row.id()==data.locked()?"[L] ":row.id()==data.selected()?"> ":"  ")+(row.friend()?"+ ":"? ");
            String text=prefix+String.format(Locale.ROOT,"%d   %.0fm  %.0f°  h%.0fm  %.0fm/s  %.1fs",row.id(),row.distance(),row.bearing(),row.altitude(),row.speed(),row.age()/20.0);
            var button=addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(text,w-18)),b->request(CrewRadarActionPacket.SELECT,row.id()))
                .bounds(left+5,top+65+i*18,w-10,17).build());
            button.active=row.age()<=CrewRadarMemory.SELECT_AGE && data.state()==CrewRadarFramePacket.ACTIVE;
        }
        int page=data==null?0:data.page();
        var prev=addRenderableWidget(Button.builder(Component.literal("<"),b->CrewRadarClient.request(CrewRadarActionPacket.QUERY,0,page-1)).bounds(left+5,top+194,22,17).build());
        prev.active=data!=null&&page>0;
        var next=addRenderableWidget(Button.builder(Component.literal(">"),b->CrewRadarClient.request(CrewRadarActionPacket.QUERY,0,page+1)).bounds(left+w-27,top+194,22,17).build());
        next.active=data!=null&&page<CrewRadarFramePacket.page(Integer.MAX_VALUE,data.total());
        int bw=(w-30)/4,y=top+216;
        var lock=addRenderableWidget(Button.builder(Component.translatable(data!=null&&data.locked()!=0?"crew.radaraddon.radar_unlock":"crew.radaraddon.radar_lock"),
            b->request(data!=null&&data.locked()!=0?CrewRadarActionPacket.UNLOCK:CrewRadarActionPacket.LOCK,0)).bounds(left+5,y,bw,17).build());
        lock.active=data!=null&&(data.locked()!=0 || data.selected()!=0&&data.state()==CrewRadarFramePacket.ACTIVE);
        var cycle=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.radar_next"),b->request(CrewRadarActionPacket.NEXT,0)).bounds(left+10+bw,y,bw,17).build());
        cycle.active=data!=null&&data.total()>0&&data.state()==CrewRadarFramePacket.ACTIVE;
        var ant=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.radar_antenna_next"),b->request(CrewRadarActionPacket.NEXT_ANTENNA,0)).bounds(left+15+bw*2,y,bw,17).build());
        ant.active=data!=null&&data.antennaCount()>1;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(left+20+bw*3,y,bw,17).build());
    }
    @Override public void tick() { if(CrewWeaponsClient.ship()!=ship) onClose();else if(data!=null&&CrewRadarClient.frame()==null) { data=null;rebuild(); } }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);g.fill(left,top,left+w,top+238,0xF0202826);
        g.drawCenteredString(font,title,width/2,top+7,0xD7E3D8);
        Component state=data==null?Component.translatable("crew.radaraddon.weapon_wait"):
            Component.translatable("crew.radaraddon.radar_sensor",data.antenna(),Component.translatable("crew.radaraddon.radar_state."+data.state()),data.range());
        g.drawString(font,font.plainSubstrByWidth(state.getString(),w-12),left+6,top+24,0xA9BFAF,false);
        Component phase=Component.translatable("crew.radaraddon.radar_phase."+(data==null?0:data.phase()));
        g.drawString(font,phase,left+6,top+38,data!=null&&data.phase()==CrewRadarMemory.TRACKING?0x8BDD92:0xE2C37E,false);
        g.drawString(font,font.plainSubstrByWidth(Component.translatable("crew.radaraddon.radar_columns").getString(),w-12),left+6,top+51,0xA5ADA9,false);
        if(data!=null) g.drawCenteredString(font,Component.translatable("crew.radaraddon.radar_page",data.page()+1,CrewRadarFramePacket.page(Integer.MAX_VALUE,data.total())+1,data.total()),width/2,top+198,0xA5ADA9);
        super.render(g,mx,my,partial);
    }
}
