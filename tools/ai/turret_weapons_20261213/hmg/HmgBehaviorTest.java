package tests;

import com.yourname.radaraddon.bread.block.*;
import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu;
import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.rcws.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class HmgBehaviorTest {
    static int assertions;
    static void yes(boolean ok,String message) {assertions++;if(!ok)throw new AssertionError(message);}
    static void eq(long actual,long expected,String message) {yes(actual==expected,message+": "+actual+" != "+expected);}
    static void near(Vec3 a,Vec3 b,String message) {yes(a!=null&&b!=null&&a.distanceToSqr(b)<1e-10,message+": "+a+" != "+b);}
    static ItemStack boxes(int n) {return new ItemStack(MianbaosModernwarfareModItems.AMMOBOX_1.get(),n);}
    static BlockState state() {return new BreadHmgStandBlock("heavymachinegunstandlow").defaultBlockState().setValue(BreadHmgBlock.FACING,Direction.NORTH).setValue(BreadHmgStandBlock.ANIMATED,true);}
    static HeavymachinegunBlockEntity gun(ServerLevel level,BlockPos pos) {var gun=new HeavymachinegunBlockEntity(pos,state());gun.setLevel(level);return gun;}
    static WeaponMount mounted(ServerLevel level,HeavymachinegunBlockEntity gun) {return new WeaponMount(level,new BlockPos(110000,64,120000),gun.getBlockPos(),new Vec3(30,70,40),gun);}
    static boolean shot(ServerLevel level,HeavymachinegunBlockEntity gun,WeaponMount mount) {
        return mount==null?BreadHmgFire.fire(level,gun.getBlockPos(),gun.getBlockState(),gun):ContraptionWeapons.call(mount,()->BreadHmgFire.fire(level,mount.original(),mount.state(),gun));
    }
    static void reset() {ContraptionWeapons.bound.clear();ContraptionWeapons.scope=null;ContraptionWeapons.dirty.clear();BreadHmgCbcRound.outcome=BreadHmgCbcRound.Result.FIRED;BreadHmgCbcRound.shots=0;com.yourname.radaraddon.crew.CrewGun.owns=false;com.yourname.radaraddon.turret.TurretSignals.power=false;}
    static void ammoAndReceipts() {
        reset();var level=new ServerLevel();var pos=new BlockPos(1,2,3);var gun=gun(level,pos);level.bes.put(pos,gun);level.states.put(pos,gun.getBlockState());
        var damaged=boxes(2);damaged.setDamageValue(1);yes(!BreadHmgAmmo.load(gun,damaged,false),"partial box rejected");eq(damaged.getCount(),2,"partial box unchanged");
        var reserve=boxes(2);yes(BreadHmgAmmo.load(gun,reserve,false),"full box loads");eq(reserve.getCount(),1,"exactly one box consumed");eq(gun.belt(),150,"original belt size");
        yes(!BreadHmgAmmo.load(gun,reserve,false),"nonempty belt cannot duplicate ammo");eq(reserve.getCount(),1,"nonempty belt leaves box");
        yes(shot(level,gun,null),"first accepted CBC shot");eq(gun.belt(),149,"one round per accepted CBC shot");
        yes(!shot(level,gun,null),"same-tick duplicate is denied");
        level.time++;yes(!shot(level,gun,null),"tick +1 denied");level.time++;yes(!shot(level,gun,null),"tick +2 denied");level.time++;yes(shot(level,gun,null),"original three-tick cadence");eq(gun.belt(),148,"cadence deducts two rounds");
        long committed=gun.lastShotTick();level.time+=3;BreadHmgCbcRound.outcome=BreadHmgCbcRound.Result.BLOCKED;yes(!shot(level,gun,null),"own hull refusal");eq(gun.belt(),148,"blocked shot costs no round");eq(gun.lastShotTick(),committed,"refused shot is not accepted");
        BreadHmgCbcRound.outcome=BreadHmgCbcRound.Result.UNAVAILABLE;yes(!shot(level,gun,null),"CBC failure rejected");eq(gun.belt(),148,"failed spawn costs no round");
        BreadHmgCbcRound.outcome=BreadHmgCbcRound.Result.FIRED;level.failEffects=true;yes(shot(level,gun,null),"accepted shot remains successful after cosmetic failure");eq(gun.belt(),147,"cosmetic failure still spends actual round");eq(gun.lastShotTick(),level.time,"cosmetic failure cannot bypass cooldown");yes(!shot(level,gun,null),"cosmetic failure cannot enable immediate retry");
        level.failEffects=false;gun.setLastShotTick(Long.MIN_VALUE);yes(shot(level,gun,null),"never-shot sentinel cannot overflow the cooldown");eq(gun.belt(),146,"sentinel permits one actual round");
        gun.setLastShotTick(level.time+20);yes(!shot(level,gun,null),"time rollback cannot bypass cooldown");eq(gun.belt(),146,"rollback refusal spends no ammunition");
        gun.setBelt(0);var creative=boxes(1);yes(BreadHmgAmmo.load(gun,creative,true),"existing creative behavior retained");eq(creative.getCount(),1,"creative source unchanged");
    }
    static void transformAndStorage() {
        reset();var level=new ServerLevel();var local=new BlockPos(4,2,7);var gun=gun(level,local);var mount=mounted(level,gun);
        var decoy=gun(level,local);level.bes.put(local,decoy);level.states.put(local,decoy.getBlockState());
        eq(BreadHmgAccess.position(gun).getX(),110004,"captured BE local is not built x");
        ContraptionWeapons.run(mount,()->{
            double[] offset=BreadHmgRules.muzzleBuilt(3,180,30,-10);
            // The exact model kind comes from captured state, not an unrelated world cell.
            int kind=BreadHmgAim.kind(level,mount.original());eq(kind,BreadHmgRules.kind("heavymachinegunstandlow"),"captured model kind");
            offset=BreadHmgRules.muzzleBuilt(kind,180,30,-10);
            Vec3 localMuzzle=new Vec3(local.x()+.5+offset[0],local.y()+offset[1],local.z()+.5+offset[2]);
            Vec3[] pose=BreadHmgAim.pose(level,mount.original(),Direction.NORTH,30,-10);
            near(pose[0],mount.localPoint(localMuzzle),"muzzle uses local→world once");
            Vec3 world=mount.direction(new Vec3(.1,.2,-.7));near(BreadHmgAim.toBuilt(level,mount.original(),world),new Vec3(.1,.2,-.7),"aim inverse uses exact host");
            var player=new ServerPlayer(level);var ammo=boxes(1);BreadHmgAmmo.use(level,mount.original(),player,ammo);eq(gun.belt(),150,"moving hand load changes captured gun");eq(decoy.belt(),0,"unrelated real local cell stays unchanged");eq(ammo.getCount(),0,"moving load consumes held box");
            yes(shot(level,gun,mount),"moving gun fires");near(BreadHmgCbcRound.lastFrom,BreadHmgAim.pose(level,mount.original(),Direction.NORTH,0,0)[0],"real CBC request from moved muzzle");
        });
        eq(level.updates,0,"captured changes never send a block update to the local world cell");yes(ContraptionWeapons.dirty.contains(gun),"captured state marks shared bridge dirty");yes(ContraptionWeapons.scope==null,"scope restored after normal action");
        try{BreadHmgAccess.with(gun,()->{throw new IllegalStateException("expected");});}catch(IllegalStateException expected){}yes(ContraptionWeapons.scope==null,"scope restored after failure");
    }
    static void mountAndIdentity() {
        reset();var level=new ServerLevel();var gun=gun(level,new BlockPos(4,2,7));var mount=mounted(level,gun);var player=new ServerPlayer(level);
        Vec3 seatAt=ContraptionWeapons.call(mount,()->BreadHmgControl.seatPoint(level,mount.original()));player.setPos(seatAt.x,seatAt.y,seatAt.z);
        level.allowSpawn=false;ContraptionWeapons.run(mount,()->BreadHmgControl.mount(player,mount.original()));yes(gun.operator()==null&&player.getVehicle()==null,"failed seat add creates no operator");
        level.allowSpawn=true;player.rideAccepted=false;ContraptionWeapons.run(mount,()->BreadHmgControl.mount(player,mount.original()));yes(gun.operator()==null&&player.getVehicle()==null,"failed riding creates no operator");
        player.rideAccepted=true;ContraptionWeapons.run(mount,()->BreadHmgControl.mount(player,mount.original()));yes(player.getVehicle() instanceof BreadHmgSeatEntity,"actual seat created");yes(player.getUUID().equals(gun.operator()),"actual operator recorded");
        var seat=(BreadHmgSeatEntity)player.getVehicle();yes(seat.weapon()==gun,"seat resolves exact captured BE");seat.tick();near(seat.at,seatAt,"seat follows same transformed frame");
        var second=gun(level,gun.getBlockPos());var other=mounted(level,second);yes(!mount.address().equals(other.address()),"same local cell has distinct structure identity");
        BreadHmgControl.trigger(player,mount.original(),true);eq(gun.triggerUntil(),level.time+10,"seat-authorized trigger accepted");eq(second.triggerUntil(),Long.MIN_VALUE,"same original coordinate other host untouched");
        BreadHmgControl.trigger(player,new BlockPos(9,9,9),false);eq(gun.triggerUntil(),level.time+10,"wrong coordinate cannot control seat");
        var buf=new FriendlyByteBuf();seat.writeSpawnData(buf);var clientSeat=new BreadHmgSeatEntity(null,level);clientSeat.readSpawnData(buf);yes(clientSeat.weapon()==gun,"spawn data keeps exact moving identity");
        WeaponAddress stale=new WeaponAddress(mount.id,java.util.UUID.randomUUID(),mount.local());yes(ContraptionWeapons.resolve(level,stale)==null,"UUID rejects recycled entity id");
        second.setOperator(java.util.UUID.randomUUID());ContraptionWeapons.bound.remove(gun);seat.tick();yes(seat.isRemoved(),"removed/disassembled host releases nonpersistent seat");yes(second.operator()!=null,"invalid old seat never clears other gun");
    }
    static void reloadAndPersistence() {
        reset();var level=new ServerLevel();var gun=gun(level,new BlockPos(4,2,7));var mount=mounted(level,gun);var player=new ServerPlayer(level);
        Vec3 p=ContraptionWeapons.call(mount,()->BreadHmgControl.seatPoint(level,mount.original()));player.setPos(p.x,p.y,p.z);ContraptionWeapons.run(mount,()->BreadHmgControl.mount(player,mount.original()));
        gun.setItem(0,boxes(1));BreadHmgControl.reload(player,mount.original());eq(gun.reloadUntil(),160,"reload keeps original 60 ticks");
        level.time=159;ContraptionWeapons.run(mount,()->BreadHmgControl.tick(level,mount.original(),gun));eq(gun.belt(),0,"no ammo before reload completes");eq(gun.getItem(0).getCount(),1,"reserve untouched before completion");
        level.time=160;ContraptionWeapons.run(mount,()->BreadHmgControl.tick(level,mount.original(),gun));eq(gun.belt(),150,"reload consumes actual mounted inventory");eq(gun.getItem(0).getCount(),0,"reload consumes exactly one real reserve box");eq(gun.reloadUntil(),Long.MIN_VALUE,"reload timer finishes");
        gun.setBelt(0);gun.setReloadUntil(220);level.time=220;ContraptionWeapons.run(mount,()->BreadHmgControl.tick(level,mount.original(),gun));eq(gun.belt(),0,"empty inventories cannot synthesize reserve ammo");
        player.inventory.setItem(2,boxes(1));BreadHmgControl.reload(player,mount.original());level.time=280;ContraptionWeapons.run(mount,()->BreadHmgControl.tick(level,mount.original(),gun));eq(gun.belt(),150,"manual reload can use the actual operator inventory");eq(player.inventory.getItem(2).getCount(),0,"actual operator box deducted");
        gun.setAim(32,-17);gun.setBelt(37);gun.setLastShotTick(279);gun.setReloadUntil(340);gun.setItem(0,boxes(2));CompoundTag saved=gun.saveWithFullMetadata();
        var restored=gun(level,gun.getBlockPos());restored.load(saved);eq(restored.belt(),37,"save/load belt conservation");eq(restored.getItem(0).getCount(),2,"save/load box conservation");eq(restored.reloadUntil(),340,"save/load preserves in-progress reload timer");eq(restored.lastShotTick(),279,"save/load preserves last accepted shot");yes(restored.operator()==null,"offline operator is not restored");yes(Math.abs(restored.aimYaw()-32)<1e-9,"aim persisted");
        restored.load(new CompoundTag());eq(restored.belt(),0,"old empty NBT creates no rounds");eq(restored.getItem(0).getCount(),0,"old empty NBT creates no boxes");eq(restored.reloadUntil(),Long.MIN_VALUE,"old NBT has inactive reload");
    }
    static void menuAndDevice() {
        reset();var level=new ServerLevel();var gun=gun(level,new BlockPos(4,2,7));var mount=mounted(level,gun);var player=new ServerPlayer(level);Vec3 at=ContraptionWeapons.call(mount,()->BreadHmgAim.pose(level,mount.original(),Direction.NORTH,0,0)[0]);player.setPos(at.x,at.y,at.z);
        var menu=new HeavymachinegunguiMenu(1,player.inventory,gun);eq(menu.slots.size(),37,"server slot topology fixed");yes(menu.stillValid(player),"moving menu near actual weapon stays valid");
        var buf=new FriendlyByteBuf();buf.writeBlockPos(mount.original());buf.writeBoolean(true);mount.address().write(buf);var client=new HeavymachinegunguiMenu(1,player.inventory,buf);yes(client.block==gun,"client menu resolves exact host");eq(client.slots.size(),37,"client slot topology matches");
        player.setPos(200,200,200);yes(!menu.stillValid(player),"far menu rejected");player.setPos(at.x,at.y,at.z);
        ContraptionWeapons.bound.remove(gun);yes(!menu.stillValid(player),"removed host rejects open menu");var absent=new HeavymachinegunguiMenu(2,player.inventory,(net.minecraft.world.level.block.entity.BlockEntity)null);eq(absent.slots.size(),37,"client missing snapshot still has all slots");yes(!absent.stillValid(player),"missing state never grants control");
        var fresh=gun(level,new BlockPos(4,2,7));fresh.setBlockState(state().setValue(BreadHmgStandBlock.ANIMATED,false));var moving=mounted(level,fresh);var device=new BreadHmgContraptionDevice();yes(device.permitsMissingNbt(fresh.getBlockState()),"known old unanimated stand can create empty BE");ContraptionWeapons.run(moving,()->device.tick(moving));yes(fresh.getBlockState().getValue(BreadHmgStandBlock.ANIMATED),"captured legacy stand activates BE rendering");yes(!device.permitsMissingNbt(fresh.getBlockState()),"active stand missing inventory is never silently replaced");
    }
    static void legacyGeometry() {
        reset();var pos=new BlockPos(3,4,5);var legacy=new LegacyMgRcwsBlock();
        float[] pivot=RcwsMountPose.legacyPitchPivot();yes(pivot[0]==.5F&&pivot[1]==1.25F&&pivot[2]==.5F,"green model keeps its real trunnion");
        for(Direction facing:new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}) {
            var state=legacy.defaultBlockState().setValue(MgRcwsBlock.FACING,facing);float yaw=RcwsMountPose.restYaw(facing);Vec3 forward=RcwsMountPose.look(yaw,0);
            Vec3 expected=new Vec3(pos.x()+.5,pos.y()+21.0/16,pos.z()+.5).add(forward.scale(1.85));near(RcwsMountPose.muzzle(pos,state,yaw,0),expected,"legacy model muzzle preserves facing "+facing);
            float pitch=-35;Vec3 axis=RcwsMountPose.look(yaw,pitch);double rad=Math.toRadians(-pitch);Vec3 elevated=new Vec3(pos.x()+.5,pos.y()+1.25+.0625*Math.cos(rad)+1.5*Math.sin(rad),pos.z()+.5).add(forward.scale(1.5*Math.cos(rad)-.0625*Math.sin(rad))).add(axis.scale(.35));
            near(RcwsMountPose.muzzle(pos,state,yaw,pitch),elevated,"legacy pitched muzzle follows gun group "+facing);
        }
        var level=new ServerLevel();var gun=gun(level,new BlockPos(4,2,7));var mount=mounted(level,gun);var frame=new RcwsContraptionFrame(mount);var local=new RcwsBallistics.Vec3d(4.5,3.25,7.5);var out=frame.pointToWorld(local);near(new Vec3(out.x(),out.y(),out.z()),mount.localPoint(new Vec3(local.x(),local.y(),local.z())),"RCWS frame consumes local coordinates without subtracting anchor twice");var direction=new RcwsBallistics.Vec3d(.25,.5,-1);var inverse=frame.dirToLocal(frame.dirToWorld(direction));near(new Vec3(inverse.x(),inverse.y(),inverse.z()),new Vec3(direction.x(),direction.y(),direction.z()),"RCWS moving aim round trip");yes(frame.pointToWorld(null)==null,"invalid point propagates safely");
    }
    static void stationAmmoInteractions() {
        reset();
        for(boolean moving:new boolean[]{false,true}) {
            int[] damages={0,75,150,999,-4,900};int[] maximums={150,150,150,150,150,0};int[] expected={250,125,0,0,250,250};
            for(int i=0;i<damages.length;i++) {
                var level=new ServerLevel();var player=new ServerPlayer(level);var local=new BlockPos(4,2,7);
                var block=new LegacyMgRcwsBlock();var state=block.defaultBlockState().setValue(LegacyMgRcwsBlock.ANIMATED,true);
                var station=new RcwsStationBlockEntity(local,state);station.setLevel(level);level.bes.put(local,station);level.states.put(local,state);
                var ammo=boxes(2);ammo.setDamageValue(damages[i]);ammo.maxDamage=maximums[i];player.held=ammo;
                if(moving) {
                    var mount=new WeaponMount(level,new BlockPos(110000,64,120000),local,new Vec3(30,70,40),station);
                    yes(ContraptionWeapons.call(mount,()->new RcwsContraptionDevice().interact(mount,player,InteractionHand.MAIN_HAND,Direction.NORTH)),"moving real ammo click handled");
                } else yes(block.use(state,level,local,player,InteractionHand.MAIN_HAND,null).consumesAction(),"world real ammo click handled");
                eq(station.gunAmmo(),expected[i],"actual ammo contents "+moving+" / damage="+damages[i]+" max="+maximums[i]);
                eq(ammo.getCount(),expected[i]>0?1:2,"box consumed only after nonempty admission "+moving+" / "+i);
                if(expected[i]==0)eq(station.loadCalls,0,"empty box never reaches gun admission");
            }
            var level=new ServerLevel();var player=new ServerPlayer(level);var local=new BlockPos(4,2,7);var block=new LegacyMgRcwsBlock();var state=block.defaultBlockState().setValue(LegacyMgRcwsBlock.ANIMATED,true);var station=new RcwsStationBlockEntity(local,state);station.setLevel(level);level.bes.put(local,station);
            player.held=new ItemStack(new Object(),2);
            if(moving) {
                var mount=new WeaponMount(level,new BlockPos(110000,64,120000),local,new Vec3(30,70,40),station);
                yes(!ContraptionWeapons.call(mount,()->new RcwsContraptionDevice().interact(mount,player,InteractionHand.MAIN_HAND,Direction.NORTH)),"moving non-ammo item is not swallowed");
            } else yes(!block.use(state,level,local,player,InteractionHand.MAIN_HAND,null).consumesAction(),"world non-ammo item is not swallowed");
            eq(station.gunAmmo(),0,"non-ammo creates no rounds");eq(player.held.getCount(),2,"non-ammo item is unchanged");
            player.held=boxes(2);station.rounds=37;
            if(moving){var mount=ContraptionWeapons.byBE(station);ContraptionWeapons.run(mount,()->new RcwsContraptionDevice().interact(mount,player,InteractionHand.MAIN_HAND,Direction.NORTH));}
            else block.use(state,level,local,player,InteractionHand.MAIN_HAND,null);
            eq(station.gunAmmo(),37,"occupied station retains its real rounds");eq(player.held.getCount(),2,"occupied station consumes no box");
        }
    }
    /** Independent review: the retired seat must not revoke a later operator of this exact gun. */
    static void seatReplacement() {
        for(boolean moving:new boolean[]{false,true})for(boolean samePlayer:new boolean[]{false,true}) {
            reset();var level=new ServerLevel();var gun=gun(level,new BlockPos(4,2,7));
            var mount=moving?mounted(level,gun):null;
            if(!moving){level.bes.put(gun.getBlockPos(),gun);level.states.put(gun.getBlockPos(),gun.getBlockState());}
            var address=moving?mount.original():gun.getBlockPos();
            var oldPlayer=new ServerPlayer(level);
            Vec3 point=moving?ContraptionWeapons.call(mount,()->BreadHmgControl.seatPoint(level,address)):BreadHmgControl.seatPoint(level,address);
            oldPlayer.setPos(point.x,point.y,point.z);
            if(moving)ContraptionWeapons.run(mount,()->BreadHmgControl.mount(oldPlayer,address));else BreadHmgControl.mount(oldPlayer,address);
            var old=(BreadHmgSeatEntity)oldPlayer.getVehicle();
            old.passengers.clear();oldPlayer.vehicle=null;
            var player=samePlayer?oldPlayer:new ServerPlayer(level);player.setPos(point.x,point.y,point.z);
            if(moving)ContraptionWeapons.run(mount,()->BreadHmgControl.mount(player,address));else BreadHmgControl.mount(player,address);
            var current=(BreadHmgSeatEntity)player.getVehicle();
            yes(current!=old&&player.getUUID().equals(gun.operator()),"new actual seat owns operator before old empty seat tick");
            BreadHmgControl.trigger(player,address,true);long held=gun.triggerUntil();
            old.tick();
            yes(old.isRemoved()&&player.getVehicle()==current,"empty old seat is removed without dismounting replacement");
            yes(player.getUUID().equals(gun.operator()),"old empty seat cannot clear a newly mounted seat's operator");
            eq(gun.triggerUntil(),held,"old empty seat cannot clear the replacement's active trigger");
            level.time++;BreadHmgControl.trigger(player,address,true);
            eq(gun.triggerUntil(),level.time+BreadHmgRules.TRIGGER_HOLD_TICKS,"new actual seat remains authorized after old cleanup");
            current.passengers.clear();player.vehicle=null;current.tick();
            yes(gun.operator()==null,"normal last-seat exit still clears the operator");
            eq(gun.triggerUntil(),Long.MIN_VALUE,"normal last-seat exit clears the held trigger");
        }
    }
    public static void main(String[] args) {
        String test=args.length==0?"all":args[0];
        if(test.equals("all")||test.equals("fire"))ammoAndReceipts();
        if(test.equals("all")||test.equals("frame"))transformAndStorage();
        if(test.equals("all")||test.equals("seat"))mountAndIdentity();
        if(test.equals("all")||test.equals("save"))reloadAndPersistence();
        if(test.equals("all")||test.equals("menu"))menuAndDevice();
        if(test.equals("all")||test.equals("geometry"))legacyGeometry();
        if(test.equals("all")||test.equals("station-ammo"))stationAmmoInteractions();
        if(test.equals("all")||test.equals("seat-race"))seatReplacement();
        System.out.println("PASS "+test+" "+assertions+" assertions; production methods executed, engine/Create/CBC boundaries are deterministic facades");
    }
}
