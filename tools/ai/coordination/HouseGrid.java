package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityTemplates;
import com.yourname.radaraddon.campaign.soldier.SoldierGround;
import java.util.*;

/** Geometry fixture for the shipped tower templates, without starting Forge. */
final class HouseGrid implements SoldierGround {
    final int x,y,z,h;
    final Map<Long,String> blocks=new HashMap<>();
    final Map<Long,Integer> tops=new HashMap<>();
    int unloaded=Integer.MIN_VALUE;
    HouseGrid(int x,int y,int z,int h){this.x=x;this.y=y;this.z=z;this.h=h;}
    HouseGrid(CityTemplates.Template t){
        this(t.doorX,t.doorY,t.doorZ,t.h);
        for(int a=0;a<t.w;a++)for(int b=0;b<t.d;b++)put(a,-1,b,"floor");
        for(int i=0;i<t.cells.length;i+=4)put(t.cells[i],t.cells[i+1],t.cells[i+2],CityTemplates.state(t.cells[i+3]));
    }
    static long column(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    static long key(int x,int y,int z){return (column(x,z)<<12)^(y&4095);}
    void put(int x,int y,int z,String id){
        blocks.put(key(x,y,z),id);
        if(!id.endsWith(":air"))tops.merge(column(x,z),y,Math::max);
    }
    String at(int x,int y,int z){return blocks.getOrDefault(key(x,y,z),"minecraft:air");}
    boolean clear(int x,int y,int z){
        String id=at(x,y,z);
        return id.endsWith(":air") || id.contains("_door[") || id.endsWith("_carpet");
    }
    public boolean solid(int x,int y,int z){return !clear(x,y,z) && !at(x,y,z).contains("_stairs[");}
    public boolean loaded(int x,int z){return x!=unloaded;}
    public boolean open(int x,int y,int z){return tops.getOrDefault(column(x,z),-999)<y;}
    public boolean standable(int x,int y,int z){return solid(x,y-1,z) && clear(x,y,z) && clear(x,y+1,z);}
}
