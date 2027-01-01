package com.yourname.radaraddon.ai;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.N1000BatterySensor;
import com.yourname.radaraddon.ai.tac.GaSupport;
import com.yourname.radaraddon.ai.tac.HeliDriver;
import com.yourname.radaraddon.ai.tac.SupportDrivers;
import com.yourname.radaraddon.ai.tac.TacDriver;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.FriendGroup;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.radionet.AirSupportSpawn;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class AiSpawnCommands {
    private static final List<Request> UNITS=new ArrayList<>();
    private AiSpawnCommands(){}

    public static LiteralArgumentBuilder<CommandSourceStack> node(){
        var root=Commands.literal("spawn").requires(s->s.hasPermission(2));
        for(boolean ally:new boolean[]{true,false}){
            var side=Commands.literal(ally?"friendly":"hostile");
            for(String model:List.of("infantry","truck","ifv8","n54","n90m","z90m","n1000","s50","heli_gun","heli_aa","jet")){
                side.then(Commands.literal(model).executes(c->spawn(c.getSource().getPlayerOrException(),ally,model,1))
                        .then(Commands.argument("count",IntegerArgumentType.integer(1,5)).executes(c->
                                spawn(c.getSource().getPlayerOrException(),ally,model,IntegerArgumentType.getInteger(c,"count")))));
            }
            root.then(side);
        }
        return root.then(Commands.literal("clear").executes(c->clear(c.getSource().getPlayerOrException(),256))
                .then(Commands.argument("radius",IntegerArgumentType.integer(1)).executes(c->
                        clear(c.getSource().getPlayerOrException(),IntegerArgumentType.getInteger(c,"radius")))));
    }

    private static int spawn(ServerPlayer p,boolean ally,String model,int count){
        var l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD || !p.isAlive()){
            p.sendSystemMessage(Component.literal("请在主世界执行"));return 0;
        }
        String team=ally?TaovFactionBridge.teamKey(p):"gv_ground";
        if(team==null || team.isBlank())team=p.getUUID().toString();
        float yaw=Math.round(p.getYRot()/90f)*90;
        Vec3 forward=Vec3.directionFromRotation(0,yaw);
        String key=CampaignCitySiege.airTemplate(model);
        boolean giant="n1000".equals(model);
        int gap=key!=null ? 48 : "s50".equals(model) ? 64 : giant ? (ally ? 40 : 64) : 20;
        int n=0;
        for(int i=0;i<count;i++){
            if(model.equals("infantry")){
                if(ally?FriendGroup.exercise(p,i):SiegeInfantry.exercise(p,i))n++;
                continue;
            }
            double side=((i+1)/2)*(i%2==0?-1:1)*gap;
            Vec3 at=p.position().add(forward.scale(gap)).add(-forward.z*side,0,forward.x*side);
            BlockPos b=BlockPos.containing(at);
            if(!l.hasChunkAt(b) || !l.getWorldBorder().isWithinBounds(b))continue;
            double y=key==null?l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,b.getX(),b.getZ())
                    :p.getY()+(model.equals("jet")?120:45);
            if(y>=l.getMaxBuildHeight()-8 || y<=l.getMinBuildHeight())continue;
            // Face each hostile hull back toward the caller, including the outer slots of a group.
            float heading=giant && !ally ? (float)Math.toDegrees(Math.atan2(at.x-p.getX(),p.getZ()-at.z)) : yaw;
            UNITS.add(new Request(p,ally,team,model,key,new Vec3(b.getX()+.5,y,b.getZ()+.5),heading));
            n++;
        }
        p.sendSystemMessage(Component.literal((model.equals("infantry")?"测试班已部署 ":"已排入装配 ")+n+"/"+count));
        if(giant && n>0)p.sendSystemMessage(Component.literal(N1000BatterySensor.spawnHint()));
        return n;
    }

    private static int clear(ServerPlayer p,int radius){
        var l=p.serverLevel();
        int removed=0;
        for(var e:l.getAllEntities()){
            if(e instanceof net.minecraft.world.entity.Mob && e.getPersistentData().getBoolean("ExerciseUnit") && e.distanceToSqr(p)<=radius*(double)radius){
                e.discard();removed++;
            }
        }
        for(var r:UNITS){
            if(r.level!=l || r.cancel)continue;
            var ship=r.id>0?VsPhysics.shipById(l,r.id):null;
            var at=ship==null?r.at:VsPhysics.worldPos(ship);
            if(at!=null && at.distanceToSqr(p.position())<=radius*(double)radius){r.cancel=true;removed++;}
        }
        p.sendSystemMessage(Component.literal("撤回测试单位 "+removed));
        return removed;
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event){UNITS.clear();}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END || UNITS.isEmpty())return;
        long tick=event.getServer().overworld().getGameTime();
        boolean available=tick%5==0;
        for(var it=UNITS.iterator();it.hasNext();){
            var r=it.next();
            if(r.id==0 && r.build==null && !r.cancel){
                if(!available || tick<r.next)continue;
                available=false;
            }
            if(r.step(tick))it.remove();
        }
    }

    private static final class Request {
        final ServerLevel level;
        final UUID owner;
        final String team,model,key;
        final boolean ally;
        final Vec3 at;
        final float yaw;
        final int driver;
        GroundTankBuild build;
        long id,expires,next;
        Object identity;
        boolean cancel,ready;
        Request(ServerPlayer p,boolean ally,String team,String model,String key,Vec3 at,float yaw){
            level=p.serverLevel();owner=p.getUUID();this.ally=ally;this.team=team;
            this.model=model;this.key=key;this.at=at;this.yaw=yaw;
            driver=model.equals("jet")?GaSupport.TAC:GaSupport.HELI;
            expires=level.getGameTime()+600;
        }
        boolean fail(String message){
            var p=level.getServer().getPlayerList().getPlayer(owner);
            if(p!=null)p.sendSystemMessage(Component.literal(model+" · "+message));
            return true;
        }
        boolean step(long tick){
            if(id==0 && build==null){
                if(cancel)return true;
                if(tick>expires || !level.hasChunkAt(BlockPos.containing(at)))return fail("装配超时或场地已卸载");
                if(key==null){
                    build=ally?GroundTankSpawner.ally(level,at,team,model,yaw):GroundTankSpawner.request(level,model,at,yaw);
                    next=tick+20;
                    return false;
                }
                long[] out=new long[1];
                if(AirSupportSpawn.exercise(level,key,at,team,ally,out)!=null)return fail("空域受阻或蓝图未就绪");
                id=out[0];
                if(ally)SupportDrivers.reserve(driver,id);
                expires=tick+160;
            }
            if(id==0){
                if(!GroundTankSpawner.done(build))return false;
                if(!GroundTankSpawner.ok(build))return fail("装配失败");
                id=GroundTankSpawner.shipId(build);
                expires=tick+100;
            }
            if(ready && !cancel && tick%10!=0)return false;
            Object hull=VsPhysics.shipById(level,id);
            if(hull==null || TaovAiBridge.availableNow().contains(id)){
                if(!ready && tick<expires)return false;
                detach();return true;
            }
            Object current=AirSupportSpawn.identity(hull);
            if(identity==null)identity=current;
            if(identity==null || current!=identity){
                if(identity==null && tick<expires)return false;
                return true;
            }
            if(!ready && tick>expires){
                fail("接管失败，撤回本次装配");
                cancel=true;
            }
            if(cancel){
                if(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(level,hull))return false;
                detach();
                if(build!=null && build.ownsStalker())build.cancelStalker();
                else TaovAiBridge.purge(level,id);
                return true;
            }
            if(ready)return false;
            IffRegistry.setTransient(level,id,ally?9001:9002);
            if(key==null){
                ready=build.ownsStalker() || FriendlyArmor.exercise(build,ally?owner:null,team);
            }else if(ally){
                ready=SupportDrivers.support(level,driver,id,key.substring(key.indexOf(':')+1),at)==null;
            }else{
                ready=(driver==GaSupport.TAC?TacDriver.start(level,id):HeliDriver.start(level,id))==null;
            }
            return false;
        }
        void detach(){
            if(key==null)FriendlyArmor.forgetExercise(id);
            else if(ally)SupportDrivers.end(level,driver,id,"撤回测试单位");
            else if(driver==GaSupport.TAC)TacDriver.stop(level,id);
            else HeliDriver.stop(level,id);
            IffRegistry.setTransient(level,id,0);
        }
    }
}
