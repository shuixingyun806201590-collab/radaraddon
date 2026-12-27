package field92probe;

import com.google.gson.*;
import com.yourname.radaraddon.worldgen.continent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.io.*;
import java.nio.file.*;

/** Single-use, isolated field. Authoritative action data is flushed before the cut can be released. */
final class Stage {
    static int X,Y,Z;
    static volatile boolean ready;
    private static int siteAt, castAt, ok;
    private static final JsonObject metrics=new JsonObject();
    private static final List<String> actions=new ArrayList<>(),moves=new ArrayList<>();
    private static final Random rng=new Random(3135795);
    private static int attempts,examined,best=9999,bx,bz,by;
    static BlockPos at(int x,int z,int y){return new BlockPos(X+x,y,Z+z);}
    static void put(ServerLevel l, BlockPos p, Block b){if(l.hasChunkAt(p))l.setBlock(p,b.defaultBlockState(),2);}
    static synchronized void metric(String key,double value){metrics.addProperty(key,value);}
    static JsonArray xyz(Vec3 p){var v=new JsonArray();v.add(p.x);v.add(p.y);v.add(p.z);return v;}
    static synchronized void event(int rec,String type,String model,long shipId,String projectileId,Vec3 pos,Vec3 vel,String proof){
        if(rec<0||rec>Board.LENGTH||Board.mode>2)return;
        if(actions.size()>=24000)throw new IllegalStateException("action budget");
        JsonObject j=new JsonObject();j.addProperty("t",rec);j.addProperty("type",type);
        j.addProperty("model",model);j.addProperty("launcher","ship_"+shipId);j.addProperty("projectileId",projectileId);
        j.add("pos",xyz(pos));j.add("vel",xyz(vel));j.addProperty("proof",proof);actions.add(j.toString());
    }
    static synchronized void soldier(int rec,String squad,Entity e){
        if(rec<0 || rec>Board.LENGTH || Board.mode>2)return;
        if(moves.size()>=18000)throw new IllegalStateException("squad budget");
        moves.add(rec+" "+squad+" "+e.getUUID()+" "+e.getX()+" "+e.getY()+" "+e.getZ());
    }
    static synchronized void finish()throws IOException{
        FrontPose.flush(Board.root);
        Files.write(Board.root.resolve("action.jsonl"),actions);
        Files.write(Board.root.resolve("squads.txt"),moves);
        Files.writeString(Board.root.resolve("metrics.json"),metrics.toString());
    }

    static boolean locate(ServerLevel world,int t){
        var guide=Objects.requireNonNull(ContinentTerrain.guide(),"continent generation required");
        var source=world.getChunkSource();
        var gen=source.getGenerator();
        var sampler=source.randomState();
        for(int k=0;k<70 && attempts<25000;++k){
            attempts++;
            int x=(int)(guide.x0+rng.nextDouble()*guide.cell*guide.nx);
            int z=(int)(guide.z0+rng.nextDouble()*guide.cell*guide.nz);
            x=(x>>4)*16+8;z=(z>>4)*16+8;
            if(guide.coast(x,z)<600||guide.erosion(x,z)<.23||guide.erosion(x,z)>.405)continue;
            if(guide.nearWater(x,z))continue;
            int plain=0,woods=0;
            for(int dx=-80;dx<=80;dx+=80)for(int dz=-80;dz<=80;dz+=80){
                var biome=gen.getBiomeSource().getNoiseBiome((x+dx)>>2,18,(z+dz)>>2,sampler.sampler());
                if(biome.is(Biomes.PLAINS)||biome.is(Biomes.SUNFLOWER_PLAINS)||biome.is(Biomes.MEADOW))plain++;
                if(biome.is(Biomes.FOREST)||biome.is(Biomes.BIRCH_FOREST))woods++;
            }
            if(plain<6)continue;
            int low=500,hi=-500;int[] values=new int[25];int n=0;
            for(int dx=-80;dx<=80;dx+=40)for(int dz=-80;dz<=80;dz+=40){
                int y=gen.getBaseHeight(x+dx,z+dz,Heightmap.Types.OCEAN_FLOOR_WG,world,sampler);
                low=Math.min(low,y);hi=Math.max(hi,y);values[n++]=y;
            }
            examined++;
            int score=(hi-low)*4+(9-plain)+Math.max(0,66-low)*20;
            if(low>=64 && hi<123 && score<best){
                best=score;bx=x;bz=z;Arrays.sort(values);by=values[12];
                metric("coast",guide.coast(x,z));metric("plainsOf9",plain);metric("minGround",low);metric("maxGround",hi);
            }
            if(best<21||examined>=28&&best<45||examined>60&&best<70)break;
            return false;
        }
        if(attempts<25000 && !(best<21||examined>=28&&best<45||examined>60&&best<70))return false;
        if(best>=76)throw new IllegalStateException("plains search "+attempts+" sites "+examined+" score "+best);
        X=bx;Y=by;Z=bz;siteAt=t;
        Board.note("TERR2 inland plains "+X+" "+Y+" "+Z+" candidates "+examined+" "+metrics);
        var player=world.getServer().getPlayerList().getPlayers().get(0);
        player.teleportTo(world,X+.5,Y+19,Z+4.5,178,85);
        String s="forceload add "+(X-101)+" "+(Z-112)+" "+(X+100)+" "+(Z+99);
        var srv=world.getServer();
        srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack().withSuppressedOutput(),s);
        return true;
    }

    static void tick(MinecraftServer srv,int t,int rec){
        if(!Board.enabled)return;
        var l=srv.overworld();
        if(t==1) {
            var p=srv.getPlayerList().getPlayers().get(0);
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
            for(String s:List.of("gamerule doMobSpawning false","gamerule doDaylightCycle false",
                    "gamerule doWeatherCycle false","gamerule doFireTick false","gamerule randomTickSpeed 0",
                    "time set 12220","weather clear 3600","effect give @a invisibility 2400 0 true"))
                srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack().withSuppressedOutput(),s);
        }
        if(siteAt==0){locate(l,t);return;}
        if(castAt==0){
            if(Front.terrain(l,t-siteAt)){
                // The new, disposable film world is the only world in which this driver runs.
                // Keep passive spawns out of the line of fire (and out of the 24-neighbour recording budget).
                var field=new net.minecraft.world.phys.AABB(X-125,Y-18,Z-125,X+125,Y+26,Z+125);
                var wildlife=l.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,field);
                for(Entity animal:wildlife)animal.discard();
                Board.note("wildlife cleared inside temporary field "+wildlife.size());
                castAt=t;int lo=999,hi=-999;
                for(int z=-76;z<=76;z+=2)for(int x:new int[]{-35,-25,-15}){
                    int h=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,X+x,Z+z);
                    lo=Math.min(h,lo);hi=Math.max(h,hi);
                }
                metric("roadRelief",hi-lo);metric("clearanceSpan",152);
                Board.note("runway actual 152m min "+lo+" max "+hi);
            }
            return;
        }
        int age=t-castAt;
        Front.tick(srv,age,rec);Tanks.tick(srv,age,rec);Walker.tick(srv,age,rec);
        Airplane.tick(srv,age,rec);
        if(!ready && Front.ready() && Tanks.ready() && Walker.ready() && Airplane.ready() && ++ok>12)ready=true;
        if(rec==314)l.playSound(null,at(15,-3,Y+18),net.minecraft.sounds.SoundEvents.ELYTRA_FLYING,net.minecraft.sounds.SoundSource.AMBIENT,4,.6f);
    }
}
