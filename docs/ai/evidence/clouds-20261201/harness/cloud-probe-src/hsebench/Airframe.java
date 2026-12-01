package hsebench;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.client.MunitionDisplay;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;


public final class Airframe {
    static volatile double targetMps;
    static boolean holding;
    static int age, speed=210;
    static Object ship;
    static long shipId;
    static BlockPos start,yard,seat;
    static Entity vehicle;
    static net.minecraft.world.phys.AABB localHull;
    private static final Set<Long> freshRegions=new HashSet<>();
    static void create(ServerLevel level,ServerPlayer player){assemble(level,player);}
    static void seat(ServerLevel level,ServerPlayer player){mount(level,player);}
    static boolean steerPlane(ServerLevel level){return steer(level);}
    static void drive(double speed){
        Vec3 at=center();double north=start.m_123343_()-at.f_82481_;
        pilotHeight=Boolean.getBoolean("cloud.photos")?(north<1100?180:north<2500?330:north<4300?420:north<5500?700:330):330;
        targetMps=speed;pilotFlying=true;require(VsPhysics.cruise(ship,0,-speed),"VS cruise force");}
    static boolean freshAt(BlockPos pos){return fresh(pos);}
    static Vec3 center(){return VsPhysics.pointToWorld(ship,VsPhysics.centerOfMassInShip(ship),false);}
    static void require(boolean valid,String message){if(!valid)throw new IllegalStateException(message);}
    static void log(String format,Object...args){System.out.printf(Locale.ROOT,"[Transition] "+format+"%n",args);}
    private static volatile long pilotShip=-1;
    private static volatile double pilotHeight, pilotX;
    private static volatile boolean pilotFlying;
    private static double externalY, lastVy, lastAy, filteredVy, liftIntegral;
    private static long pilotSteps;
    public static void levelPilot(org.valkyrienskies.core.api.ships.PhysShip phys) {
        if(phys.getId()!=pilotShip || !(phys instanceof org.valkyrienskies.core.impl.game.ships.PhysShipImpl impl) || phys.isStatic())return;
        var pv=impl.getPoseVel();var v=pv.getVel();var omega=pv.getOmega();
        var pos=pv.getPos();var rot=pv.getRot();
        double targetX=Math.max(-40,Math.min(40,(pilotX-pos.x())*1.3));
        double targetY=Math.max(-80,Math.min(80,(pilotHeight-pos.y())*1.2));
        double targetZ=pilotFlying ? -targetMps : 0.0;
        double m=impl.getInertia().getShipMass();
        var force=new org.joml.Vector3d(targetX-v.x(),targetY-v.y(),targetZ-v.z()).mul(18.0);
        if(force.length()>700)force.normalize(700);
        filteredVy+=(v.y()-filteredVy)*0.05;
        double verticalError=targetY-filteredVy;
        liftIntegral=Math.max(-7500,Math.min(7500,liftIntegral+verticalError*0.32));
        double ay=Math.max(-9500,Math.min(9500,18.0*verticalError+liftIntegral-2.0*(v.y()-filteredVy)));
        externalY=liftIntegral;
        force.y=ay;lastAy=ay;lastVy=v.y();++pilotSteps;
        phys.applyInvariantForce(force.mul(m));
        var mt=impl.getInertia().getMomentOfInertiaTensor();
        double inertia=Math.max(mt.m00(),Math.max(mt.m11(),mt.m22()));
        double side=rot.w()>=0 ? -1.0 : 1.0;
        var torque=new org.joml.Vector3d(rot.x(),rot.y(),rot.z()).mul(34*side).fma(-10.0,omega);
        phys.applyInvariantTorque(torque.mul(inertia));
    }    private static Block block(String id) {
        ResourceLocation key = ResourceLocation.m_135820_(id);
        require(ForgeRegistries.BLOCKS.containsKey(key), "unregistered block " + key);
        return ForgeRegistries.BLOCKS.getValue(key);
    }

    private static long region(int x, int z) {
        return ((long)x << 32) | (z & 0xffffffffL);
    }

    private static java.util.List<String> planeRows(){
        try{return Files.readAllLines(Path.of("noxes.tsv"));}catch(IOException err){throw new UncheckedIOException(err);}
    }
    private static void assemble(ServerLevel level, ServerPlayer player) {
        BlockPos p = player.m_20183_();
        start = new BlockPos(p.m_123341_(), Math.min(232, level.m_151558_() - 8), p.m_123343_());
        Path regions = level.m_7654_().m_129843_(LevelResource.f_78182_).resolve("region");
        // Only the predetermined northbound corridor of the explicit disposable world.
        // Restrict evidence to regions absent before departure, >= 2 regions from start.
        try(var existing=Files.newDirectoryStream(regions,"r.*.*.mca")){
            for(var path:existing){
                var parts=path.getFileName().toString().split("\\.");
                if(parts.length==4)freshRegions.add(region(Integer.parseInt(parts[1]),Integer.parseInt(parts[2])));
            }
        }catch(java.nio.file.NoSuchFileException allowed){}catch(IOException err){throw new UncheckedIOException(err);}
        ArrayList<BlockPos> cells = new ArrayList<>();
        for(String row:planeRows()){
            String[] part=row.split("\\t",-1);
            var at=start.m_7918_(Integer.parseInt(part[0]),Integer.parseInt(part[1]),Integer.parseInt(part[2]));
            var state=block(part[3]).m_49966_();
            if(!part[4].isEmpty())for(String token:part[4].split(",")){
                String[] kv=token.split("=",2);
                var prop=(net.minecraft.world.level.block.state.properties.Property)state.m_60734_().m_49965_().m_61081_(kv[0]);
                state=(net.minecraft.world.level.block.state.BlockState)state.m_61124_(prop,(Comparable)prop.m_6215_(kv[1]).orElseThrow());
            }
            state=state.m_60717_(net.minecraft.world.level.block.Rotation.CLOCKWISE_180);
            level.m_7731_(at,state,18);cells.add(at);
            var tile=level.getExistingBlockEntity(at);
            if(tile!=null&&!part[5].isEmpty())try{
                var n=net.minecraft.nbt.TagParser.m_129359_(part[5]);
                n.m_128405_("x",at.m_123341_());n.m_128405_("y",at.m_123342_());n.m_128405_("z",at.m_123343_());
                tile.m_142466_(n);tile.m_6596_();
            }catch(com.mojang.brigadier.exceptions.CommandSyntaxException ex){throw new IllegalStateException(ex);}
        }
        log("AIRFRAME schematic=default-noxes blocks=%d stockSeat=create:red_seat rack=starboard",cells.size());
        player.m_143403_(GameType.CREATIVE);
        player.m_8999_(level, start.m_123341_() + 2.5, start.m_123342_() + 3, start.m_123343_() + 1.5, 180, 8);
        ship = VS2ShipOps.createShipWithBlocks(level, start.m_7918_(-1,-1,-8), cells);
        require(ship != null, "VS assembly failed");
        shipId = VsPhysics.shipId(ship);
        log("ASSEMBLY ship=%d start=%s absentCorridorRegions=%d", shipId, start, freshRegions.size());
    }

    private static Object cpu, pilot;
    private static java.lang.reflect.Method mute, ideal, throttle, heading,manual;
    private static boolean steer(ServerLevel level){
        try {
            if(cpu==null || pilot==null){
                cpu=level.m_7702_(seat.m_7918_(0,1,5));
                pilot=level.m_7702_(seat.m_7918_(0,1,3));
                if(cpu==null||pilot==null){if(age%40==0)log("CONTROL flight=%s pilot=%s",cpu,pilot);return false;}
                Class<?> c=cpu.getClass(),a=pilot.getClass();
                mute=a.getMethod("setShouldAITick",boolean.class);
                ideal=c.getMethod("setIdealSpeed",double.class); throttle=c.getMethod("setSpeed",double.class);
                heading=c.getMethod("overrideTargetDirection",org.joml.Vector3dc.class);manual=c.getMethod("setManual",boolean.class);
                if(Boolean.getBoolean("matrix.manual")){
                    for(String knob:new String[]{"setGeneralGain","setGainVelocity","setBasicFwdDrag","setW2vExtraDrag"})c.getMethod(knob,double.class).invoke(cpu,0.0);
                }
                log("CONTROL physical flight=%s pilot=%s",c.getName(),a.getName());
            }
            mute.invoke(pilot,false);
            if(Boolean.getBoolean("matrix.manual")){
                manual.invoke(cpu,true);throttle.invoke(cpu,0.0);return true;
            }
            manual.invoke(cpu,false);ideal.invoke(cpu,(double)speed);throttle.invoke(cpu,(double)speed);
            heading.invoke(cpu,new org.joml.Vector3d(0,0,-1));return true;
        }catch(ReflectiveOperationException error){throw new IllegalStateException("stock flight computer controls",error);}
    }
    private static void mount(ServerLevel level, ServerPlayer player) {
        Object loaded = VsPhysics.loadedShipById(level, shipId);
        if (loaded == null) return;
        var bounds = VsPhysics.localBounds(loaded);
        if (bounds == null) return;
        yard = BlockPos.m_274561_(bounds.f_82288_, bounds.f_82289_, bounds.f_82290_);
        yard=yard.m_7918_(1,0,9);
        seat=yard.m_7918_(4,1,-6);
        if (!loaded(level, seat) || level.m_8055_(seat).m_60734_() != block("create:red_seat")) return;
        ship = loaded;
        localHull=bounds;

        if (!holding) {
            pilotHeight=start.m_123342_()+95;pilotX=start.m_123341_();pilotShip=shipId;
            require(VsPhysics.cruise(ship,0,0),"VS physics hold");
            holding=true;
        }
        level.m_8055_(seat).m_60664_(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.m_82512_(seat), Direction.UP, seat, false));
        vehicle = player.m_20202_();
        if (vehicle == null) return;
        require(VsPhysics.shipId(VsPhysics.entityShip(player)) == shipId, "seat entity on wrong ship");
        require(level.m_8055_(yard).m_60734_()==block("radaraddon:far_missile_1rack"),"stock Noxes rack location");
        log("MOUNT ship=%d player=%s vehicle=%s seat=%s", shipId, player.m_20148_(), vehicle.m_20148_(), seat);
    }

    private static boolean fresh(BlockPos at) {
        return !freshRegions.contains(region(at.m_123341_() >> 9, at.m_123343_() >> 9));
    }

    private static boolean loaded(ServerLevel level, BlockPos at) {
        return level.m_7726_().m_7131_(at.m_123341_() >> 4, at.m_123343_() >> 4) != null;
    }

}
