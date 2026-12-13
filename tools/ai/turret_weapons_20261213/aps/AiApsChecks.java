package com.yourname.radaraddon.bread.hardkill;

import static com.yourname.radaraddon.bread.hardkill.ApsChecks.*;
import com.yourname.radaraddon.ai.ground.secondary.GroundTankAps;
import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;

/** Real lease + real APS ticker, with explicit engine/ownership fixtures from ai_facades.py. */
final class AiApsChecks {
    static final String MARKER="radaraddon_ai_aps_before_power";
    static Rig aiRig(){Rig r=new Rig();VsPhysics.ship=new Object();r.mount.ship=VsPhysics.ship;return r;}
    static boolean service(Rig r){return GroundTankAps.service(r.level,7,r.be,r.mount,r.level.time);}
    static boolean on(Rig r){return r.mount.state().getValue(BreadApsLauncherBlock.POWERED);}
    static int tubes(Rig r){return r.mount.state().getValue(r.launcher.roundsProperty());}

    static void run(){
        scenario("AI empty native APS intercepts with no inventory or FE mutation",()->{
            Rig r=aiRig();Entity e=r.incoming(8);check(service(r),"live own ship may lease APS");
            check(on(r)&&tubes(r)==4,"off launcher is powered and ready in visual state");
            check(BreadApsThreats.kills==0&&r.level.clips==0,"controller service never ticks/fires independently");
            check(r.be.getPersistentData().contains(MARKER,Tag.TAG_BYTE)&&!r.be.getPersistentData().getBoolean(MARKER),"old off switch saved as restoration data");
            DEVICE.tick(r.mount);check(e.removed&&BreadApsThreats.kills==1,"native scan/fire works with zero stored ammunition and energy");
            check(r.be.rounds()==0&&r.be.energy()==0,"AI fire neither fills nor consumes real inventory/FE");
            check(on(r)&&r.be.cooldown()==10&&tubes(r)==0,"last virtual shot stays on with native cooldown and empty tubes");
            check(r.level.writes==0&&r.level.dirty==0,"AI state change never writes a real world local-coordinate cell");
            Player p=new Player();p.sneak=true;DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);
            check(on(r)&&p.messages.size()==1,"current AI lease holds powered state and explains control in status");
            int kills=BreadApsThreats.kills;BreadApsThreats.list.clear();
            for(int i=1;i<=10;i++){r.level.time++;check(service(r),"refresh lease tick "+i);DEVICE.tick(r.mount);}
            check(r.be.cooldown()==0&&tubes(r)==4&&BreadApsThreats.kills==kills,"ten native ticks restore appearance, no spurious intercept");
            Entity second=r.incoming(8);r.level.time++;service(r);DEVICE.tick(r.mount);
            check(second.removed&&r.be.cooldown()==10&&r.be.rounds()==0&&r.be.energy()==0,"next native intercept repeats without resource duplication");
        });
        scenario("AI lease expiry restores original off state before scan",()->{
            Rig r=aiRig();r.be.addRounds(2);r.be.setEnergy(6100);check(service(r),"lease starts");
            r.level.time++;check(GroundTankAps.active(r.be,r.level.time),"one missed controller tick remains valid");
            Entity e=r.incoming(8);r.level.time++;int scan=BreadApsThreats.scanned;DEVICE.tick(r.mount);
            check(!on(r)&&!e.removed&&BreadApsThreats.scanned==scan&&r.level.clips==0,"age two expires before any interception work");
            check(r.be.rounds()==2&&r.be.energy()==6100&&tubes(r)==2,"original player inventory and visual count restored exactly");
            check(!r.be.getPersistentData().contains(MARKER,Tag.TAG_BYTE),"restoration marker consumed after release");
            check(!GroundTankAps.active(r.be,r.level.time),"no stale resource exemption remains");
        });
        scenario("AI expiry during rounds sync cannot replay an old powered snapshot",()->{
            Rig r=aiRig();check(service(r),"empty original-off launcher leased before deferred sync");r.level.time+=2;
            r.be.syncRounds();check(!on(r)&&tubes(r)==0,"age-two sync restores off without replaying old powered state");
            check(!r.be.getPersistentData().contains(MARKER,Tag.TAG_BYTE),"rounds-triggered expiry consumes only restoration marker");
            check(service(r),"current AI can lease again");r.level.time+=2;r.be.setEnergy(1234);
            check(!on(r)&&r.be.energy()==1234&&r.be.rounds()==0,"setChanged-triggered expiry also preserves original off and real energy update");
            Entity e=r.incoming(8);int scanned=BreadApsThreats.scanned;DEVICE.tick(r.mount);
            check(!e.removed&&BreadApsThreats.scanned==scanned,"stale appearance sync cannot cause an extra native interception");
        });
        scenario("AI original on state restores normal player resource rules",()->{
            Rig r=aiRig();r.ready(1,6000);check(service(r),"original powered launcher leased");
            check(r.be.getPersistentData().getBoolean(MARKER),"original on switch saved");
            GroundTankAps.release(r.be);check(on(r)&&r.be.rounds()==1&&r.be.energy()==6000,"release preserves native on/inventory/energy");
            Entity e=r.incoming(8);DEVICE.tick(r.mount);check(e.removed&&r.be.rounds()==0&&r.be.energy()==4000,"first player-mode shot spends actual round and FE");
            check(!on(r),"native last-round switch off resumes after lease");
        });
        scenario("AI standby bypass never drains structure or mother batteries",()->{
            Rig r=aiRig();Energy battery=new Energy(10000,20000);r.addBattery(r.local.relative(Direction.EAST),battery);
            r.be.addRounds(3);r.be.setEnergy(399);while(!BreadApsPower.standbyTick(r.level.time,r.mount.original().asLong()))r.level.time++;
            check(service(r),"lease before scheduled standby");DEVICE.tick(r.mount);
            check(on(r)&&r.be.rounds()==3&&r.be.energy()==399&&battery.stored==10000&&battery.transactions==0,"AI standby does not borrow, refill or spend real FE");
            GroundTankAps.release(r.be);check(!on(r)&&r.be.rounds()==3&&r.be.energy()==399,"exit leaves exact pre-existing resources");
        });
        scenario("AI expiry and first player interaction share current switch state",()->{
            Rig r=aiRig();service(r);r.level.time+=2;Player p=new Player();
            p.held=new net.minecraft.world.item.ItemStack(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems.AP_SAMMO.get(),2);
            DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);
            check(!on(r)&&r.be.rounds()==2&&p.held.isEmpty(),"first ammo click after expiry uses restored off state");
            r.be.setEnergy(5000);service(r);r.level.time+=2;p.sneak=true;
            DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);
            check(on(r)&&!GroundTankAps.active(r.be,r.level.time),"first sneak click after expiry toggles restored off into native player on");
            check(r.be.rounds()==2&&r.be.energy()==5000,"restoration and explicit player switch leave resources untouched");
        });
        scenario("AI host and captured instance identities are strict",()->{
            Rig r=aiRig();check(!GroundTankAps.service(r.level,8,r.be,r.mount,r.level.time),"wrong ship rejected");
            check(!GroundTankAps.service(r.level,7,r.be,null,r.level.time),"captured APS cannot be claimed as world block");
            WeaponMount other=new WeaponMount(r.level,r.anchor,r.local,Vec3.ZERO);other.ship=r.mount.ship;other.bes.put(other.original(),r.be);other.states.put(other.original(),r.be.getBlockState());
            check(!GroundTankAps.service(r.level,7,r.be,other,r.level.time),"different entity UUID rejected even with same coordinates and BE");
            check(!GroundTankAps.service(r.level,7,r.be,r.mount,r.level.time+1),"future clock cannot extend lease");
            ServerLevel foreign=new ServerLevel();foreign.server=r.level;foreign.time=r.level.time;
            check(!GroundTankAps.service(foreign,7,r.be,r.mount,foreign.time),"same server and ship ID in a different world cannot claim this APS");
            r.level.mainThread=false;check(!service(r),"off-thread controller refused");r.level.mainThread=true;
            check(service(r),"valid current address accepted");r.mount.identity=java.util.UUID.randomUUID();
            check(!GroundTankAps.active(r.be,r.level.time)&&!on(r),"changing captured entity address invalidates and restores lease");
            check(service(r),"new valid host address can obtain fresh lease");VsPhysics.shipLoaded=false;
            check(!GroundTankAps.active(r.be,r.level.time)&&!on(r),"unloaded parent ship immediately invalidates claim");
        });
        scenario("AI save reload marker restores power and never authorizes resources",()->{
            Rig r=aiRig();r.be.addRounds(2);r.be.setEnergy(6789);check(service(r),"lease begins before save");
            CompoundTag saved=r.be.saveWithFullMetadata();check(((CompoundTag)saved.data.get("ForgeData")).contains(MARKER,Tag.TAG_BYTE),"restoration stored through Forge persistent data serialization");
            BreadApsBlockEntity loaded=new BreadApsBlockEntity(r.launcher.type,r.local,r.mount.state());loaded.load(saved);r.mount.put(r.local,loaded);
            WeaponMount newMount=ContraptionWeapons.byBE(loaded);newMount.ship=VsPhysics.ship;
            GroundTankAps.loaded(loaded);
            check(!newMount.state().getValue(BreadApsLauncherBlock.POWERED),"fresh loaded BE restores pre-AI off even though saved block state was on");
            check(!GroundTankAps.active(loaded,r.level.time)&&loaded.rounds()==2&&loaded.energy()==6789,"saved marker cannot grant virtual ammo or energy");
            check(!loaded.getPersistentData().contains(MARKER,Tag.TAG_BYTE),"fresh loaded restoration consumed once");
            check(GroundTankAps.service(r.level,7,loaded,newMount,r.level.time),"current live AI may freshly lease restored device");
            GroundTankAps.release(loaded);check(!newMount.state().getValue(BreadApsLauncherBlock.POWERED),"new claim remembered original off rather than saved forced on");
        });
        scenario("AI world block load restores original switch and exact instance",()->{
            ServerLevel l=new ServerLevel();VsPhysics.ship=new Object();BreadApsLauncherBlock b=new BreadApsLauncherBlock(BreadApsColor.SAND,2,BreadApsKind.VEHICLE);BlockPos p=new BlockPos(9,50,9);
            BreadApsBlockEntity be=new BreadApsBlockEntity(b.type,p,b.defaultBlockState());be.setLevel(l);l.bes.put(p,be);l.states.put(p,be.getBlockState());be.addRounds(1);be.setEnergy(5000);
            check(GroundTankAps.service(l,7,be,null,l.time),"current world BE on exact ship accepted");CompoundTag saved=be.saveWithFullMetadata();
            BreadApsBlockEntity restored=new BreadApsBlockEntity(b.type,p,be.getBlockState());restored.load(saved);restored.setLevel(l);l.bes.put(p,restored);l.states.put(p,restored.getBlockState());
            restored.onLoad();l.runTasks();check(!restored.getBlockState().getValue(BreadApsLauncherBlock.POWERED),"onLoad restores world APS before powered ticker");
            check(restored.rounds()==1&&restored.energy()==5000,"world restoration preserves real resources");int writes=l.writes;
            GroundTankAps.release(be);check(l.writes==writes,"detached previous instance cannot change replacement block");
            check(!GroundTankAps.service(l,7,be,null,l.time),"old replaced BE cannot receive a new lease");
        });
        scenario("AI orphan restoration does not overwrite a legitimate original on switch",()->{
            Rig r=aiRig();r.ready(1,0);check(service(r),"original on with no FE leased");CompoundTag saved=r.be.saveWithFullMetadata();GroundTankAps.stopped(null);
            BreadApsBlockEntity restored=new BreadApsBlockEntity(r.launcher.type,r.local,r.mount.state());restored.load(saved);r.mount.put(r.local,restored);WeaponMount mount=ContraptionWeapons.byBE(restored);mount.ship=VsPhysics.ship;
            GroundTankAps.loaded(restored);check(mount.state().getValue(BreadApsLauncherBlock.POWERED),"marker true restores original on");
            Entity e=r.incoming(8);DEVICE.tick(mount);check(!e.removed&&restored.rounds()==1&&restored.energy()==0,"orphan marker never grants free intercept despite old on state");
        });
        scenario("AI resources retain IFF, scan and ray budget",()->{
            Rig r=aiRig();service(r);Entity friend=r.incoming(8);friend.friendly=true;DEVICE.tick(r.mount);
            check(!friend.removed&&r.level.clips==0,"AI bypass leaves native friendly filter intact");
            friend.friendly=false;r.level.blocked=true;DEVICE.tick(r.mount);check(!friend.removed&&r.level.clips==1,"AI bypass leaves native occlusion intact");
            BreadApsThreats.list.clear();for(int i=0;i<50;i++)r.incoming(100+i);BreadApsThreats.scanned=0;int clips=r.level.clips;DEVICE.tick(r.mount);
            check(BreadApsThreats.scanned==32&&r.level.clips==clips,"AI scan remains bounded at 32 with no unnecessary ray");
        });
        scenario("AI client lifecycle cannot access a server lease or mutate world",()->{
            Rig r=aiRig();service(r);Level client=new Level();client.client=true;GroundTankAps.unloaded(new LevelEvent.Unload(client));
            check(GroundTankAps.active(r.be,r.level.time),"client unload event leaves server lease valid");
            BreadApsBlockEntity cb=new BreadApsBlockEntity(r.launcher.type,r.local,r.mount.state());cb.load(r.be.saveWithFullMetadata());cb.setLevel(client);
            GroundTankAps.loaded(cb);GroundTankAps.release(cb);check(!GroundTankAps.active(cb,r.level.time),"client cannot acquire active resource mode");
            check(client.writes==0&&client.dirty==0&&cb.getPersistentData().contains(MARKER,Tag.TAG_BYTE),"client neither consumes restoration data nor mutates world");
            GroundTankAps.unloaded(new LevelEvent.Unload(r.level));check(!GroundTankAps.active(r.be,r.level.time)&&!on(r),"server unload clears live claim and next native observation restores off");
        });
        scenario("AI support excludes bases and portable devices",()->{
            Rig r=aiRig();check(GroundTankAps.supported(r.be),"vehicle launcher supported");check(!GroundTankAps.supported(r.baseBe),"shared base BE is not a defensive launcher");
            check(!GroundTankAps.supported(null),"null not a defensive launcher");r.be.setRemoved();check(!GroundTankAps.supported(r.be),"removed launcher rejected");
        });
        scenario("AI vehicle variants retain green sand capacities and native fire",()->{
            for(BreadApsColor color:new BreadApsColor[]{BreadApsColor.GREEN,BreadApsColor.SAND})for(int capacity:new int[]{2,4,2}){
                reset();ServerLevel level=new ServerLevel();VsPhysics.ship=new Object();
                BreadApsLauncherBlock block=new BreadApsLauncherBlock(color,capacity,BreadApsKind.ROTATING);BlockPos local=new BlockPos(2,1,3);
                BreadApsBlockEntity be=new BreadApsBlockEntity(block.type,local,block.defaultBlockState());WeaponMount root=new WeaponMount(level,new BlockPos(100,40,100),local,new Vec3(1000,80,2000));
                root.ship=VsPhysics.ship;root.put(local,be);WeaponMount mount=ContraptionWeapons.byBE(be);
                check(GroundTankAps.service(level,7,be,mount,level.time),"variant may be controlled "+color+"/"+capacity);
                check(mount.state().getValue(block.roundsProperty())==capacity,"variant displays its own ready capacity");
                Entity incoming=new Entity();incoming.p=mount.point(Vec3.atCenterOf(mount.original())).add(8,0,0);incoming.v=new Vec3(-1,0,0);BreadApsThreats.list.add(incoming);DEVICE.tick(mount);
                check(incoming.removed&&be.cooldown()==10&&be.rounds()==0&&be.energy()==0,"variant native intercept preserves virtual resource rule");
                GroundTankAps.release(be);check(!mount.state().getValue(BreadApsLauncherBlock.POWERED),"variant original off restored");
            }
        });
    }
}
