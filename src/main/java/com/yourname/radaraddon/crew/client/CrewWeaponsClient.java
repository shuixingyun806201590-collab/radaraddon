package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-confirmed armament list, scoped to the current occupied vehicle. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewWeaponsClient {
    private CrewWeaponsClient() {}
    private static CrewWeaponListPacket list;
    private static net.minecraft.world.level.Level receivedWorld;
    private static long receivedAt;
    private static long requestedShip=-1,requestedAt=Long.MIN_VALUE/2;
    private static boolean openDown,nextDown;
    public static CrewWeaponListPacket list() {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        return list!=null && mc.level!=null && mc.level==receivedWorld && list.ship()==ship() && status!=null
            && list.epoch()==status.weaponEpoch && mc.level.getGameTime()>=receivedAt && mc.level.getGameTime()-receivedAt<=40?list:null;
    }
    public static Component groupName(CrewWeaponGroupInfo group) {
        return group.name().isEmpty()?Component.translatable("crew.radaraddon.weapon_group_default",group.index()+1):Component.literal(group.name());
    }
    public static long ship() {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || !mc.player.isAlive() || mc.player.isSpectator()
            || !(mc.player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)
            || !CrewGunView.statusFresh()) return -1;
        var ship=VsPhysics.shipAt(mc.level,seat.seatCell());
        var status=CrewGunView.status();
        return ship!=null && VsPhysics.shipId(ship)==status.shipId?status.shipId:-1;
    }
    public static void request(int action,String id,int page) {
        long ship=ship();if(ship<0) return;var list=list();
        if(action!=CrewWeaponPacket.QUERY && list==null) { request(CrewWeaponPacket.QUERY,"",page);return; }
        var group=list==null?CrewWeaponGroupInfo.EMPTY:list.groupInfo();
        CrewNetwork.sendToServer(new CrewWeaponPacket(ship,action,id,page,group.id(),group.revision()));
        requestedShip=ship;requestedAt=Minecraft.getInstance().level.getGameTime();
    }
    public static void receive(CrewWeaponListPacket packet) {
        if(packet.ship()!=ship()) return;
        list=packet;receivedWorld=Minecraft.getInstance().level;receivedAt=receivedWorld.getGameTime();
        if(Minecraft.getInstance().screen instanceof CrewWeaponScreen screen) screen.update(packet);
        if(Minecraft.getInstance().screen instanceof CrewWeaponGroupsScreen screen) screen.update(packet);
        if(Minecraft.getInstance().screen instanceof CrewWeaponToolsScreen screen) screen.update(packet);
    }
    public static void tool(int action) {
        long ship=ship();var status=CrewGunView.status();var list=list();
        if(list==null || ship<0 || list.ship()!=ship || status==null || !CrewDesignateRules.holds(status.state)
            || status.weaponEpoch!=list.epoch() || !list.tools().supports(action)) return;
        CrewNetwork.sendToServer(new CrewWeaponToolPacket(ship,list.epoch(),action));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        // These keys are shared with the airborne HUD. Forge may give the click to only one mapping; use held edges.
        boolean od=CrewGunKeys.WEAPONS.isDown(),nd=CrewGunKeys.NEXT_WEAPON.isDown();
        boolean open=od&&!openDown,next=nd&&!nextDown;openDown=od;nextDown=nd;
        while(CrewGunKeys.WEAPONS.consumeClick()) { }
        while(CrewGunKeys.NEXT_WEAPON.consumeClick()) { }
        var mc=Minecraft.getInstance();long ship=ship();
        if(ship<0) { list=null;requestedShip=-1;return; }
        if(list!=null && (list.ship()!=ship || receivedWorld!=mc.level)) { list=null;requestedShip=-1; }
        if(mc.screen==null && open) { mc.setScreen(new CrewWeaponScreen(ship));return; }
        // N belongs to the thermal channel while the EO camera owns input; still consume its held edge.
        if(mc.screen==null && next && !CrewOpticalClient.inputOwned()) { request(CrewWeaponPacket.NEXT,"",list==null?0:list.page());return; }
        if(requestedShip!=ship || list()==null && (mc.level.getGameTime()<requestedAt || mc.level.getGameTime()-requestedAt>=20))
            request(CrewWeaponPacket.QUERY,"",0);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        list=null;receivedWorld=null;requestedShip=-1;requestedAt=Long.MIN_VALUE/2;
        openDown=nextDown=false;
    }
}
