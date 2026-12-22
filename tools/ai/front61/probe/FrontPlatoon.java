package com.yourname.radaraddon.campaign.soldier;
import com.yourname.radaraddon.campaign.front.FrontRoster;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
/** Placement probe only. Record orders instead of constructing live Forge mobs. */
public final class FrontPlatoon {
    public record Order(BlockPos home){
        public boolean isAlive(){return true;}
        public int kind(){return SoldierKind.RIFLE;}
        public int getBlockX(){return home.getX();}
        public int getBlockZ(){return home.getZ();}
    }
    public final FrontRoster roster=new FrontRoster();
    public final Map<Integer,Order> posts=new HashMap<>();
    public int relief;
    public void close() {posts.clear();}
    public final Map<Integer,List<BlockPos>> assaults=new HashMap<>();
    public boolean contact(long now){return false;}
    public void update(long now,long time,int limit){}
    public int count(){return posts.size();}
    public Order at(int i){return posts.get(i);}
    public boolean spawn(ServerLevel l,int i,BlockPos start,BlockPos home,float yaw,List<BlockPos> path){
        if(posts.values().contains(new Order(home)))return false;
        assert !path.isEmpty() : "direct spawn at trench";
        double length=Math.hypot(home.getX()-start.getX(),home.getZ()-start.getZ());
        assert Math.abs(length-250)<1 : "rear distance "+length;
        if(!path.isEmpty()){
            assert !start.equals(home) && path.get(path.size()-1).equals(home);
            relief++;
        }
        posts.put(i,new Order(home));return true;
    }
    public boolean rush(int i,List<BlockPos> path,long time){
        if(assaults.putIfAbsent(i,path)!=null)return false;
        return true;
    }
    public void watch(Order s,List<BlockPos> path,long now){}
}
