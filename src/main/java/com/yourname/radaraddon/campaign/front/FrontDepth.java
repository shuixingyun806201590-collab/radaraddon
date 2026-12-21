package com.yourname.radaraddon.campaign.front;

import java.util.ArrayList;
import java.util.List;
import static com.yourname.radaraddon.campaign.front.FrontPlan.pick;
import static com.yourname.radaraddon.campaign.front.FrontPlan.wave;

/** Additional walking paths in edge coordinates. Scaling the minor axis by
 * length / major span gives the same perpendicular separation on diagonals. */
final class FrontDepth {
    final FrontEdge edge;
    final int base,side;
    final long field,seed;
    private final int court;
    private final FrontLink[] links=new FrontLink[2];
    private final int[][] centers=new int[3][], rims=new int[3][];

    FrontDepth(FrontEdge edge,int base,int side,long field,int court){
        this.edge=edge;this.base=base;this.side=side;this.field=field;this.court=court;
        seed=edge.key(Math.floorDiv(base,32),side,0);
    }

    static int offset(FrontEdge edge,int lane) {
        double scale=Math.hypot(edge.bx()-edge.ax(),edge.bz()-edge.az())/(edge.hi()-edge.lo());
        return (int)Math.round(scale*((edge.close()?-28:0)+switch(lane){case 0->72;case 1->120;case 2->165;default->throw new IllegalArgumentException();}));
    }

    static int distance(FrontEdge e,long field,int k,int lane){
        int shift=offset(e,lane);
        return switch(lane){
            case 0 -> shift-8+(int)Math.round(wave(k,1,21,field)*10+wave(k,0,10,field+17)*5);
            case 1 -> shift-9+(int)Math.round(wave(k,1,24,field+833)*12+wave(k,0,12,field-104)*6);
            default -> shift-11+(int)Math.round(wave(k,2,26,field+1024)*15+wave(k,0,17,field+441)*7);
        };
    }

    static int width(long field,int k,int lane){
        return switch(lane){
            case 0 -> wave(k,0,6,field+338)>.68?2:1;
            case 1 -> bay(wave(k,0,7,field-641),.59);
            default -> bay(wave(k,1,9,field+337),.68);
        };
    }

    private static int bay(double weight,double threshold){
        return weight>.91?3:weight>threshold?2:1;
    }

    int center(int lane,int i){
        if(centers[lane]==null){
            centers[lane]=new int[32];rims[lane]=new int[32];
            for(int j=0;j<32;j++){
                centers[lane][j]=distance(edge,field,base+j,lane);
                rims[lane][j]=width(field,base+j,lane)+1;
            }
        }
        return centers[lane][i];
    }
    int low(int lane,int i){return center(lane,i)+rims[lane][i]+1;}
    int high(int lane,int i){return center(lane+1,i)-rims[lane+1][i]-1;}

    FrontLink link(int gap) {
        if(links[gap]==null)links[gap]=new FrontLink(this,gap,court);
        return links[gap];
    }
    boolean open(int i){return link(0).start==i;}
    boolean reserved(int i,int r){return link(0).get(i,r)!=0;}

    List<FrontPiece> parts(int band){
        int age=FrontPlan.firstStage(band);
        List<List<FrontBlock>> sections=new ArrayList<>();
        for(int j=0;j<8;j++)sections.add(new ArrayList<>());
        int first;
        if(band==5){
            first=49;
            scars(sections);
        }else if(band<=2){
            int primaryEnd=offset(edge,0)+34;
            first=25+(band-1)*4;
            for(int i=0;i<32;i++){
                int mid=center(band,i),rim=rims[band][i];
                for(int dr=-rim;dr<=rim;dr++){
                    boolean bank=Math.abs(dr)==rim;
                    if(dr<0 && link(band-1).end==i || dr>0 && band==1 && link(1).start==i)bank=false;
                    dig(sections.get(i/8),i,mid+dr,bank,dr==0,band);
                }
                // Ragged ground is assigned with its own lane. Leave the next
                // connection clear even at an age when it has not been cut yet.
                for(int sign=-1;sign<=1;sign+=2){
                    double patch=wave(base+i,sign,9,field+131L*band+sign*463);
                    for(int j=1;j<=4;j++){
                        int r=mid+sign*(rim+j);
                        if(r<=primaryEnd || link(band-1).get(i,r)!=0 || band==1 && link(1).get(i,r)!=0)continue;
                        long h=field+10991L*(base+i)+r*137L;
                        if(patch+.007*pick(h,100)>.29+.246*j)
                            earth(sections.get(i/8),i,r,h);
                    }
                }
            }
        }else{
            first=33+(band-3)*8;
            link(band-3).emit(sections);
        }
        List<FrontPiece> result=new ArrayList<>();
        for(int j=0;j<sections.size();j++)if(!sections.get(j).isEmpty())
            result.add(new FrontPiece(first+j,age,false,sections.get(j)));
        return result;
    }

    private void put(List<FrontBlock> section,int i,int r,int dy,String name){
        int k=base+i,m=edge.at(k)+side*r;
        section.add(new FrontBlock(edge.x(k,m),dy,edge.z(k,m),name));
    }

    void dig(List<FrontBlock> part,int i,int r,boolean bank,boolean board,int lane){
        long h=field+(long)(base+i)*61667+r*46559L;
        if(bank){
            boolean post=pick(h,7)==0;
            String wood=lane==2?"dark_oak_planks":"spruce_planks";
            put(part,i,r,-1,post?"stripped_spruce_log":wood);
            put(part,i,r,0,post?"spruce_log":pick(h+21,4)==0?wood:"packed_mud");
            if(post || pick(h-55,7)<(lane==1?4:2))
                put(part,i,r,1,post?"spruce_log":pick(h+36,4)==0?"spruce_slab":"mud_brick_slab");
        }else{
            put(part,i,r,0,"air");
            put(part,i,r,-1,"air");
            String soil=pick(h+38,6)<2?"coarse_dirt":pick(h+31,3)==0?"packed_mud":"mud";
            put(part,i,r,-2,board&&pick(h,6)>0?lane==2?"dark_oak_planks":"spruce_planks":soil);
        }
    }

    void earth(List<FrontBlock> part,int i,int r,long h){
        String block=switch(pick(h+27,10)){
            case 0,1 -> "packed_mud";
            case 2 -> "gravel";
            case 3,4 -> "rooted_dirt";
            case 5,6 -> "mud";
            default -> "coarse_dirt";
        };
        put(part,i,r,0,block);
        if(pick(h+16,48)==0)put(part,i,r,1,pick(h+17,2)==0?"mud_brick_slab":"spruce_slab");
    }

    // Discrete patches of churn in the expanded gap. The central field stays
    // mostly grass. Each patch is independent of the longitudinal paths.
    private void scars(List<List<FrontBlock>> sections){
        int limit=offset(edge,0)-20;
        for(int j=0;j<3;j++){
            long h=seed+17307L*j;
            if(pick(h-111,5)==0)continue;
            int radius=2+pick(h-3,3);
            int x=j*10+radius+pick(h,10-2*radius),r=7+pick(h+43,limit-13);
            for(int i=j*10;i<(j+1)*10;i++)for(int v=r-5;v<=r+5;v++){
                long s=h+17L*i+98L*v;
                double d=Math.hypot(i-x+(v-r)*.19,(v-r)*.94)+pick(s,11)*.10;
                if(d>radius+1.1){
                    if(d<radius+2.3 && pick(s+44,4)==0)earth(sections.get(j),i,v,s);
                    continue;
                }
                int depth=d<radius*.47?2:d<radius?1:0;
                List<FrontBlock> part=sections.get(j);
                for(int y=0;y>-depth;y--)put(part,i,v,y,"air");
                put(part,i,v,-depth,depth>1?"tuff":pick(s+2,5)<2?"mud":"coarse_dirt");
            }
        }
    }
}
