package com.yourname.radaraddon.campaign;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Pure revision-3 module grammar. Coordinates are building centres; every entrance opens onto the shared lane. */
public final class CampaignVillageClusters {
    private CampaignVillageClusters() {}
    private record Module(String id,int width,int depth,int doorX) {}
    private static final Module[] MODULES={
        new Module("command_l",15,15,4),new Module("command_compact",11,11,5),
        new Module("barracks_long",9,19,4),new Module("barracks_short",11,9,5),
        new Module("garage_twin",17,13,4),new Module("repair_canopy",13,11,6),
        new Module("supply_bunker",15,13,7),new Module("supply_store",9,11,4),
        new Module("signals_room",9,9,4),new Module("mess_kitchen",15,11,4),
        new Module("aid_post",9,9,4),new Module("sentry",7,7,3)
    };
    private static Module choose(Random r,int a,int b){return MODULES[r.nextBoolean()?a:b];}
    public static CampaignClusterPlan plan(String type,long seed){
        Random r=new Random(seed^((long)type.hashCode()<<32)^0x7f4a7c159e3779b9L);
        int groups=2+r.nextInt(2),count=groups==3?6+r.nextInt(2):5+r.nextInt(4);
        List<Module> selected=new ArrayList<>();
        // Type chooses the required functions; remaining roles, model sizes and count vary independently.
        switch(type){
            case "DEPOT"->{selected.add(choose(r,4,5));selected.add(choose(r,6,7));selected.add(choose(r,0,1));selected.add(choose(r,10,11));}
            case "STRIKE"->{selected.add(choose(r,0,1));selected.add(choose(r,2,3));selected.add(choose(r,6,7));selected.add(choose(r,9,10));}
            case "RADAR"->{selected.add(MODULES[8]);selected.add(choose(r,0,1));selected.add(choose(r,6,7));selected.add(MODULES[11]);}
            case "COASTAL"->{selected.add(choose(r,0,1));selected.add(MODULES[8]);selected.add(choose(r,4,5));selected.add(choose(r,6,7));}
            default->{selected.add(choose(r,0,1));selected.add(MODULES[8]);selected.add(choose(r,6,7));selected.add(choose(r,2,3));}
        }
        int[] optional=switch(type){case "DEPOT"->new int[]{2,3,8,9,10,11};case "STRIKE"->new int[]{4,5,8,10,11};default->new int[]{2,3,4,5,9,10,11};};
        while(selected.size()<count){Module m=MODULES[optional[r.nextInt(optional.length)]];if(!selected.contains(m))selected.add(m);}
        // Keep functional pairs together; independently flip the front/back group and offset each frontage.
        List<CampaignClusterPiece> raw=new ArrayList<>();int aisle=8+r.nextInt(3),front=-(aisle/2+1),back=aisle-aisle/2;
        int split=groups==3?4:(count+1)/2;
        List<Module> a=selected.subList(0,split),b=selected.subList(split,count);
        boolean flip=r.nextBoolean();int qa=flip?0:2,qb=flip?2:0;
        int za=flip?back:front,zb=flip?front:back;
        int[] gaps=new int[a.size()-1];for(int i=0;i<gaps.length;i++)gaps[i]=groups==3&&i==1?8+r.nextInt(7):2+r.nextInt(5);
        addRow(raw,a,gaps,qa,za,groups==3,r);
        int[] gapsB=new int[b.size()-1];for(int i=0;i<gapsB.length;i++)gapsB[i]=2+r.nextInt(5);
        int start=raw.size();addRow(raw,b,gapsB,qb,zb,false,r);
        for(int i=start;i<raw.size();i++){CampaignClusterPiece p=raw.get(i);raw.set(i,new CampaignClusterPiece(p.id(),p.x(),p.z(),p.quarter(),groups-1,p.width(),p.depth(),p.doorX()));}
        int minX=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,minZ=Integer.MAX_VALUE,maxZ=Integer.MIN_VALUE;
        for(CampaignClusterPiece p:raw){minX=Math.min(minX,p.minX());maxX=Math.max(maxX,p.maxX());minZ=Math.min(minZ,p.minZ());maxZ=Math.max(maxZ,p.maxZ());}
        StringBuilder signature=new StringBuilder("clusters3");for(CampaignClusterPiece p:raw)signature.append('/').append(p.id()).append('@').append(p.x()).append(',').append(p.z()).append(',').append(p.quarter()).append(',').append(p.group());
        return new CampaignClusterPlan(signature.toString(),List.copyOf(raw),groups,minX,maxX,minZ,maxZ,minX-4,minZ-4);
    }
    private static void addRow(List<CampaignClusterPiece> out,List<Module> modules,int[] gaps,int q,int edge,boolean split,Random r){
        modules=new ArrayList<>(modules);
        int width=0;for(Module m:modules)width+=m.width;for(int gap:gaps)width+=gap;
        for(int i=0;width>65&&i<gaps.length;i++){int minimum=split&&i==1?8:2,cut=Math.min(width-65,gaps[i]-minimum);gaps[i]-=cut;width-=cut;}
        for(int i=0;width>65&&i<modules.size();i++){Module old=modules.get(i),small=old==MODULES[0]?MODULES[1]:old==MODULES[4]?MODULES[5]:old==MODULES[6]?MODULES[7]:old==MODULES[9]?MODULES[10]:old;modules.set(i,small);width+=small.width-old.width;}
        int jitter=Math.min(2,(65-width)/2),x=-width/2+r.nextInt(jitter*2+1)-jitter;
        for(int i=0;i<modules.size();i++){Module m=modules.get(i);int setback=r.nextInt(3),z=edge+(q==0?m.depth/2+setback:-m.depth/2-setback);
            out.add(new CampaignClusterPiece("clusters/"+m.id,x+m.width/2,z,q,split&&i>=2?1:0,m.width,m.depth,m.doorX));x+=m.width+(i<gaps.length?gaps[i]:0);}
    }
    /** One common candidate on a node side/diagonal. No per-piece movement to other sides. */
    public static int[] offset(long seed,int attempt){
        int side=(int)Math.floorMod(seed,4),distance=86;
        int[][] sides={{0,1},{1,0},{0,-1},{-1,0}},diagonals={{67,67},{67,-67},{-67,-67},{-67,67}};
        if(attempt<4){int[] s=sides[(side+attempt)&3];return new int[]{s[0]*distance,s[1]*distance};}
        if(attempt<8)return diagonals[(side+attempt-4)&3].clone();
        int[] s=sides[side];return new int[]{s[0]*100,s[1]*100};
    }
}
