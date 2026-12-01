package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.MitlFlightSlot;
import com.yourname.radaraddon.network.MissileChaseCamPacket;
import com.yourname.radaraddon.network.MissileChaseStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import java.util.UUID;

/** Request/entry correlation is independent of selected weapon epoch and of the personal twelve-slot MITL strip. */
public final class CrewFlightClient {
    private static long serial,pageRequest,watchRequest,requestedShip,requestedAt;
    private static Level requestWorld,entryWorld;
    private static CrewFlightEnterPacket entry;
    private static boolean binding;
    private CrewFlightClient() {}
    public static boolean isolated(){return entry!=null;}
    public static boolean controls(){return binding || entry!=null && entryWorld==Minecraft.getInstance().level && entry.id().equals(MissileChaseCamController.watchingUuid());}
    public static boolean pending(){var l=Minecraft.getInstance().level;return watchRequest!=0&&l==requestWorld&&l.getGameTime()>=requestedAt&&l.getGameTime()-requestedAt<=40;}
    public static void request(long ship,int action,int page,UUID id) {
        var mc=Minecraft.getInstance();if(mc.level==null||CrewCombatHud.ship()!=ship||pending())return;
        if(watchRequest!=0&&!pending())watchRequest=0;
        requestWorld=mc.level;requestedShip=ship;requestedAt=mc.level.getGameTime();long token=++serial;
        if(action==CrewFlightPacket.QUERY)pageRequest=token;else watchRequest=token;
        CrewNetwork.sendToServer(new CrewFlightPacket(ship,token,action,page,id==null?CrewFlightOrigins.INITIAL:id));
    }
    public static void receive(CrewFlightPagePacket p) {
        var mc=Minecraft.getInstance();if(mc.level==null||mc.level!=requestWorld||CrewCombatHud.ship()!=p.ship()||p.ship()!=requestedShip||mc.level.getGameTime()<requestedAt||mc.level.getGameTime()-requestedAt>40)return;
        if(watchRequest!=0&&p.request()==watchRequest){watchRequest=0;if(mc.player!=null)mc.player.displayClientMessage(Component.translatable("crew.radaraddon.flight_unavailable"),true);}
        else if(pageRequest==0||p.request()!=pageRequest||pending())return;
        if(mc.screen instanceof CrewFlightScreen screen)screen.update(p);
    }
    public static void enter(CrewFlightEnterPacket p) {
        var mc=Minecraft.getInstance();
        if(!pending()||mc.level!=requestWorld||p.request()!=watchRequest||p.ship()!=requestedShip||CrewCombatHud.ship()!=p.ship())return;
        watchRequest=0;entry=p;entryWorld=mc.level;binding=true;
        try {
            var slot=new MitlFlightSlot(p.entity(),p.id(),p.name().getString(),System.currentTimeMillis());
            MissileChaseCamController.enterSlot(slot,false);
            MissileChaseCamController.onServerState(MissileChaseStatePacket.alive(p.entity(),p.point().x,p.point().y,p.point().z,p.yaw(),p.pitch()));
            mc.setScreen(null);
        } finally {binding=false;}
    }
    public static void pose(CrewFlightPosePacket p) {
        if(entry==null||entryWorld!=Minecraft.getInstance().level||CrewCombatHud.ship()!=entry.ship()||p.ship()!=entry.ship()||p.request()!=entry.request()||!p.id().equals(entry.id())||!controls())return;
        MissileChaseCamController.onServerState(p.pose());
    }
    /** Consume native START/heartbeat/STOP for this entry so an expired view cannot recreate a legacy ID-only session. */
    public static boolean nativePacket(byte mode) {
        if(entry==null)return false;
        if(mode!=MissileChaseCamPacket.START&&entryWorld==Minecraft.getInstance().level)
            CrewNetwork.sendToServer(new CrewFlightPacket(entry.ship(),entry.request(),mode==MissileChaseCamPacket.STOP?CrewFlightPacket.STOP:CrewFlightPacket.PULSE,0,entry.id()));
        return true;
    }
    public static void nativeEntry(){if(!binding&&entry!=null){nativePacket(MissileChaseCamPacket.STOP);finished();}}
    public static void cancelPage(){
        pageRequest=0;
        if(!binding&&watchRequest!=0){
            if(requestWorld==Minecraft.getInstance().level)CrewNetwork.sendToServer(new CrewFlightPacket(requestedShip,watchRequest,CrewFlightPacket.STOP,0,CrewFlightOrigins.INITIAL));
            watchRequest=0;
        }
    }
    public static void finished(){entry=null;entryWorld=null;}
    public static void reset(){finished();watchRequest=pageRequest=0;requestWorld=null;}
    public static boolean cycle(int direction) {
        if(!controls())return false;
        request(entry.ship(),direction<0?CrewFlightPacket.PREVIOUS:CrewFlightPacket.NEXT,0,entry.id());return true;
    }
    public static void draw(GuiGraphics g) {
        if(!controls())return;var mc=Minecraft.getInstance();
        CrewHudIcons.draw(g,CrewHudIcons.MISSILE,8,37,2,CrewCombatPanel.GOOD);
        var label=Component.translatable("crew.radaraddon.flight_view_hint",entry.name(),CrewGunKeys.WEAPONS.getTranslatedKeyMessage());
        g.drawString(mc.font,mc.font.plainSubstrByWidth(label.getString(),Math.max(0,g.guiWidth()-39)),29,40,CrewCombatPanel.TEXT,false);
    }
}
