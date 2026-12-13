package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;

/** Calls the exact production spawn method, copied without modifying any token in its body. */
public final class SpawnChecks {
    private static int checks;
    private static SiegeSoldier lastCreated;
    private static final Method SPAWN;
    static {
        try {
            SPAWN=SiegeInfantry.class.getDeclaredMethod("spawn",ServerLevel.class,CampaignSiegeInfantryOrder.class,
                    int.class,int.class,int.class,int.class,BlockPos.class);
            SPAWN.setAccessible(true);
        } catch (ReflectiveOperationException failure) { throw new ExceptionInInitializerError(failure); }
    }
    private static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    private static boolean spawn(ServerLevel level,CampaignSiegeInfantryOrder order,int kind,int squad,int index,int size) {
        try {return (boolean)SPAWN.invoke(null,level,order,kind,squad,index,size,new BlockPos(0,64,0));}
        catch(ReflectiveOperationException failure){throw new AssertionError("production spawn invocation failed",failure);}
    }
    public static void main(String[] ignored) {
        MinecraftServer server=new MinecraftServer();ServerLevel level=new ServerLevel(server,Level.OVERWORLD);ServerLifecycleHooks.current=server;
        SiegeInfantry.squads.clear();SiegeInfantry.members.clear();
        // Simulate ordinary native insertion registering the already-populated soldier; no permissions are assigned here.
        level.onAdd=entity->{SiegeSoldier s=(SiegeSoldier)entity;SiegeInfantry.members.computeIfAbsent(s.town(),x->new LinkedHashSet<>()).add(s);};
        SoldierContent.SOLDIER=new EntityType<>(world->{lastCreated=new SiegeSoldier(world,-1,0);lastCreated.name="摩托化 · 队长";return lastCreated;});
        int[] roster=MotorSquad.roster(0);check(roster.length==13,"production motor roster has 13 roles");
        int[] orders={MotorSquad.ORDER,0,12,14};
        for(int orderKind:orders) {
            int town=100+orderKind,squad=1000+orderKind;
            CampaignSiegeInfantryOrder order=new CampaignSiegeInfantryOrder(town,orderKind,13,0,160,0,0);
            boolean expected=orderKind==13;
            for(int i=0;i<13;i++) {
                check(spawn(level,order,roster[i],squad,i,13),"production insertion succeeds for order "+orderKind+" member "+i);
                SoldierSquad q=SiegeInfantry.squads.get(squad);
                check(q!=null&&q.motorized==expected,"real spawn writes explicit order provenance, kind="+orderKind);
                check(MotorArtillery.eligible(level,lastCreated)==expected,"real spawned identity reaches production eligibility, kind="+orderKind);
                check(lastCreated.name.startsWith("摩托化"),"normal and motor candidates deliberately share a motor-looking name");
            }
            check(SiegeInfantry.squads.get(squad).size==13,"same 13-member size for every order");
            check(SiegeInfantry.members.get(town).size()==13,"same registered member count for every order");
            // All groups also have exactly the same actual weapon/role roster, including grenadiers.
            boolean accepted=MotorArtillery.sighted(level,lastCreated,new Vec3(160,64,0),0);
            check(accepted==expected,"actual support caller gate follows real order type, not 13 men / names / roles");
            if(accepted)MotorArtillery.cancelTown(town);
        }
        check(!MotorArtilleryData.get(server).busy(),"ordinary look-alikes never consume global slot");
        level.accept=false;
        var rejected=new CampaignSiegeInfantryOrder(200,MotorSquad.ORDER,13,0,160,0,0);
        check(!spawn(level,rejected,MotorSquad.GRENADIER,2000,0,13),"rejected native spawn reports failure");
        check(!MotorArtillery.eligible(level,lastCreated),"motor flag alone cannot admit an entity rejected by native insertion");
        check(SiegeInfantry.squads.get(2000).size==0,"failed native insertion does not count a squad member");
        SoldierContent.SOLDIER=null;
        check(!spawn(level,rejected,0,2001,0,13),"missing soldier type refuses spawn");
        check(!SiegeInfantry.squads.containsKey(2001),"missing type cannot create a support-capable squad");
        System.out.println("SpawnChecks assertions="+checks+" failures=0; exact production spawn grants only MotorSquad.ORDER");
    }
}
