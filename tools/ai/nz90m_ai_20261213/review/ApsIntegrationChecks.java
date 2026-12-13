package com.yourname.radaraddon.bread.hardkill;

import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.secondary.GroundTankAps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Independent integration assertions. Native production callbacks, not a test surrogate, debit both budgets. */
public final class ApsIntegrationChecks {
    private static int assertions, scenarios;
    private static final BreadApsContraptionDevice TICKER=new BreadApsContraptionDevice();
    private static void check(boolean pass,String message){assertions++;if(!pass)throw new AssertionError(message);}
    private static void scenario(String name,Runnable body){
        GroundGuardCombat.clearAll();GroundTankAps.stopped(null);ContraptionWeapons.bound.clear();ContraptionWeapons.dirty.clear();ContraptionWeapons.scope=null;
        BreadApsThreats.list.clear();BreadApsThreats.kills=0;VsPhysics.ship=new Object();VsPhysics.shipLoaded=true;
        body.run();scenarios++;System.out.println("PASS "+name);
    }
    private static final class Rig {
        final ServerLevel level=new ServerLevel();
        final GroundCoreBlockEntity core=new GroundCoreBlockEntity(new BlockPos(2,1,1));
        final BreadApsLauncherBlock block=new BreadApsLauncherBlock(BreadApsColor.GREEN,4,BreadApsKind.ROTATING);
        final List<WeaponMount> mounts=new ArrayList<>();
        final CampaignSavedData data=CampaignSavedData.get(level);
        Rig(int... rounds){
            level.time=100;core.setLevel(level);core.getPersistentData().putBoolean("GuardAttackDisabled",true);level.bes.put(core.getBlockPos(),core);
            CampaignUnit unit=new CampaignUnit(UUID.randomUUID(),1,0,0,CampaignKind.T72,Vec3.ZERO);
            unit.blueprint="radaraddon:n90m";unit.shipId=7;unit.representation="LIVE";data.unit=unit;
            for(int n:rounds)add(n);
        }
        WeaponMount add(int rounds){
            var local=new BlockPos(5+mounts.size()*3,2,2);var be=new BreadApsBlockEntity(block.type,local,block.defaultBlockState());
            var tag=new CompoundTag();tag.data.put("Items",new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(),rounds));
            tag.putBoolean("aps_sealed",true);tag.putInt("aps_sealed_remaining",rounds);be.load(tag);
            var root=new WeaponMount(level,new BlockPos(100,40,100),local,new Vec3(1000,80,2000));root.ship=VsPhysics.ship;root.put(local,be);
            var mount=ContraptionWeapons.byBE(be);mounts.add(mount);return mount;
        }
        void coreTick(){GroundGuardCombat.coreTick(level,core.getBlockPos(),"n90m");}
        void tick(){level.time++;coreTick();for(var m:List.copyOf(mounts))TICKER.tick(m);}
        BreadApsBlockEntity be(int index){return (BreadApsBlockEntity)mounts.get(index).blockEntity();}
        int stock(){return mounts.stream().mapToInt(m->((BreadApsBlockEntity)m.blockEntity()).rounds()).sum();}
        void waitReady(){BreadApsThreats.list.clear();for(int i=0;i<11;i++)tick();}
        Entity incoming(int index){
            BreadApsThreats.list.clear();var e=new Entity();e.world=level;
            var mount=mounts.get(index);e.p=mount.point(Vec3.atCenterOf(mount.original())).add(8,0,0);e.v=new Vec3(-1,0,0);BreadApsThreats.list.add(e);return e;
        }
        void nativeShot(int index){var e=incoming(index);tick();check(e.removed,"native incoming munition is intercepted");}
    }
    public static void main(String[] args){
        scenario("native intercept synchronously debits core and campaign",()->{
            Rig r=new Rig(4);r.coreTick();check(r.data.unit.guardApsRemaining==4,"initial campaign budget4");
            for(int expected=3;expected>=0;expected--){
                r.nativeShot(0);
                check(r.be(0).rounds()==expected,"native inventory debit "+expected);
                check(GroundGuardCombat.apsRemaining(r.level,7)==expected,"same-tick core aggregate debit "+expected);
                check(r.data.unit.guardApsRemaining==expected,"same-tick campaign debit "+expected);
                check(r.data.unit.save().getInt("guardApsRemaining")==expected,"save immediately after native shot sees latest debit "+expected);
                r.waitReady();
            }
            var fifth=r.incoming(0);r.tick();check(!fifth.removed&&r.stock()==0,"no fifth shot");
            check(r.be(0).energy()==0&&r.mounts.get(0).state().getValue(BreadApsLauncherBlock.POWERED),"empty APS remains on with0FE");
        });
        scenario("multiple launchers share aggregate without recursive debit",()->{
            Rig r=new Rig(2,2);r.coreTick();check(r.stock()==4,"combined starting stock4");
            int total=4;
            for(int step=0;step<4;step++){
                int index=r.be(0).rounds()>0?0:1;r.nativeShot(index);total--;
                check(r.stock()==total,"one native intercept removes exactly one across launchers");
                check(GroundGuardCombat.apsRemaining(r.level,7)==total&&r.data.unit.guardApsRemaining==total,"core and campaign track total, not first launcher");
                r.waitReady();
            }
        });
        scenario("campaign cap and smaller actual stock reconcile in first service",()->{
            Rig r=new Rig(4,4);r.data.unit.guardApsRemaining=2;r.coreTick();
            check(r.stock()==2&&GroundGuardCombat.apsRemaining(r.level,7)==2,"prior cap2 distributed once");
            r.data.unit.guardApsRemaining=4;GroundGuardCombat.capApsRemaining(r.level,7,4);r.tick();
            check(r.stock()==2&&r.data.unit.guardApsRemaining==2,"larger observation cannot refill");
            Rig partial=new Rig(2);partial.coreTick();
            check(partial.data.unit.guardApsRemaining==2,"initial native partial magazine reaches campaign before possible virtualization");
        });
        scenario("virtualization and new core retain same identity budget",()->{
            Rig r=new Rig(4);r.coreTick();r.nativeShot(0);
            CompoundTag saved=r.data.unit.save();GroundGuardCombat.forget(7);
            check(GroundGuardCombat.apsRemaining(r.level,7)==-1,"pool lifecycle removes old runtime controller");
            ContraptionWeapons.bound.clear();r.mounts.clear();r.data.unit=CampaignUnit.load(saved);r.data.unit.representation="VIRTUAL";r.data.unit.shipId=0;
            check(r.data.unit.guardApsRemaining==3,"virtual representation stores3");
            Rig fresh=new Rig(4);fresh.data.unit=r.data.unit;fresh.data.unit.representation="LIVE";fresh.data.unit.shipId=7;fresh.coreTick();
            check(fresh.stock()==3&&GroundGuardCombat.apsRemaining(fresh.level,7)==3,"new blueprint core capped to identity3");
        });
        scenario("new identity on same pool ship starts fresh once",()->{
            Rig old=new Rig(0);old.coreTick();check(old.data.unit.guardApsRemaining==0,"empty veteran observed0");
            GroundGuardCombat.forget(7);ContraptionWeapons.bound.clear();
            Rig fresh=new Rig(4);fresh.coreTick();check(fresh.stock()==4&&fresh.data.unit.guardApsRemaining==4,"genuinely new identity may start4");
        });
        scenario("stale detached launcher cannot debit replacement",()->{
            Rig r=new Rig(4);r.coreTick();var old=r.be(0);var mount=r.mounts.get(0);
            var replacement=new BreadApsBlockEntity(r.block.type,mount.local(),mount.state());replacement.load(old.saveWithFullMetadata());mount.put(mount.local(),replacement);
            r.mounts.set(0,ContraptionWeapons.byBE(replacement));
            check(old.spendRound(),"stale local object can consume only its detached object inventory");
            check(GroundGuardCombat.apsRemaining(r.level,7)==4&&r.data.unit.guardApsRemaining==4,"stale identity has no budget write authority");
            r.level.time+=20;r.coreTick();check(r.stock()==4,"replacement is retained by exact new registration");
        });
        scenario("loaded core budget survives absent launcher and identity save",()->{
            Rig r=new Rig();r.core.getPersistentData().putInt("GuardApsRemaining",2);r.coreTick();
            check(GroundGuardCombat.apsRemaining(r.level,7)==2,"absent device does not delete stored core budget");
            // Campaign lifecycle capture is the explicit checkpoint when no launcher can run service.
            try {
                var capture=CampaignGuardAps.class.getDeclaredMethod("capture",ServerLevel.class,CampaignSavedData.class,CampaignUnit.class,long.class);
                capture.setAccessible(true);capture.invoke(null,r.level,r.data,r.data.unit,7L);
            } catch(ReflectiveOperationException e){throw new AssertionError(e);}
            check(r.data.unit.guardApsRemaining==2,"core with no loaded launcher persists its budget to campaign before virtualizing");
            r.add(4);r.level.time+=20;r.coreTick();check(r.stock()==2,"late launcher inherits existing2");
        });
        System.out.println("ApsIntegrationChecks: "+scenarios+" scenarios / "+assertions+" assertions PASS");
    }
}
