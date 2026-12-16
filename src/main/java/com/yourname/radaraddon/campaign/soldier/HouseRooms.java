package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import java.util.function.BiPredicate;

/** One incremental, reversible entrance tree per occupied house. No heightmap projection between floors. */
public class HouseRooms {
    protected static final int[] D={0,1,0,-1,0}; // south, east, north, west
    protected static final int FLAT=1, DOOR=2, STAIR=4;
    private static final int[] RISE={0,1,-1};
    private static final int LIMIT=4096;
    protected final SoldierGround world;
    private final BiPredicate<Integer,Integer> inside;
    private final int x,y,z,lo,hi;
    private final Map<Long,RoomStep> seen=new HashMap<>();
    private final List<RoomStep> order=new ArrayList<>();
    private final Set<Long> landings=new HashSet<>();
    private int cursor;
    private List<int[]> posts;
    private List<RoomStep> floorCells;
    /** All reachable resting cells, before the high-window ranking and the 64-post cap. */
    public List<RoomStep> floorCells(){return floorCells;}
    public boolean truncated(){return cursor<order.size() && order.size()>=LIMIT;}
    private boolean incomplete;

    protected HouseRooms(SoldierGround world,int x,int y,int z,int lo,int hi,BiPredicate<Integer,Integer> inside){
        this.world=world;this.x=x;this.y=y;this.z=z;this.lo=lo;this.hi=hi;this.inside=inside;
    }
    public static List<int[]> find(SoldierGround world,int x,int y,int z,BiPredicate<Integer,Integer> inside){
        var map=new HouseRooms(world,x,y,z,y-2,y+32,inside);
        map.advance(LIMIT);
        return map.posts();
    }
    protected int surface(int x,int y,int z){return world.standable(x,y,z)?FLAT:0;}
    protected boolean headroom(int x,int y,int z){return !world.solid(x,y,z);}
    protected int outlook(int x,int y,int z){return -1;}
    protected boolean loaded(int x,int z){
        if(world.loaded(x,z))return true;
        incomplete=true;return false;
    }
    public boolean incomplete(){return incomplete;}
    public boolean ready(){return posts!=null;}
    public List<int[]> posts(){return posts;}
    public RoomStep entrance(){return order.isEmpty()?null:order.get(0);}
    private static long key(int x,int y,int z){
        return ((long)x&0x3ffffffL)<<38 | ((long)z&0x3ffffffL)<<12 | (y&4095L);
    }
    public RoomStep get(int x,int y,int z){return seen.get(key(x,y,z));}
    public RoomStep get(int[] p){return get(p[0],p[1],p[2]);}

    private RoomStep add(int x,int y,int z,int kind,RoomStep prev){
        int dir=prev!=null && kind==FLAT?outlook(x,y,z):-1;
        var p=new RoomStep(x,y,z,kind,prev,prev==null?0:prev.depth()+1,dir);
        seen.put(key(x,y,z),p);order.add(p);
        return p;
    }
    // Street houses often start against a solid facade. Permit a side landing, never a
    // diagonal jump between two flights or entry from below through the high face.
    private boolean edge(RoomStep a,int dir,int b,int dy){
        // Parallel stair rows also form benches across the entry to some narrow houses.
        if(a.stair() && a.surface()==b && dy==0 && (dir&1)!=(b&1))return true;
        if(a.stair()){
            int up=a.surface()-STAIR;
            if(dir==up){if(dy<0)return false;}
            else if(dir==(up+2)%4){if(dy!=-1)return false;}
            else if(b>=STAIR || dy>0)return false;
        }
        if(b>=STAIR){
            int up=b-STAIR;
            if(dir==up){if(dy!=1)return false;}
            else if(dir==(up+2)%4){if(dy>0)return false;}
            else if(a.stair() || dy<0)return false;
        }
        // Some shops put the first tread immediately after a two-block-deep doorway.
        // Only the landing-to-tread transition supports crawling under that lintel.
        if(dy==1 && (a.stair() || b<STAIR) && !headroom(a.x(),a.y()+2,a.z()))return false;
        if(dy==-1 && (!a.stair() || b>=STAIR) && !headroom(a.x()+D[dir],a.y()+1,a.z()+D[dir+1]))return false;
        return true;
    }
    private void expand(RoomStep a,int dir){
        int nx=a.x()+D[dir],nz=a.z()+D[dir+1];
        if(!inside.test(nx,nz) || !loaded(nx,nz))return;
        for(int dy:RISE){
            int ny=a.y()+dy;
            if(ny<lo || ny>hi)continue;
            RoomStep next=get(nx,ny,nz);
            int kind=next==null?surface(nx,ny,nz):next.surface();
            if(kind==0 || !edge(a,dir,kind,dy))continue;
            if(next==null){
                if(world.open(nx,ny,nz))continue;
                next=add(nx,ny,nz,kind,a);
            }
            if(a.stair()!=next.stair()){
                RoomStep flat=a.stair()?next:a;
                landings.add(key(flat.x(),flat.y(),flat.z()));
            }
            return;
        }
    }
    public int advance(int budget){
        if(ready() || budget<=0)return 0;
        if(order.isEmpty() && loaded(x,z)){
            for(int dy:RISE){
                int kind=surface(x,y+dy,z);
                if(kind!=0){add(x,y+dy,z,kind,null);break;}
            }
        }
        int start=cursor;
        while(cursor<order.size() && cursor-start<budget && order.size()<LIMIT){
            RoomStep a=order.get(cursor++);
            for(int i=0;i<4 && order.size()<LIMIT;i++)expand(a,i);
        }
        if(cursor==order.size() || order.size()>=LIMIT)rank();
        return Math.max(1,cursor-start);
    }
    private void rank(){
        List<RoomStep> available=new ArrayList<>();
        for(RoomStep p:order)if(p.depth()>0 && p.surface()==FLAT &&
                !landings.contains(key(p.x(),p.y(),p.z())))available.add(p);
        floorCells=List.copyOf(available);
        available.sort(Comparator.comparingInt((RoomStep p)->p.window()>=0?0:1)
            .thenComparing(Comparator.comparingInt(RoomStep::y).reversed())
            .thenComparingInt(p->p.window()<0?-p.depth():p.depth()));
        posts=new ArrayList<>();
        Set<Long> windows=new HashSet<>();
        for(RoomStep p:available){
            if(p.window()>=0 && !windows.add(key(p.x()+D[p.window()],p.y()+1,p.z()+D[p.window()+1])))continue;
            posts.add(p.cell());
            if(posts.size()>=64)break;
        }
    }
    public boolean lowPass(RoomStep a,RoomStep b){
        if(a.y()==b.y() || a.stair()==b.stair())return false;
        RoomStep lower=a.y()<b.y()?a:b;
        return !lower.stair() && !headroom(lower.x(),lower.y()+2,lower.z());
    }
    public RoomStep rejoin(int x,int y,int z){
        for(int dy:RISE)for(int i=0;i<4;i++){
            RoomStep p=get(x+D[i],y+dy,z+D[i+1]);
            if(p!=null && !p.stair())return p;
        }
        return null;
    }
    /** First edge along the tree, including the reverse leg back to the shared landing. */
    public RoomStep next(RoomStep here,RoomStep end){
        if(here==null || end==null || here==end)return here;
        RoomStep toward=end;
        while(toward.depth()>here.depth()+1)toward=toward.previous();
        return toward.previous()==here?toward:here.previous();
    }
}
