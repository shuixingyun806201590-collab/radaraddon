package field92probe;

import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.bread.block.BreadHmgAccess;
import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.FrontPlatoon;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Only the single-use isolated campaign set. No campaign saves or persistent rosters. */
final class Stage {
    static final int X=5968, Y=68, Z=5676;
    static volatile boolean ready;
    private static int terrain=-21, troopsAt;
    private static GroundTankBuild hull;
    private static long shipId;
    private static final FrontEdge line=new FrontEdge(-1,-2,5920,Z+12,6016,Z+12,-1,61227L,true);
    private static final FrontPlatoon infantry=new FrontPlatoon(false,61227L,new FrontPressure(50),new FrontRoster());
    private static final List<BlockPos> posts=new ArrayList<>();
    private static final Map<Long,Integer> surface=new HashMap<>();
    private static final int[] SX={-17,-13,-9,-5,-1,3,7,11,15,18};
    private static Arrow arrow;
    private static int fired;
    private static final int LEFT=44;
    private static final int S=5;

    static void tick(MinecraftServer srv,int t,int rec) {
        if(!Board.enabled)return;
        var l=srv.overworld();
        if(t==1) {
            var p=srv.getPlayerList().getPlayers().get(0);
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
            p.teleportTo(l,X-2.5,Y+12,Z+4.5,178,85);
            for(String s:List.of("gamerule doMobSpawning false","gamerule doDaylightCycle false",
                    "gamerule doWeatherCycle false","gamerule doFireTick false","gamerule randomTickSpeed 0",
                    "time set 11280","weather clear 3600","effect give @a invisibility 2400 0 true",
                    "forceload add "+(X-95)+" "+(Z-51)+" "+(X+93)+" "+(Z+79)))
                srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack().withSuppressedOutput(),s);
            Board.note("front centre "+X+" "+Y+" "+Z+" sunset S50 left");
        }
        if(t>=50 && t<95)for(int x=(t-50)*4-95;x<(t-49)*4-95;x++)
            for(int z=-50;z<=70;z++) {
                if(!l.hasChunkAt(at(x,z,Y)))continue;
                int y=top(l,x,z);
                if(y<64 || y>86)continue;
                var p=at(x,z,y-1);
                var soil=l.getBlockState(p);
                if(soil.is(Blocks.STONE)||soil.is(Blocks.GRAVEL)||soil.is(Blocks.ANDESITE)
                        ||soil.is(Blocks.GRANITE)||soil.is(Blocks.DIORITE)||soil.is(BlockTags.IRON_ORES)
                        ||soil.is(BlockTags.COAL_ORES)||soil.is(BlockTags.COPPER_ORES)) {
                    Block surface=loam(x,z);
                    put(l,p,surface);
                    double growth=Math.cos(x*.54-z*.26)+Math.sin(z*.37+x*.22);
                    int r=Math.floorMod(x*3833+z*473+x*z*123,97);
                    if(surface==Blocks.GRASS_BLOCK && growth>.65 && r<40 && l.isEmptyBlock(p.above())
                            && (x< -73 || x>-33) && (x<20 || Math.abs(z-S)>20))
                        put(l,p.above(),r==0?Blocks.POPPY:r<9?Blocks.FERN:Blocks.GRASS);
                }
            }
        Tanks.tick(srv,t,rec);
        if(t<88)return;
        if(terrain<=76) {
            for(int n=0;n<6 && terrain<=76;n++){
                for(int z=-31;z<=54;z+=8)if(!l.hasChunkAt(at(terrain,z,Y))) {
                    if(t>420)throw new IllegalStateException("field not loaded "+terrain+" "+z);
                    return;
                }
                for(int z=-31;z<=54;z++)survey(l,terrain,z);
                terrain++;
            }
            return;
        }
        if(hull==null) {
            if(t<167)return;
            Vec3 site=new Vec3(X+LEFT+.5,Y,Z+S+.5);
            if(!GroundS50Site.clear(l,site,0,true)) {
                if(t<300)return;
                throw new IllegalStateException("S50 ground check "+site);
            }
            hull=GroundTankSpawner.request(l,"s50",site.add(0,-1,0),0);
            if(hull==null) {
                if(t>560)throw new IllegalStateException("S50 rejected");
                return;
            }
            Board.note("requested S50 "+site);
            return;
        }
        if(!GroundTankSpawner.done(hull)) {
            if(t>960)throw new IllegalStateException("S50 timeout");
            return;
        }
        if(!GroundTankSpawner.ok(hull))throw new IllegalStateException(GroundTankSpawner.result(hull));
        shipId=GroundTankSpawner.shipId(hull);
        var spider=StalkerCore.bound(shipId);
        if(troopsAt==0) {
            if(spider==null || !spider.ready() || !Tanks.ready()) {
                if(t>1100)throw new IllegalStateException("S50 inactive "+(spider==null?"unbound":spider.status()));
                return;
            }
            spider.testPatrol();
            works(l);
            post(l);
            troopsAt=t;
        }
        if(t%5==0)infantry.update(l.getGameTime(),l.getGameTime(),posts.size());
        if(t-troopsAt>=22)ready=true;
        if(rec>=0 && rec<=935) {
            if(rec%180==15)advance(l,rec);
            if(rec%6==0 && spider!=null)aim(l,spider,rec);
            if(rec==95 || rec==302 || rec==515 || rec==562 || rec==739)launch(l,rec);
            if(arrow!=null && rec>fired+3 && (arrow.isRemoved() || arrow.getDeltaMovement().lengthSqr()<.001 || rec-fired>48)) {
                blast(l,arrow.position());arrow=null;
            }
            if(rec%120==0){
                var ship=VsPhysics.loadedShipById(l,shipId);
                Board.note("action "+rec+" S50 #"+shipId+" "+(ship==null?"missing":VsPhysics.worldPos(ship))+" troops "+infantry.count());
            }
        }
        if(rec>950 && spider!=null && rec%5==0)aim(l,spider,rec/4);
        if(rec>950 && rec%95==12 && Board.shot>0) {
            // Live terrain survives between single-camera passes. Small, distant sparks only.
            int x=(rec/95)%2==0?13:-11;
            var q=at(x,23,top(l,x,23));
            l.sendParticles(ParticleTypes.FLAME,q.getX()+.5,q.getY()+.4,q.getZ()+.5,9,.35,.15,.35,.025);
            l.sendParticles(ParticleTypes.LARGE_SMOKE,q.getX()+.5,q.getY()+.7,q.getZ()+.5,3,.45,.2,.4,.02);
        }
    }
    static Block loam(int x,int z) {
        double soil=Math.sin(x*.16+z*.37)+Math.sin(z*.12-x*.28)+.72*Math.cos(z*.55+x*.48);
        double wake=Math.min(Math.abs(Math.abs(x+57)-8),Math.abs(Math.abs(x+47)-3));
        if(wake<1.1 && z<47 && z> -26)soil-=1.55;
        if(x>-25 && x<21 && Math.abs(Math.abs(z-13)-18)<5)soil-=1.1;
        int grit=Math.floorMod(x*5489-z*4567+x*z*135,101);
        soil+=grit*.008-.4;
        if(soil< -2.45)return grit>46?Blocks.GRAVEL:Blocks.TUFF;
        if(soil< -1.2)return grit>41?Blocks.COARSE_DIRT:Blocks.DIRT;
        return Blocks.GRASS_BLOCK;
    }
    static BlockPos at(int x,int z,int y){return new BlockPos(X+x,y,Z+z);}
    private static int top(ServerLevel l,int x,int z){
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,X+x,Z+z);
    }
    private static int ground(int x,int z){
        return surface.getOrDefault(BlockPos.asLong(x,0,z),Y);
    }
    private static void put(ServerLevel l,BlockPos p,Block b){
        if(l.hasChunkAt(p))l.setBlock(p,b.defaultBlockState(),2);
    }
    private static void survey(ServerLevel l,int x,int z) {
        int y=top(l,x,z);
        int old=y;
        // Thin only the combat corridor. Retain the wooded ridge, shore and foothill profile.
        if((x<23 && z<=45) || (x>=23 && z>=-21 && z<=32)){
            for(int h=Math.min(y+7,110);h>=Math.max(62,y-15);h--) {
                var p=at(x,z,h);
                var b=l.getBlockState(p);
                if(b.is(BlockTags.LOGS)||b.is(BlockTags.LEAVES)||b.is(Blocks.SNOW)||b.is(Blocks.GRASS)
                    ||b.is(Blocks.TALL_GRASS)||b.is(Blocks.FERN))put(l,p,Blocks.AIR);
            }
            y=top(l,x,z);
        }
        // The original hill rises ~1 in 12. Cut the crest only under the walker's spread feet.
        if(Math.abs(x-LEFT)<=16 && Math.abs(z-S)<=16) {
            int h=Math.min(Y,Math.max(Y-1,y));
            for(int a=y;a<h;a++)put(l,at(x,z,a),Blocks.DIRT);
            for(int a=h;a<Math.min(old+1,105);a++)put(l,at(x,z,a),Blocks.AIR);
            if(h!=y || !l.getFluidState(at(x,z,h-1)).isEmpty())
                put(l,at(x,z,h-1),loam(x,z));
            y=h;
        }
        surface.put(BlockPos.asLong(x,0,z),y);
    }
    private static int axis(int x,int side) {
        return (side<0?-5:31)+(int)Math.round(1.6*Math.sin(x*.23+side));
    }
    private static void works(ServerLevel l) {
        for(int side:new int[]{-1,1})for(int strip=185;strip<=187;strip++)
            for(var piece:FrontPlan.band(line,strip,side,2,0))for(var b:piece.blocks()){
                int dx=b.x()-X;
                if(Math.abs(dx)>20)continue;
                int off=b.z()-FrontPlan.center(line,b.x(),side,0);
                if(off*side>10 || off*side< -8)continue;
                int dz=axis(dx,side)+off;
                String name=b.state().split("\\[",2)[0];
                Block block=BuiltInRegistries.BLOCK.get(new ResourceLocation("minecraft",name));
                put(l,at(dx,dz,ground(dx,dz)-1+b.dy()),block);
            }
        // Parapets and timber firing steps follow the original ground line.
        for(int side:new int[]{-1,1})for(int dx=-20;dx<=20;dx++){
            int dz=axis(dx,side);
            int y=ground(dx,dz);
            put(l,at(dx,dz,y-2),dx%6==0?Blocks.DARK_OAK_PLANKS:Blocks.SPRUCE_PLANKS);
            for(int j=-1;j<3;j++)put(l,at(dx,dz,y+j),Blocks.AIR);
            if(dx%7==0){
                var post=at(dx,dz+side*3,ground(dx,dz+side*3));
                put(l,post.below(),Blocks.SPRUCE_LOG);
                put(l,post,Blocks.SPRUCE_FENCE);
                put(l,post.above(),Blocks.LANTERN);
            }
        }
        for(int i=0;i<10;i++){
            int x=-17+(i*13)%34, z=4+(i*7)%19;
            int depth=i%3==0?2:1;
            for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++)if(a*a+b*b<=4+(i&1)){
                int g=ground(x+a,z+b);
                int hole=a*a+b*b<=1?depth:0;
                for(int k=0;k<hole;k++)put(l,at(x+a,z+b,g-1-k),Blocks.AIR);
                put(l,at(x+a,z+b,g-1-hole),(a+b+i)%3==0?Blocks.TUFF:Blocks.PACKED_MUD);
            }
            if(i==2 || i==8)put(l,at(x,z,ground(x,z)-depth),Blocks.CAMPFIRE);
        }
    }
    private static void post(ServerLevel l) {
        long now=l.getGameTime();
        infantry.update(now,now,24);
        for(int side:new int[]{-1,1})for(int x:SX) {
            int z=axis(x,side), y=ground(x,z);
            // Every second soldier on the upper step. Keep two clear blocks for standing poses.
            BlockPos foot=at(x,z,y-(posts.size()%2));
            placeMan(l,foot,side<0?0:180);
        }
        for(int x:new int[]{-12,-6,1,8}){
            int z=axis(x,-1)-5;
            placeMan(l,at(x,z,ground(x,z)),0);
        }
        Board.note("front positions "+posts);
    }
    private static void placeMan(ServerLevel l,BlockPos p,float yaw){
        put(l,p.below(),Blocks.SPRUCE_PLANKS);put(l,p,Blocks.AIR);put(l,p.above(),Blocks.AIR);
        int slot=posts.size();
        if(!infantry.spawn(l,slot,p,p,yaw,List.of()))throw new IllegalStateException("front failed "+slot);
        posts.add(p);
        net.minecraft.world.entity.Mob soldier=infantry.at(slot);
        soldier.setInvulnerable(true);
        soldier.setPersistenceRequired();
    }
    private static void advance(ServerLevel l,int rec){
        for(int i=0;i<posts.size();i+=3) {
            var s=infantry.at(i);
            if(s==null || !((net.minecraft.world.entity.Entity)s).isAlive())continue;
            BlockPos p=posts.get(i);
            int dx=rec/180%2==0?(i%2==0?2:-2):0;
            int x=p.getX()-X+dx,z=(i<20?axis(x,i<10?-1:1):p.getZ()-Z);
            BlockPos goal=at(x,z,top(l,x,z));
            infantry.movePost(s,goal);
        }
    }
    private static void aim(ServerLevel l,StalkerCore spider,int rec){
        for(int i:new int[]{-5,0,5}) {
            BlockPos mount=spider.position().offset(i==0?-3:7,0,i);
            if(ExistingBlockEntities.get(l,mount) instanceof HeavymachinegunBlockEntity h) {
                h.setAim(17*Math.sin(rec*.032+i),-5+3*Math.cos(rec*.038+i));
                BreadHmgAccess.changed(h);
            }
        }
    }
    private static void launch(ServerLevel l,int rec){
        arrow=new Arrow(l,X-18.5,Y+3.6,Z+.9);
        arrow.shoot(1.05,.78,.67,1.47f,0);
        arrow.setSecondsOnFire(5);
        if(!l.addFreshEntity(arrow))throw new IllegalStateException("no tracer");
        l.playSound(null,arrow.blockPosition(),SoundEvents.ARROW_SHOOT,SoundSource.PLAYERS,1.5f,.82f);
        fired=rec;
        Board.note("launch "+rec+" "+arrow.getUUID()+" "+arrow.position());
    }
    private static void blast(ServerLevel l,Vec3 p){
        Board.note("impact "+p);
        l.sendParticles(ParticleTypes.EXPLOSION,p.x,p.y+.4,p.z,1,0,0,0,0);
        l.sendParticles(ParticleTypes.FLAME,p.x,p.y+.35,p.z,18,.65,.35,.65,.09);
        l.sendParticles(ParticleTypes.LARGE_SMOKE,p.x,p.y+.65,p.z,6,.45,.28,.45,.05);
        l.playSound(null,BlockPos.containing(p),SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,2f,.88f);
    }
}
