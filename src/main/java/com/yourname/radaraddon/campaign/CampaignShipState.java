package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
/** Exact block/inventory state lives in the hull snapshot; strategic resources are authoritative fire gates. */
public final class CampaignShipState {
    private CampaignShipState(){}
    public static void capture(ServerLevel l,Object ship,CampaignUnit u){u.rotation=VsPhysics.rotation(ship);u.pos=VsPhysics.worldPos(ship);u.vel=VsPhysics.pointVelocity(ship,u.pos);}
    public static void apply(ServerLevel l,Object ship,CampaignUnit u){
        // Native inventories are restored by FullShipIO; ammo/fuel/decoy budgets remain on the stable UUID.
        if(u.fuel<=0||u.ammo<=0)u.task="RETURN";
    }
}
