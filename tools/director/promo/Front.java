package field92probe;

import static field92probe.Stage.*;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.*;

/** Construction and verification in the isolated film world. Local X,Z, absolute Y. */
final class Front {
    static final int WEST=-75, GAP=-45, EAST=-5, END=77;
    static final int[] LINKS={-65,-51,-3,3,26,40,55,71};
    private static int cursor=-85, phase;
    private static final Map<BlockPos,Integer> routes=new HashMap<>();
    private static Block low, mid, high, stack;
    private static boolean complete;
    private static int sandbags;

    static void tick(MinecraftServer srv,int t,int rec){
        if(!Board.enabled || !complete)return;
        ServerLevel l=srv.overworld();
        FrontCompany.tick(l,t,rec);
        if(rec>=0 && rec%200==0 && Board.shot==0)measure(l);
    }
    static boolean ready(){return complete && FrontCompany.posted;}
    static boolean terrain(ServerLevel l,int t) {
        if(!Board.enabled || t<38)return false;
        if(complete)return true;
        if(phase==0){
            // Never request a chunk while shaping the ground. A bounded strip per tick.
            for(int n=0;n<4 && cursor<=85;n++,cursor++){
                for(int z=-106;z<=92;z+=4)
                    if(!l.hasChunkAt(at(cursor,z,Y))){
                        if(t>650)throw new IllegalStateException("unloaded site "+cursor+","+z);
                        return false;
                    }
                for(int z=-106;z<=92;z++)grade(l,cursor,z);
            }
            if(cursor<=85)return false;
            low=bag(21);mid=bag(22);high=bag(23);stack=bag(24);
            phase++;return false;
        }
        if(phase==1){
            // Break up the far horizon with irregular spruce stands clear of the flight and tank lanes.
            var rnd=new Random(14863);
            for(int i=0;i<34;i++){
                int x=i<21?-96+rnd.nextInt(10):-67+10*(i-21);
                int z=i<21?-91+9*i:-102+rnd.nextInt(7);
                if(Math.abs(z)<16)continue;
                for(int j=0;j<3;j++)fir(l,x+rnd.nextInt(7)-3,z+rnd.nextInt(7)-3,7+rnd.nextInt(6));
            }
            // The edge is a temporary campaign drill. Use whole strips even at negative X.
            int lo=Math.floorDiv(X+WEST,32),hi=Math.floorDiv(X+END,32);
            FrontEdge edge=new FrontEdge(-1,-2,lo*32,Z+12,(hi+1)*32,Z+12,-1,61227L,true);
            for(int strip=lo;strip<=hi;strip++)
                for(var part:FrontPlan.band(edge,strip,-1,2,0))for(var b:part.blocks()){
                    int x=b.x()-X;
                    if(!inLine(x))continue;
                    int dz=b.z()-FrontPlan.center(edge,b.x(),-1,0);
                    if(Math.abs(dz)>5 || b.dy()!=0)continue;
                    // The outer lip uses the campaign's native earth and timber.
                    String name=b.state().split("\\[",2)[0];
                    if(!SOIL.contains(name))continue;
                    put(l,at(x,axis(x)+dz,Y-1),BuiltInRegistries.BLOCK.get(new ResourceLocation("minecraft",name)));
                }
            phase++;return false;
        }
        if(phase==2){
            for(int x=WEST;x<=END;x++)if(inLine(x))line(l,x);
            phase++;return false;
        }
        if(phase==3){
            // One covered crossing under the tank road. Its roof stays level with the track bed.
            for(int x=WEST;x<=END;x++){
                boolean covered=x>=GAP && x<=EAST;
                int z=rear(x);
                int floor=covered?Y-3:Y-2;
                for(int off=-1;off<=1;off++)passage(l,x,z+off,floor,covered);
                if(!covered && x%3!=0)put(l,at(x,z-2,Y),x%4==0?mid:low);
            }
            for(int x:LINKS){
                for(int z=rear(x);z<=axis(x)-1;z++){
                    int dx=x+(z< -4 && z> -8?1:0);
                    for(int r=-1;r<=1;r++)passage(l,dx+r,z,Y-2,false);
                }
            }
            phase++;return false;
        }
        if(phase==4){
            for(int x:new int[]{-72,-58,5,32,49,63,76})shelter(l,x);
            // Clear the two attack lanes right through the rear lip, leaving the firing parapet on the -Z side.
            for(int x=8;x<=53;x++)if(x<=22 || x>=39){
                for(int z=axis(x)+2;z<=axis(x)+3;z++)passage(l,x,z,Y-1,false);
                for(int z=axis(x)+4;z<=23;z++){
                    for(int y=Y;y<=Y+2;y++)put(l,at(x,z,y),Blocks.AIR);
                    put(l,at(x,z,Y-1),Blocks.GRASS_BLOCK);
                }
            }
            // Low target revetments and two smoke sources downrange. No changes on the vehicle lanes.
            for(int x=-8;x<=7;x++)for(int z=32;z<=46;z++){
                double skirt=Math.max(0,Math.abs(x+2)-3)*.9+Math.abs(z-39)*1.25;
                int h=(int)Math.max(0,10-skirt+Math.sin(x*.61));
                if(z>=37 && z<=41 && x>=-7 && x<=3)h=Math.max(h,9);
                for(int a=0;a<h;a++)put(l,at(x,z,Y+a),a==h-1?Blocks.GRASS_BLOCK:Blocks.DIRT);
            }
            for(int x:new int[]{2,15,44,68}){
                int z=x%2==0?24:28;
                put(l,at(x,z,Y-1),Blocks.CAMPFIRE);
                put(l,at(x+1,z,Y-1),Blocks.PACKED_MUD);
                put(l,at(x-1,z,Y-1),Blocks.COARSE_DIRT);
            }
            measure(l);
            complete=true;
            Board.note("front surveyed drill axis X["+WEST+","+END+"] main "+EAST+".."+END+" links="+LINKS.length);
        }
        return complete;
    }
    private static final Set<String> SOIL=Set.of("coarse_dirt","spruce_planks","oak_planks","packed_mud","mud_bricks","rooted_dirt","dirt");
    private static Block bag(int id) {
        Block b=BuiltInRegistries.BLOCK.get(new ResourceLocation("radaraddon","sandbag_"+id));
        if(b==Blocks.AIR)throw new IllegalStateException("sandbag_"+id+" absent");
        return b;
    }
    private static boolean inLine(int x){return x>=WEST && x<=GAP || x>=EAST && x<=END;}
    private static void fir(ServerLevel l,int x,int z,int height){
        if(!l.hasChunkAt(at(x,z,Y)))return;
        int ground=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,X+x,Z+z);
        if(Math.abs(ground-Y)>5||!l.getBlockState(at(x,z,ground-1)).isSolid())return;
        for(int y=0;y<height;y++)put(l,at(x,z,ground+y),Blocks.SPRUCE_LOG);
        var crown=Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,true);
        for(int y=0;y<height-2;y++){
            int r=y==0?0:Math.min(3,1+y/3)-(y%3==0?1:0);
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                if(r>0 && Math.abs(dx)==r && Math.abs(dz)==r)continue;
                var p=at(x+dx,z+dz,ground+height-y);
                if(l.hasChunkAt(p)&&l.isEmptyBlock(p))l.setBlock(p,crown,2);
            }
        }
    }
    static int axis(int x){
        if(x>=7 && x<=21)return 0;
        return (int)Math.round(1.8*Math.sin(.26*(x<7?x-7:x-21)));
    }
    static int rear(int x){return -9+(x<=GAP-3 || x>=EAST+3 ? (int)Math.round(Math.sin(.27*x)):0);}
    private static void grade(ServerLevel l,int x,int z){
        boolean tank=x>=-44 && x<=-9 && Math.abs(z)<=90;
        boolean walker=x>=0 && x<=42 && z>=-90 && z<=-12;
        boolean clearing=x>=-79 && x<=81 && z>=-12 && z<=15;
        boolean works=x>=-9 && x<=81 && z>=-42 && (z<=53 || (x<=11 && z<=84));
        boolean assembly=z>=-106 && z< -43 && x>=0 && x<=66;
        if(!tank&&!walker&&!clearing&&!works&&!assembly)return;
        int top=l.getHeight(Heightmap.Types.WORLD_SURFACE,X+x,Z+z);
        int h=Y;
        if(assembly && !tank&&!walker&&!works){
            // Two launch envelopes need only overhead clearance. Preserve the hills.
            if(top<=Y+6)return;
            h=Y+6;
        } else if(works&&!clearing&&!walker && z>15 && z<30 && (x<8 || x>53 || x>22 && x<39)) {
            h=Y+(int)Math.round(.8*Math.sin((z-16)*.21)*Math.cos(x*.18));
        }
        for(int a=top-1;a>=h;a--){
            var p=at(x,z,a);
            if(!l.isEmptyBlock(p))put(l,p,Blocks.AIR);
        }
        for(int a=Math.min(h-3,top-1);a<h-1;a++){
            var p=at(x,z,a);
            if(!l.getBlockState(p).isSolid()||!l.getFluidState(p).isEmpty())put(l,p,Blocks.DIRT);
        }
        // Paired, interrupted track scars in the grass. No decorative objects in the firing or camera corridors.
        int r=Math.floorMod(x*319+z*257+x*z*31,101);
        boolean tread=tank && (z>0?Math.abs(Math.abs(x+22)-8)<=1:Math.abs(x+26)==3);
        Block surface=tread && r<80 ? r<50?Blocks.DIRT:Blocks.COARSE_DIRT:Blocks.GRASS_BLOCK;
        if(clearing && Math.abs(z-axis(x))<5 && inLine(x) && r<50)surface=Blocks.DIRT;
        if(!l.getBlockState(at(x,z,h-1)).is(surface))put(l,at(x,z,h-1),surface);
        if(x>54 && z>15 && z<30 && r<18)put(l,at(x,z,h),r==0?Blocks.POPPY:Blocks.GRASS);
    }
    static void passage(ServerLevel l,int x,int z,int floor,boolean roof){
        BlockPos foot=at(x,z,floor);
        put(l,foot.below(),x%7==0?Blocks.DARK_OAK_PLANKS:Blocks.SPRUCE_PLANKS);
        for(int y=floor;y<=(roof?Y-2:Y+2);y++)put(l,at(x,z,y),Blocks.AIR);
        if(roof)put(l,at(x,z,Y-1),Blocks.DARK_OAK_PLANKS);
        routes.put(at(x,z,0),floor);
    }
    private static void line(ServerLevel l,int x){
        int z=axis(x);
        for(int n=-2;n<=2;n++)passage(l,x,z+n,n<0?Y-2:Y-1,false);
        for(int side:new int[]{-1,1}){
            int wall=z+3*side;
            boolean rail=x>=6&&x<=22;
            for(int y=Y-2;y<Y;y++)put(l,at(x,wall,y),x%4==0?Blocks.SPRUCE_LOG:Blocks.SPRUCE_PLANKS);
            Block bag=side<0?(rail?low:x%6==0?stack:mid):x%7==0?high:low;
            put(l,at(x,wall,Y),bag);
            put(l,at(x,wall+side,Y),side<0&&!rail?mid:low);
            if(!rail && side<0 && Math.floorMod(x,12)==1){
                put(l,at(x,wall,Y),Blocks.SPRUCE_LOG);
                put(l,at(x,wall,Y+1),Blocks.LANTERN);
            }
        }
    }
    private static void shelter(ServerLevel l,int x){
        int z=rear(x);
        for(int n=-2;n<=2;n++){
            for(int o=-1;o<=1;o++)passage(l,x+n,z+o,Y-2,false);
            for(int o=-2;o<=2;o++)put(l,at(x+n,z+o,Y+1),Blocks.SPRUCE_SLAB);
            for(int side:new int[]{-1,1})for(int y=Y-2;y<=Y;y++)put(l,at(x+n,z+2*side,y),
                    n==0 && y==Y?mid:n%2==0?Blocks.SPRUCE_LOG:Blocks.SPRUCE_PLANKS);
        }
    }
    /** Flood only the constructed routes. Check actual solid flooring and two open blocks at every step. */
    private static void measure(ServerLevel l){
        var start=at(EAST,axis(EAST),0);
        var pending=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        var cols=new HashSet<Integer>();
        var dirs=List.of(start.north().subtract(start),start.south().subtract(start),start.west().subtract(start),start.east().subtract(start));
        pending.add(start);
        int left=0,right=0;
        while(!pending.isEmpty()){
            var key=pending.removeFirst();
            if(seen.contains(key))continue;
            int y=routes.get(key),x=key.getX()-X,z=key.getZ()-Z;
            var p=at(x,z,y);
            if(!l.isEmptyBlock(p)||!l.isEmptyBlock(p.above())||!l.getBlockState(p.below()).isSolid())continue;
            seen.add(key);
            if(x>=EAST && x<=END && Math.abs(z-axis(x))<=1)cols.add(x);
            left=Math.min(left,x);right=Math.max(right,x);
            for(var d:dirs){
                var n=key.offset(d);
                Integer ny=routes.get(n);
                if(ny!=null && !seen.contains(n) && Math.abs(ny-y)<=1)pending.add(n);
            }
        }
        int longest=0,row=0;
        sandbags=0;
        for(int x=EAST;x<=END;x++){
            row=cols.contains(x)?row+1:0;
            longest=Math.max(longest,row);
            for(int n:new int[]{-4,-3,3,4}){
                var b=l.getBlockState(at(x,axis(x)+n,Y)).getBlock();
                if(b==low||b==mid||b==high||b==stack)sandbags++;
            }
        }
        metric("span",longest);
        metric("networkSpan",right-left+1);
        metric("walkableTrenchCells",seen.size());
        metric("sandbags",sandbags);
        if(longest<60 || sandbags<100)throw new IllegalStateException("disconnected trench "+longest+" sandbags="+sandbags);
    }
}
