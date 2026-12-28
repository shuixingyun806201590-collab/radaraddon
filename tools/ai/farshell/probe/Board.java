package falloutprobe;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.yourname.radaraddon.farshell.*;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.ai.ground.body.*;
import com.yourname.radaraddon.blueprint.BlueprintBlockNbt;
import org.joml.Quaternionf;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.wingman.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("falloutprobe")
@Mod.EventBusSubscriber(modid="falloutprobe")
public final class Board {
    static final Path game=Path.of("").toAbsolutePath().normalize();
    static final String[] mainShots={"01-vs-1600","02-damage","03-near","04-return","05-occluded","06-2400","07-4x","08-screen","09-live","10-out","11-create"};
    static final String[] lowShots={"01-vs-1600","06-2400","07-4x","12-limit","13-out","14-cart","15-passenger"};
    static String[] labels=mainShots;
    static int deck=224;
    static volatile boolean enabled,fail;
    static volatile int wanted,ack=-1;
    static int age,frames,last=-1;
    static final AtomicInteger pending=new AtomicInteger();
    static final Vec3 anchor=new Vec3(.5,224.5,-26.5);
    static Object ship,nearHull;
    static GroundBlueprint bp;
    static ShellShape model;
    static CampaignUnit unit;
    static BlockPos source;
    static long anchorId;
    static BitSet before;
    static int nearAge;
    static Vec3 tank=new Vec3(-14.5,225,-27.5);
    static long uid=0x4341000000010001L;
    static int closeAttempts;
    static boolean closed;
    static void promote(ServerLevel level) {
        source=new BlockPos(-17,224,-31);
        var placed=new ArrayList<BlockPos>();
        for(int k=0;k<bp.positions.size();k++){
            BlockPos p=source.offset(bp.positions.get(k));
            level.setBlock(p,Blocks.GREEN_TERRACOTTA.defaultBlockState(),2);
            placed.add(p);
        }
        var mount=source.offset(bp.tel);
        nearHull=VS2ShipOps.createShipWithBlocks(level,mount,placed);
        check(nearHull!=null,"near hull unavailable");VsPhysics.setStatic(nearHull,true);
        var yard=BlueprintBlockNbt.toShipyardPos(nearHull,mount,mount);
        unit.shipId=VsPhysics.shipId(nearHull);unit.representation="MATERIALIZING";
        anchorId=yard.asLong();
        note("PROMOTE vs="+unit.shipId+" anchor="+yard+" lost="+before);
    }
    static void restore(ServerLevel level)throws Exception{
        var tel=BlockPos.of(anchorId);
        var bind=CampaignFarShells.class.getDeclaredMethod("bind",ServerLevel.class,CampaignUnit.class,long.class);
        bind.setAccessible(true);
        var yard=(ServerLevel)VsPhysics.shipLevel(level,nearHull);
        long original=unit.shipId;
        var cold=tel.offset(12000,0,0);
        check(yard.getChunkSource().getChunkNow(cold.getX()>>4,cold.getZ()>>4)==null,"cold chunk already loaded");
        var split=ShellShape.of(Map.of(tel,Blocks.STONE.defaultBlockState(),cold,Blocks.STONE.defaultBlockState()),null,null);
        var erase=CampaignFarShells.class.getDeclaredMethod("erase",ServerLevel.class,ShellShape.class,BlockPos.class,BitSet.class);
        erase.setAccessible(true);
        var two=new BitSet();two.set(0,2);
        check(!yard.getBlockState(tel).isAir(),"anchor cell missing");
        check(Boolean.FALSE.equals(erase.invoke(null,yard,split,BlockPos.ZERO,two))&&!yard.getBlockState(tel).isAir(),"partial erase");
        check(CampaignFarShells.prepare(level,uid,bp,unit.shipId,cold)<0,"prepare must defer");
        check(Boolean.FALSE.equals(bind.invoke(null,level,unit,cold.asLong())),"bind must defer");
        check(unit.shipId==original&&!unit.live()&&ShellDamage.get(level).read(uid,model.hash).equals(before),"cold changed ship/ledger");
        check(yard.getChunkSource().getChunkNow(cold.getX()>>4,cold.getZ()>>4)==null,"force load");
        note("COLD_OK ship="+original+" no partial write, cold chunk still absent");
        var bits=CampaignFarShells.prepare(level,uid,bp,unit.shipId,tel);
        check(bits>=0&&Boolean.TRUE.equals(bind.invoke(null,level,unit,anchorId)),"retry not committed");
        unit.representation="LIVE";
        unit.gvTel=anchorId;
        unit=CampaignUnit.load(unit.save());
        var resume=CampaignFarShells.class.getDeclaredMethod("resume",ServerLevel.class,CampaignUnit.class,long.class);
        resume.setAccessible(true);
        var repaired=tel.offset(model.position(before.nextSetBit(0)).subtract(bp.tel));
        yard.setBlock(repaired,Blocks.GREEN_TERRACOTTA.defaultBlockState(),2);
        check(Boolean.TRUE.equals(resume.invoke(null,level,unit,anchorId))&&unit.shipId==original&&unit.live(),"reload");
        check(yard.getBlockState(repaired).isAir(),"hole healed across reload");
        note("RELOAD_OK ship="+original+" cell="+repaired+" hp="+unit.hp);
        int holes=0;
        for(int k=0;k<model.xyz.length;k++){
            var p=tel.offset(model.position(k).subtract(bp.tel));
            var absent=yard.getBlockState(p).isAir();
            if(absent)holes++;
            check(absent==before.get(k),"spawn diff "+p+" i="+k+" absent="+absent);
        }
        check((bits&2)!=0,"track not disabled");
        int at=model.xyz.length-1;
        while(at>=0&&(before.get(at)||model.position(at).equals(bp.tel)||model.position(at).equals(bp.core)))at--;
        check(at>=0,"missing extra cell");
        var extra=tel.offset(model.position(at).subtract(bp.tel));
        yard.setBlock(extra,Blocks.AIR.defaultBlockState(),2);
        note("RESTORED holes="+holes+" flags="+bits+" one more removed="+extra);
    }
    static void demote(ServerLevel level)throws Exception{
        var capture=CampaignFarShells.class.getDeclaredMethod("capture",ServerLevel.class,CampaignUnit.class,long.class);
        capture.setAccessible(true);check(Boolean.TRUE.equals(capture.invoke(null,level,unit,anchorId)),"capture");
        var back=ShellDamage.get(level).read(uid,model.hash);
        var newLoss=(BitSet)back.clone();newLoss.andNot(before);
        check(newLoss.cardinality()==1&&back.cardinality()==before.cardinality()+1,"capture mismatch "+back);
        VS2ShipOps.deleteShip(level,nearHull);
        unit.shipId=0;unit.representation="VIRTUAL";
        note("DEMOTE preserved="+before+" returned="+back);
        closed=true;
    }
    static net.minecraft.world.entity.Entity dynamic;
    static net.minecraft.world.entity.Entity mounted,cart;
    @SubscribeEvent public static void leave(net.minecraftforge.event.entity.EntityLeaveLevelEvent ev){
        var entity=ev.getEntity();
        if(enabled && (entity==dynamic || entity==mounted || entity==cart)){
            note("LEAVE "+entity.getId()+" age="+age+" reason="+entity.getRemovalReason()+" stack="+
                 Arrays.toString(Arrays.copyOfRange(Thread.currentThread().getStackTrace(),8,21)));
        }
    }
    static long id,sid;
    static synchronized void note(String text){
        try{PoolJob.note(text+"\n");}catch(Exception ex){throw new RuntimeException(ex);}
    }
    static void broken(Throwable ex){
        if(!fail){ex.printStackTrace();note("FAIL "+ex);fail=true;}
    }
    static void check(boolean ok,String s){if(!ok)throw new IllegalStateException(s);}
    static void assemble(ServerLevel l){
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        for(int x=-9;x<=9;x++)for(int y=0;y<5;y++)for(int z=-3;z<=3;z++){
            if(y>=3&&Math.abs(x)>4&&!(z==0&&y==3&&x>0))continue;
            cells.put(new BlockPos(x,y,z),(y==0?Blocks.BLACK_CONCRETE:y>2?Blocks.RED_CONCRETE:
                x%4==0?Blocks.YELLOW_CONCRETE:Blocks.ORANGE_CONCRETE).defaultBlockState());
        }
        var left=new BlockPos(-31,deck,-27);
        List<BlockPos> positions=new ArrayList<>();
        for(var e:cells.entrySet()){
            BlockPos p=left.offset(e.getKey());l.setBlock(p,e.getValue(),2);positions.add(p);
        }
        ship=VS2ShipOps.createShipWithBlocks(l,left,positions);
        check(ship!=null,"VS assembly");sid=VsPhysics.shipId(ship);VsPhysics.setStatic(ship,true);
        var right=new BlockPos(31,deck,-27);positions.clear();
        for(var e:cells.entrySet()){
            BlockPos p=right.offset(e.getKey());l.setBlock(p,e.getValue(),2);positions.add(p);
        }
        LoyalWingmanContraption c=new LoyalWingmanContraption();
        check(c.fillFromWorld(l,right,positions,List.of()),"contraption");
        var carriage=new LoyalWingmanContraption();
        check(carriage.fillFromWorld(l,right,positions,List.of()),"second contraption");
        for(BlockPos p:positions)l.setBlock(p,Blocks.AIR.defaultBlockState(),2);
        dynamic=LoyalWingmanEntity.create(l,c,Direction.SOUTH);
        dynamic.setPos(31.5,deck+13,-26.5);dynamic.setNoGravity(true);
        check(l.addFreshEntity(dynamic),"entity");
        if(labels==lowShots) {
            var rail=right.below();
            l.setBlock(rail.below(),Blocks.STONE.defaultBlockState(),3);
            l.setBlock(rail,Blocks.RAIL.defaultBlockState(),3);
        }
        cart=new net.minecraft.world.entity.vehicle.Minecart(l,31.5,deck-1,-26.5);
        cart.setNoGravity(true);
        check(l.addFreshEntity(cart),"cart");
        mounted=com.simibubi.create.content.contraptions.OrientedContraptionEntity.create(l,carriage,Direction.SOUTH);
        mounted.setPos(31.5,deck,-26.5);
        check(l.addFreshEntity(mounted)&&mounted.startRiding(cart,true),"mount");
        note("parked Create="+mounted.getId()+" cart="+cart.getId());
        if(labels==lowShots){note("built VS="+sid+" dynamic="+dynamic.getId()+" size="+cells.size());return;}
        bp=GroundTankSpawner.blueprint(l,"t72");
        check(bp!=null,"t72 template");
        var states=new HashMap<BlockPos,BlockState>();
        for(int i=0;i<bp.positions.size();i++)if(!bp.states.get(i).isAir())states.put(bp.positions.get(i),bp.states.get(i));
        model=ShellShape.of(states,bp.core,bp.mount);
        unit=new CampaignUnit(UUID.randomUUID(),uid,0,1,CampaignKind.T72,tank);
        FarUnits.define(l,"pool",cells);
        note("built VS="+sid+" dynamic="+dynamic.getId()+" size="+cells.size());
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
        if(!enabled||fail||e.phase!=TickEvent.Phase.END)return;
        try{
            var level=e.getServer().overworld();
            if(level.players().size()!=1)return;
            var p=level.players().get(0);
            ++age;
            if(age==1){
                p.setGameMode(GameType.SPECTATOR);p.teleportTo(level,.5,deck+1,.5,180,0);
                level.setDayTime(6000);level.setWeatherParameters(10000,0,false,false);
                // Only the isolated test fixture holds the pad, not radaraddon.
                for(int x=-3;x<=2;x++)for(int z=-2;z<=-1;z++)level.setChunkForced(x,z,true);
            }
            if(age<70)return;
            if(age==70)assemble(level);
            if(dynamic!=null&&dynamic.isAlive()){
                // This isolated geometry test has neither a battery nor a parent carrier. Keep the
                // wingman in the launch grace period, separately from the stock Create minecart.
                var flight=(LoyalWingmanEntity)dynamic;
                flight.launchTicks=40;flight.lostLinkTicks=0;
                dynamic.setDeltaMovement(Vec3.ZERO);dynamic.setPos(31.5,deck+13,-26.5);
            }
            if(cart!=null&&cart.isAlive()){cart.setDeltaMovement(Vec3.ZERO);cart.setPos(31.5,deck-1,-26.5);}
            if(age==75||age==100||age==132)note("CREATE tick="+age+" present="+dynamic.isAlive()+" reason="+dynamic.getRemovalReason());
            if(labels==lowShots){
                if(age<135||ack==wanted||wanted>=labels.length)return;
                int i=wanted;
                int dist=switch(i){case 1->2400;case 3->2499;case 4->2501;case 5->25;case 6->12;default->1600;};
                // Keep the level shots. The 4x control looks down onto the pad from ~96 m above it.
                if(i==2)p.teleportTo(level,.5,deck+97,anchor.z+1597,180,3.44f);
                else p.teleportTo(level,i>=5?31.5:.5,i>=5?deck+5:deck+1,anchor.z+dist,180,0);
                note("stage="+i+" d="+dist+" deck="+deck+" dynamic="+dynamic.isAlive());
                ack=i;
                return;
            }
            if(age%10==0)id=FarUnits.update(level,123,"pool",anchor,0,Vec3.ZERO,false);
            if(age%10==0&&unit.shipId==0)ShellServer.publish(level,uid,"T72",1,model,tank,new Quaternionf(),Vec3.ZERO);
            if(age<135||ack==wanted||wanted>=labels.length)return;
            int i=wanted;
            if(i==2){
                if(nearAge==0){p.teleportTo(level,.5,225,anchor.z+150,180,0);nearAge=age;return;}
                if(age-nearAge<30)return;
                if(nearHull==null){promote(level);return;}
                if(++closeAttempts<20)return;
                try{restore(level);}catch(Throwable ex){note("ROUNDTRIP_FAIL "+ex);ex.printStackTrace();}
            }
            if(i==3&&!closed){
                try{demote(level);}catch(Throwable ex){note("ROUNDTRIP_FAIL "+ex);ex.printStackTrace();}
            }
            if(i==1){
                int track=-1;
                byte[] parts=(byte[])field(model,"role");
                for(int k=0;k<parts.length;k++)if(parts[k]==2){track=k;break;}
                check(track>=0,"no drive cells in t72");
                var cell=tank.add(Vec3.atCenterOf(model.position(track)).subtract(model.centre()));
                var ca=cell.add(0,0,1600);
                check(FarTargets.pick(level,ca,cell)==uid,"tank OBB");
                check(com.yourname.radaraddon.VirtualTargetRegistry.get(level,uid).isPresent(),"registry");
                var shot=UUID.randomUUID();
                double hp=unit.hp;
                unit.vel=new Vec3(.1,0,0);
                CampaignCollision.commit(level,shot,unit,6,null,cell);
                CampaignCollision.commit(level,shot,unit,6,null,cell);
                check(unit.hp==hp-6 && unit.vel.lengthSqr()==0,"duplicate hit or vehicle still moving hp="+unit.hp);
                before=ShellDamage.get(level).read(uid,model.hash);
                int flags=model.flags(before);
                check((flags&2)!=0&&!before.isEmpty(),"track "+flags);
                note("HIT T72 flags="+flags+" lost="+before+" hp="+hp+"->"+unit.hp+" track="+model.position(track)+" velocity="+unit.vel);
                var a=anchor.add(4,0,90);var b=anchor.add(4,0,-30);
                check(FarTargets.pick(level,a,b)==id,"OBB");
                check(FarTargets.hit(level,a,b,12),"hit");
                note("hit id="+id+" closest="+FarTargets.position(level,id));
            }
            if(i==4){
                for(int x=-6;x<=6;x++)for(int y=219;y<=231;y++)level.setBlock(new BlockPos(x,y,1),Blocks.STONE.defaultBlockState(),2);
            }
            if(i==7){
                // Wall on the same sight line only after the control frame. Undisturbed flank pixels serve as controls.
                for(int y=224;y<=229;y++)level.setBlock(new BlockPos(0,y,1539),Blocks.STONE.defaultBlockState(),2);
            }
            double dist=switch(i){case 2->150;case 3->400;case 4->61;case 5->2400;case 8,10->25;case 9->2560;default->1600;};
            p.teleportTo(level,i==8?-30.5:i==10?31.5:.5,i==10?229:225,anchor.z+dist,180,0);
            note("stage="+i+" d="+dist+" server bodies="+FarTargets.all(level).size()+" vs="+VsPhysics.worldPos(ship)+" dynamic="+dynamic.isAlive());
            ack=i;
        }catch(Throwable x){broken(x);}
    }
    @SubscribeEvent public static void fov(ViewportEvent.ComputeFov e){
        if(enabled&&labels==lowShots){e.setFOV(ack==2?17.5:ack==5?75:ack==6?96:8.75);return;}
        if(enabled)e.setFOV(ack==2?34:ack==4||ack==8||ack==10?75:ack==3||ack==6||ack==7?17.5:8.75);
    }
    @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        try{
            if(!enabled){
                if(!PoolJob.poll(mc))return;
                labels=PoolJob.task.startsWith("shelllow")?lowShots:mainShots;
                deck=labels==lowShots?128:224;
                fail=false;age=frames=wanted=0;ack=last=-1;
                mc.options.hideGui=true;
                note("BEGIN "+PoolJob.task);enabled=true;return;
            }
            if((fail||wanted>=labels.length)&&pending.get()==0){
                enabled=false;note(fail?"REVIEW_REQUIRED":"CAPTURE_OK");PoolJob.finish(!fail);
            }
        }catch(Throwable x){broken(x);}
    }
    static Object field(Object obj,String name)throws Exception{
        var t=obj instanceof Class<?> c?c:obj.getClass();
        var f=t.getDeclaredField(name);f.setAccessible(true);return f.get(obj);
    }
    @SubscribeEvent public static void render(TickEvent.RenderTickEvent e){
        if(!enabled||fail||e.phase!=TickEvent.Phase.END||ack<0||ack!=wanted)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return;
        if(last!=ack){frames=0;last=ack;}
        ++frames;
        boolean handoff=ack==10||labels==lowShots&&ack>=5;
        if(frames<(ack==0?19:ack==8||handoff?36:12)&&(!handoff||frames%6!=0))return;
        try{
            String name=labels[ack];
            var cam=mc.gameRenderer.getMainCamera();
            var active=(Map<?,?>)field(com.yourname.radaraddon.farshell.client.ShellClient.class,"active");
            var drawn=(Set<?>)field(com.yourname.radaraddon.farshell.client.ShellClient.class,"queued");
            if(handoff){
                var passenger=mc.level.getEntity(mounted.getId());
                var vehicle=mc.level.getEntity(cart.getId());
                var ace=passenger instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity a?a:null;
                note("NATIVE queuedWing="+drawn.contains(dynamic.getId())+" queuedMount="+drawn.contains(mounted.getId())
                    +" localWing="+(mc.level.getEntity(dynamic.getId())!=null)+" localMount="+(passenger!=null)
                    +" stage="+name+" frames="+frames+" cart="+(vehicle==null?null:vehicle.position())
                    +" passenger="+(passenger==null?null:passenger.position())+" aboard="+(passenger!=null&&passenger.isPassenger())
                    +" init="+(ace!=null&&ace.isReadyForRender())+" alive="+(ace!=null&&ace.isAliveOrStale())
                    +" payload="+(ace!=null&&ace.getContraption()!=null)+" age="+(passenger==null?-1:passenger.tickCount)
                    +" vehicleBox="+(passenger==null?null:passenger.getBoundingBoxForCulling()));
                if(frames<36)return;
            }
            StringBuilder sb=new StringBuilder("PHOTO "+name+" eye="+cam.getPosition()+" gl="+org.lwjgl.opengl.GL11.glGetError()+" count="+active.size());
            for(var v:active.values()){
                sb.append(" [").append(field(v,"kind")).append(" id=").append(field(v,"id")).append(" gpu=").append(field(field(v,"model"),"gpu")!=null)
                    .append(" lost=").append(((BitSet)field(v,"lost")).cardinality()).append(" section=").append(field(v,"compiled"))
                    .append(" own=").append(field(v,"own")!=null).append(" pose=").append(((FarProxyPosePacket)field(v,"latest")).point()).append("]");
            }
            note(sb.toString());
            pending.incrementAndGet();
            Screenshot.grab(game.toFile(),PoolJob.task+"-"+name+".png",mc.getMainRenderTarget(),msg->{
                try{PoolJob.save(name);note("SAVED "+name);}catch(Throwable x){broken(x);}finally{pending.decrementAndGet();}
            });
            wanted++;
        }catch(Throwable x){broken(x);}
    }
}
