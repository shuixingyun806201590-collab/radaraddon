package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
/** Hulls always spawn from the TAOV template; pose and strategic resources (hp, ammo, fuel, decoys) on the unit are authoritative. */
public final class CampaignShipState {
    private CampaignShipState(){}
    public static void capture(ServerLevel l,Object ship,CampaignUnit u){u.rotation=CampaignShell.attitude(u,VsPhysics.rotation(ship));u.pos=VsPhysics.worldPos(ship);u.vel=VsPhysics.pointVelocity(ship,u.pos);}
    public static void apply(ServerLevel l,Object ship,CampaignUnit u){
        // hp/ammo/fuel/decoy budgets remain on the stable UUID; hp is the kill threshold for the fresh hull.
        if(u.supportTown<0 && (u.fuel<=0||!u.armed()&&!u.task.equals("EGRESS")))u.task="RETURN";
    }
}
