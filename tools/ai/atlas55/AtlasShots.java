package com.yourname.radaraddon.campaign.city;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Export the planner's final writes on repeatable terrain fixtures for the offline gallery.
 * Coordinates include the ground, then the final state (including air) of each write. */
public final class AtlasShots {
    static final int[] CLIMATE = {4,0,2,0,11,9,5,1};
    static final int[] PROVINCE = {0,1,3,2,3,1,2,0};
    static final String[] ROLE = {"SPA","GRAIN","STEEL","PORT","MINE","TRADE","OLD","RIDGE"};
    static final class Land implements CityTerrain {
        final int n;
        Land(int n){this.n=n;}
        public int seaLevel(){return 63;}
        int channel(int x){return 69+(int)(8*Math.sin(x*.031)+3*Math.cos(x*.017));}
        int depth(int x,int z){
            return n==4 ? z-channel(x) : n==6 ? 15-Math.abs(z-channel(x)) : -1;
        }
        public int ground(int x,int z){
            int d=depth(x,z);
            if(d>0)return 63-Math.min(9,d+1);
            int h=n==5?101:n==8?72:66;
            double extra=n==8?Math.max(0,Math.abs(z)-28)*.31*(1+.20*Math.sin(.037*x)) :
                    n==5?3*Math.sin(x*.042)+1.4*Math.cos(z*.061):
                    n==7?Math.sin(z*.07)*1.7:0;
            return h+(int)Math.round(extra+1.65*Math.sin((x-z)*.014)*Math.sin(z*.028)+.8*Math.sin(x*.038));
        }
        public int water(int x,int z){return depth(x,z)>0?63:Integer.MIN_VALUE;}
        String surface(){return switch(n){case 1 -> "minecraft:snow_block";case 7 -> "minecraft:sand";default -> null;};}
    }
    static long seed(int n, CityParams p,Land land){
        for(long seed=19500+n*541;seed<40000;seed++){
            int relief=n==8?35:6;
            int kind=CityIdentity.role(n==6,n==4,relief,p.province,seed);
            var r=new CityRegion(p,land,0,0,p.province,relief,n==4,n==6,kind,seed);
            if(r.culture.ordinal()!=n-1||!r.role.name().equals(ROLE[n-1]))continue;
            if(n==3&&r.age!=CityRegion.Age.DECLINE||n==1&&r.shape!=CityRegion.Shape.DIVIDED||
                    n==2&&r.shape!=CityRegion.Shape.TWIN||n==7&&r.shape!=CityRegion.Shape.CLUSTERS)continue;
            return seed;
        }
        throw new AssertionError(n);
    }
    static void block(DataOutputStream out,int x,int y,int z,int id){
        try{out.writeShort(x);out.writeShort(y);out.writeShort(z);out.writeInt(id);}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
    static void export(Path folder,int n,int r) throws IOException{
        var land=new Land(n);
        var p=new CityParams();p.radius=r;p.province=PROVINCE[n-1];p.citySlot=n;p.climate=CLIMATE[n-1];
        long seed=seed(n,p,land);
        int start=-r-12;
        var town=CityPlanner.plan(land,p,0,0,start,0,land.ground(start,0),seed);
        String id=String.format(Locale.ROOT,"%02d",n);
        System.out.println(id+" "+seed+" "+town.name+" "+town.styleWords()+" houses="+town.houses.size()+
                " signs="+town.signs.size()+" blocks="+town.size()+" farms="+town.farm.size()+" bridges="+town.bridge.size());
        if(town.region==null || town.region.culture.ordinal()!=n-1||town.houses.isEmpty()||town.emblem.isEmpty()||
                town.signs.isEmpty()||town.station==null||!town.region.role.name().equals(ROLE[n-1]))
            throw new AssertionError(id+" "+town.log.stream().filter(s->s.contains("civic")||s.contains("station")||s.contains("town ")).limit(8).toList());
        int R=r+70;
        var palette=new LinkedHashMap<String,Integer>();
        palette.put(CityPlan.AIR,0);
        if(land.surface()!=null)palette.put(land.surface(),palette.size());
        int[] count={0};
        town.forEach((x,y,z,state)->{
            if(Math.max(Math.abs(x),Math.abs(z))<=R){
                palette.putIfAbsent(state,palette.size()); count[0]++;
            }
        });
        var file=folder.resolve(id+".pending");
        try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file),1<<20))){
            out.writeInt(R);out.writeInt(32);out.writeInt(240);out.writeInt(palette.size());
            for(String key:palette.keySet())out.writeUTF(key);
            for(int z=-R;z<=R;z++)for(int x=-R;x<=R;x++){
                out.writeShort(land.ground(x,z));out.writeShort(land.wet(x,z)?land.water(x,z):-32768);
            }
            out.writeInt(count[0]+(land.surface()==null?0:(2*R+1)*(2*R+1)));
            if(land.surface()!=null)for(int z=-R;z<=R;z++)for(int x=-R;x<=R;x++)block(out,x,land.ground(x,z),z,1);
            town.forEach((x,y,z,state)->{
                if(Math.max(Math.abs(x),Math.abs(z))<=R)block(out,x,y,z,palette.get(state));
            });
        }
        var street=town.streets.get(0);
        int i=street.n()*2/5;
        var signs=new StringJoiner(",","[","]");
        new TreeMap<>(town.signs).forEach((k,lines)->signs.add("["+CityPlan.unpackX(k)+","+CityPlan.unpackY(k)+","+
                CityPlan.unpackZ(k)+",\""+String.join("\",\"",lines)+"\"]"));
        Files.writeString(folder.resolve(id+".json"),"""
                {"landmark":[%d,%d,%d],"street":[%d,%d,%d],"signs":%s,"name":"%s","profile":"%s","seed":%d,"radius":%d}
                """.formatted(town.markerX,town.markerY,town.markerZ,(int)street.x[i],street.level[i],(int)street.z[i],signs,town.name,town.styleWords(),seed,r));
        Files.move(file,folder.resolve(id+".bin"),StandardCopyOption.REPLACE_EXISTING);
    }
    public static void main(String[] args)throws IOException{
        Path folder=Files.createDirectories(Path.of(args[0]));
        for(int i=2;i<args.length;i++)export(folder,Integer.parseInt(args[i]),Integer.parseInt(args[1]));
    }
}
