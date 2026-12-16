package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan.House;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import java.util.HashSet;
import java.util.Set;

/** Live geometry is read only on the server. The plan authorizes a glass cell, never a route. */
final class RadioInterior extends HouseRooms {
    final ServerLevel level;
    final RadioWindowWatch watch;
    final java.util.List<RoomWindow> windows=new java.util.ArrayList<>();
    private final House house;
    private final SiegeHouses plan;
    private final BlockPos.MutableBlockPos at=new BlockPos.MutableBlockPos();
    private final Set<BlockPos> denied=new HashSet<>();
    final AABB bounds;
    private long observed=Long.MIN_VALUE;
    boolean disconnected;
    long refreshAt=Long.MAX_VALUE;

    RadioInterior(ServerLevel level,House h,SiegeHouses plan){
        super(new SoldierWorld(level),h.doorX,h.doorY,h.doorZ,Math.min(h.floor,h.doorY)-1,
            h.floor+Math.max(h.height,4)-1,(x,z)->RadioBuildings.contains(h,x,z));
        this.level=level;house=h;this.plan=plan;
        watch=new RadioWindowWatch(this);
        bounds=new AABB(h.rect[0],Math.min(h.floor,h.doorY)-1,h.rect[1],
            h.rect[2]+1,h.floor+Math.max(4,h.height),h.rect[3]+1);
    }
    boolean insideBuilding(SiegeSoldier mob){
        return bounds.contains(mob.position()) && RadioBuildings.contains(house,mob.getBlockX(),mob.getBlockZ())
            && !world.open(mob.getBlockX(),mob.getBlockY(),mob.getBlockZ());
    }
    private boolean footprintLoaded(){
        int[] r=house.rect;
        for(int cx=r[0]>>4;cx<=r[2]>>4;cx++)for(int cz=r[1]>>4;cz<=r[3]>>4;cz++){
            int x=cx<<4,z=cz<<4;
            if(world.loaded(x,z))continue;
            if(house.cells==null)return false;
            for(int a=Math.max(x,r[0]);a<=Math.min(x+15,r[2]);a++)
                for(int b=Math.max(z,r[1]);b<=Math.min(z+15,r[3]);b++)
                    if(RadioBuildings.contains(house,a,b))return false;
        }
        return true;
    }
    /** One loaded-entity query per building per service tick. Expose no entity handles to the search. */
    void observe(RoomSweep sweep,long now){
        if(observed==now)return;
        observed=now;
        boolean complete=!incomplete() && footprintLoaded();
        if(!complete)refreshAt=Math.min(refreshAt,now+30);
        disconnected=false;
        Set<Integer> heights=new HashSet<>();
        for(var mob:level.getEntitiesOfClass(SiegeSoldier.class,bounds)){
            if(!mob.isAlive() || mob.isRemoved() || mob.isPassenger()
                || !SoldierSide.hostile(SoldierSide.FRIENDLY,mob.side()))continue;
            int x=mob.getBlockX(),z=mob.getBlockZ(),y=mob.getBlockY();
            if(!bounds.contains(mob.position()) || !RadioBuildings.contains(house,x,z)
                    || !world.loaded(x,z) || world.open(x,y,z))continue;
            heights.add(y);
            if(get(x,y,z)==null && get(x,y+1,z)==null && get(x,y-1,z)==null && rejoin(x,y,z)==null)
                disconnected=true;
        }
        if(disconnected)refreshAt=Math.min(refreshAt,now+60);
        sweep.observe(this,now,complete,heights);
    }
    private static boolean door(BlockState b){
        return b.getBlock() instanceof DoorBlock && DoorBlock.isWoodenDoor(b);
    }
    private boolean clear(BlockState b){
        return b.getFluidState().isEmpty() && (door(b) || b.getCollisionShape(level,at).isEmpty());
    }
    @Override protected boolean headroom(int x,int y,int z){
        return clear(level.getBlockState(at.set(x,y,z)));
    }
    @Override protected int surface(int x,int y,int z){
        // A broken window is a temporary animation position, never a through route.
        if(planned(x,y,z)!=null)return 0;
        BlockState floor=level.getBlockState(at.set(x,y-1,z));
        if(floor.isAir() || !floor.getFluidState().isEmpty())return 0;
        int kind=FLAT;
        if(floor.getBlock() instanceof StairBlock && floor.getValue(StairBlock.HALF)==Half.BOTTOM){
            Direction up=floor.getValue(StairBlock.FACING);
            for(int i=0;i<4;i++)if(up.getStepX()==D[i] && up.getStepZ()==D[i+1])kind=STAIR+i;
        }else if(!floor.isFaceSturdy(level,at,Direction.UP))return 0;
        BlockState feet=level.getBlockState(at.set(x,y,z));
        if(!clear(feet) && !(feet.getBlock() instanceof CarpetBlock))return 0;
        if(!headroom(x,y+1,z))return 0;
        return door(feet)?DOOR:kind;
    }
    @Override protected int outlook(int x,int y,int z){
        int first=-1;
        if(plan!=null)for(int i=0;i<4;i++)if(window(x,y,z,i)){
            if(first<0)first=i;
            int a=x+D[i],b=z+D[i+1];
            int sill=planned(a,y,b)!=null?0:1;
            windows.add(new RoomWindow(x,y,z,i,sill,planned(a,y+sill+1,b)!=null));
        }
        return first;
    }
    private Block planned(int a,int y,int b){
        if(plan==null || plan.at(a,b)!=house)return null;
        return switch(plan.material(a,y,b)){
            case SiegeHouses.GLASS -> Blocks.GLASS;
            case SiegeHouses.PANE -> Blocks.GLASS_PANE;
            case SiegeHouses.GRAY_PANE -> Blocks.GRAY_STAINED_GLASS_PANE;
            default -> null;
        };
    }
    private boolean window(int x,int y,int z,int dir){
        int a=x+D[dir],b=z+D[dir+1];
        Block type=planned(a,y+1,b);
        if(type==null || !loaded(a,b) || !world.solid(a,y,b) &&
                (planned(a,y,b)==null || !world.solid(a,y-1,b)))return false;
        BlockState glass=level.getBlockState(at.set(a,y+1,b));
        if(!glass.isAir() && !glass.is(type))return false;
        // Towers can have a recessed top floor. Reject partitions and a neighbouring wall.
        for(int n=1;n<=3;n++){
            int u=a+n*D[dir],v=b+n*D[dir+1];
            if(!world.loaded(u,v) || !level.getBlockState(at.set(u,y+1,v)).isAir())return false;
            if(!RadioBuildings.contains(house,u,v) || world.open(u,y+1,v))return true;
        }
        return false;
    }
    boolean usable(RoomWindow w,boolean edge){
        RoomStep base=get(w.x(),w.y(),w.z());
        if(base==null || !passable(base) || !window(w.x(),w.y(),w.z(),w.dir()))return false;
        int a=w.columnX(),b=w.columnZ();
        if(edge && (!w.tall() || !world.solid(a,w.y()+w.sill()-1,b) ||
                w.sill()==1 && !headroom(w.x(),w.y()+2,w.z())))return false;
        int y=w.y()+(edge?w.sill():1);
        for(int i=0;i<(edge?2:1);i++){
            BlockPos pos=new BlockPos(a,y+i,b);
            Block type=planned(a,y+i,b);
            if(type==null)return false;
            BlockState state=level.getBlockState(pos);
            if(!state.isAir() && (!state.is(type) || denied.contains(pos)))return false;
        }
        return true;
    }
    boolean paneOpen(RoomWindow w){
        return world.loaded(w.columnX(),w.columnZ()) &&
            level.getBlockState(at.set(w.columnX(),w.y()+1,w.columnZ())).isAir();
    }
    boolean opened(RoomWindow w){
        BlockPos foot=new BlockPos(w.columnX(),w.y()+w.sill(),w.columnZ());
        return world.loaded(foot.getX(),foot.getZ()) && level.getBlockState(foot).isAir()
                && level.getBlockState(foot.above()).isAir();
    }
    boolean open(FriendlySoldier s,RoomWindow w,boolean edge){
        if(!usable(w,edge))return false;
        int low=edge?w.sill():1;
        boolean ok=SoldierWindows.openPanels(level,s,w.view(false).spot(),low,edge?2:1,
            (p,state)->state.getBlock()==planned(p.getX(),p.getY(),p.getZ()));
        if(!ok)denied.add(new BlockPos(w.columnX(),w.y()+(edge?2*w.sill():1),w.columnZ()));
        return ok;
    }
    boolean passable(RoomStep step){
        int x=step.x(),y=step.y(),z=step.z();
        return loaded(x,z) && surface(x,y,z)==step.surface() && (step==entrance() || !world.open(x,y,z));
    }
    boolean valid(RoomStep step){
        return passable(step) && (step.window()<0 || window(step.x(),step.y(),step.z(),step.window()));
    }
    boolean open(FriendlySoldier s,RoomStep step){
        BlockPos pane=new BlockPos(step.x()+D[step.window()],step.y()+1,step.z()+D[step.window()+1]);
        if(level.getBlockState(pane).isAir())return true;
        if(denied.contains(pane))return false;
        boolean ok=SoldierWindows.open(level,s,step.spot(),state->
            state.is(planned(pane.getX(),pane.getY(),pane.getZ())));
        if(!ok)denied.add(pane);
        return ok;
    }
}
