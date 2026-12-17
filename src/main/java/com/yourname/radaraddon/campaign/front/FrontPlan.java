package com.yourname.radaraddon.campaign.front;

import java.util.ArrayList;
import java.util.List;

/** A world-anchored, layered voxel plan. k runs along the map edge and r measures
 * signed distance into one district. Different ages never claim the same column. */
public final class FrontPlan {
    private final FrontEdge e;
    private final long seed,field;
    private final int base,side,stage,first,last;
    private final int[] body=new int[32],house=new int[32];
    private final List<List<FrontBlock>> parts=new ArrayList<>(20);
    private static final int WIDTH=80;
    private final byte[] area=new byte[32*WIDTH];
    private static final byte SPUR=1, LIP=2, DIRT=3, WIRE=4, WOOD=5, PIT=6;
    private int courtX,courtZ;
    private final int shift;
    private final FrontDepth depth;

    private FrontPlan(FrontEdge edge,int index,int side,int stage) {
        this.e=edge; this.side=side; this.stage=stage;
        base=32*index;
        shift=FrontDepth.offset(edge,0)-20;
        seed=edge.key(index,side,0);
        field=FrontEdge.mix(edge.seed()+side*7141L);
        int width=11+pick(seed+89,12);
        first=pick(seed+57,33-width);
        last=first+width;
        for(int i=0;i<20;i++)parts.add(new ArrayList<>());
        for(int i=0;i<32;i++){
            body[i]=line(base+i);
            house[i]=100;
        }
        // Push the foot of the building up to the first free column behind the
        // whole bend. The axis is fixed even on a strip whose first pass is short.
        int best=Integer.MAX_VALUE;
        for(int anchor=7;anchor<=24;anchor++){
            int rim=body[anchor]+width(anchor)+1, front=rim;
            int origin=e.at(base+anchor);
            for(int i=anchor-6;i<=anchor+6;i++)
                front=Math.max(front,body[i]+width(i)+1+side*(e.at(base+i)-origin));
            int score=(front-rim)*8+pick(seed+anchor*719L,12);
            if(score<best) {
                best=score;
                courtX=anchor;
                courtZ=origin+side*(front+7);
            }
        }
        for(int i=courtX-6;i<=courtX+6;i++)house[i]=(courtZ-e.at(base+i))*side;
        depth=new FrontDepth(e,base,side,field,courtX);
    }

    public static List<FrontPiece> strip(FrontEdge edge,int strip,int side,int stage) {
        if(stage<1 || strip*32<edge.lo() || strip*32+32>edge.hi())return List.of();
        var plan=new FrontPlan(edge,strip,side,stage);
        List<FrontPiece> out=plan.build(strip);
        for(int band=1;band<BANDS;band++)if(enabled(band,stage))out.addAll(plan.depth.parts(band));
        return out;
    }

    public static final int BANDS=6;

    public static int firstStage(int band){
        return switch(band){
            case 0 -> 1;
            case 1,3,5 -> 2;
            case 2,4 -> 3;
            default -> Integer.MAX_VALUE;
        };
    }

    public static boolean enabled(int band,int stage){return stage>=firstStage(band);}

    public static int bandFor(int part){
        if(part<0 || part>51)return -1;
        if(part<20)return 0;
        if(part<25)return -1; // legacy seals
        if(part<33)return 1+(part-25)/4;
        return 3+(part-33)/8;
    }

    /** Server work is split by distance, so a missing chunk on the far side
     * never delays a piece in the player's own loaded area. */
    public static List<FrontPiece> band(FrontEdge edge,int strip,int side,int stage,int band){
        if(!enabled(band,stage) || strip*32<edge.lo() || strip*32+32>edge.hi())return List.of();
        var plan=new FrontPlan(edge,strip,side,stage);
        return band==0?plan.build(strip):plan.depth.parts(band);
    }

    /** Representative column for scheduling. An edge can be many unloaded chunks
     * away from an already visible outer lane. No chunk ticket is needed here. */
    public static int focus(FrontEdge edge,int k,int side,int band){
        if(band<3)return center(edge,k,side,band);
        if(band==5)return edge.at(k)+side*(FrontDepth.offset(edge,0)-20)/2;
        return Math.floorDiv(center(edge,k,side,band-3)+center(edge,k,side,band-2),2);
    }

    /** Ordered world major/minor coordinates from the front to the second line. */
    public static List<int[]> relief(FrontEdge edge,int strip,int side){
        return new FrontPlan(edge,strip,side,2).depth.link(0).path();
    }

    public static int center(FrontEdge edge,int k,int side,int lane) {
        long field=FrontEdge.mix(edge.seed()+side*7141L);
        return edge.at(k)+side*FrontDepth.distance(edge,field,k,lane);
    }

    /** Ordered floor samples from the established channel centre through its
     * opening to the last board outside the doorway. The survey checks these
     * against live blocks, regardless of which earlier jobs were skipped. */
    public static List<FrontBlock> approach(FrontEdge edge,int strip,int side) {
        var plan=new FrontPlan(edge,strip,side,2);
        int i=plan.courtX,k=plan.base+i;
        List<FrontBlock> path=new ArrayList<>();
        for(int r=plan.body[i];r<=plan.house[i]-7;r++){
            int m=edge.at(k)+side*(r+plan.shift);
            path.add(new FrontBlock(edge.x(k,m),-2,edge.z(k,m),plan.board(r)));
        }
        return path;
    }

    private String board(int r){return (r-body[courtX])%4==1?"dark_oak_planks":"spruce_planks";}
    private boolean approach(int i,int r){return i==courtX && r>=body[i] && r<=house[i]-7;}

    /** The floor is one below this datum. Limit cuts to two blocks in the room,
     * with up to two extra steps in the uncovered ends of the passage. */
    public static int foundation(int min,int max,int entrance,int exit) {
        if(max-min>3)return Integer.MIN_VALUE;
        int low=Math.max(max-1, Math.max(entrance,exit)-2);
        int high=Math.min(min+2, Math.min(entrance,exit)+4);
        if(low>high)return Integer.MIN_VALUE;
        return Math.max(low,Math.min(high,min+(max-min+1)/2));
    }

    /** Local +Z faces the town. Only the two open-air columns at either end can move. */
    public static int passageFloor(int base,int entrance,int exit,int z) {
        if(Math.abs(z)<=4)return base-1;
        int outside=z<0?entrance:exit, distance=7-Math.abs(z);
        return Math.max(outside-distance,Math.min(outside+distance,base-1));
    }

    private List<FrontPiece> build(int index){
        FrontRole role=FrontRole.of(index);
        int houseAge=role==FrontRole.LIGHT?3:4;
        if(stage>=2){
            branches();
            trimBranches();
            wire();
            pits();
        }
        for(int i=0;i<32;i++) {
            boolean early=i>=first && i<last;
            if(!early && stage==1)continue;
            int part=i/8+(early?0:4);
            int w=width(i);
            for(int r=body[i]-w-1;r<=body[i]+w+1;r++){
                int offset=r-body[i];
                boolean rim=Math.abs(offset)>w;
                if(rim && offset>0 && (i==courtX || depth.open(i) || !early && get(i,r+1)==SPUR))rim=false;
                boolean path=offset==0;
                ditch(i,r,part,rim,path,(i==first || i==last-1) && offset==-w);
            }
        }
        if(stage>=2){
            // The extension meets the first work at an opening already present in its parapet.
            // A few broken boards cross open gaps. Debris thins out toward unbroken grass.
            for(int i=0;i<32;i++)for(int r=1;r<=54;r++) {
                if(Math.abs(r-body[i])<=width(i)+1 || Math.abs(r-house[i])<=6)continue;
                if(i==courtX && r>house[i]+6 && r<=house[i]+8)continue;
                if(depth.reserved(i,r+shift))continue;
                long s=hash(i,r);
                int kind=get(i,r);
                int part=8+i/8;
                if(kind==SPUR)ditch(i,r,part,false,pick(s,4)==0,false);
                else if(kind==LIP)ditch(i,r,part,true,false,false);
                else if(kind==PIT) {
                    int depth=1;
                    if(get(i+1,r)==PIT && get(i-1,r)==PIT && get(i,r+1)==PIT && get(i,r-1)==PIT)
                        depth=pick(s,7)==0?3:2;
                    for(int y=0;y>-depth;y--)put(i,r,y,"air",15);
                    put(i,r,-depth,depth>1?pick(s,3)==0?"tuff":"mud":earth(i,r),15);
                }else if(kind==WOOD || kind==WIRE) {
                    int segment=13+i/16;
                    put(i,r,0,"packed_mud",segment);
                    if(kind==WOOD){
                        put(i,r,1,"dark_oak_fence",segment);
                        if(pick(s,5)==0)put(i,r,2,"dark_oak_fence",segment);
                    }else{
                        put(i,r,1,pick(s+3,6)==0?"cobweb":bars(i,r),segment);
                    }
                } else {
                    double churn=.88-.032*Math.abs(r-body[i]);
                    double patch=wave(base+i,r,10,field-77);
                    double fleck=wave(base+i,r,4,field+35);
                    double unrest=churn+.66*patch+.16*fleck+pick(s+40,100)*.002;
                    if(kind==DIRT || unrest>1.02) {
                        int group=i<8?12:16+i/8;
                        put(i,r,0,unrest>1.44 && pick(s+1,4)>0?"mud":earth(i,r),group);
                        if(pick(s,70)==0)put(i,r,1,"spruce_slab",group);
                    }
                }
            }
        }
        FrontPost post=null;
        if(stage>=houseAge){
            int q=e.alongX()?(side>0?0:2):(side>0?3:1);
            post=new FrontPost(e.x(base+courtX,courtZ+side*shift),FrontShelter.postHeight(role),e.z(base+courtX,courtZ+side*shift),role);
            for(var b:FrontShelter.design(houseAge,seed,role)){
                int x=b.x(),z=b.z();
                for(int j=0;j<q;j++){int t=x;x=-z;z=t;}
                String state=b.state();
                if(side==e.home())state=switch(state){
                    case "red_wool" -> "blue_wool";
                    case "yellow_wool" -> "white_wool";
                    default -> state;
                };
                parts.get(16).add(new FrontBlock(post.x()+x,b.y(),post.z()+z,rotate(state,q)));
            }
        }
        List<FrontPiece> out=new ArrayList<>(20);
        for(int i=0;i<20;i++)if(!parts.get(i).isEmpty())
            out.add(new FrontPiece(i,i<4?1:i==16?houseAge:2,i==16,parts.get(i),i==16?post:null));
        return out;
    }

    // Piecewise slopes with independent long and short waves. Equal world positions
    // have equal values across negative coordinates and strip boundaries.
    private int line(int k){
        return FrontDepth.distance(e,field,k,0)-shift;
    }
    private int width(int i){return FrontDepth.width(field,base+i,0);}
    static double wave(int x,int z,int span,long salt){
        int u=Math.floorDiv(x,span),v=Math.floorDiv(z,span);
        long k=salt+u*17669L+v*48193L;
        double tx=Math.floorMod(x,span)/(double)span,tz=Math.floorMod(z,span)/(double)span;
        return ((1-tz)*((1-tx)*pick(k,101)+tx*pick(k+17669,101))
               +tz*((1-tx)*pick(k+48193,101)+tx*pick(k+65862,101)))*.01;
    }
    private long hash(int i,int r){return field+(long)(base+i)*61667+r*46559L;}
    private void put(int i,int r,int y,String state,int part){
        int k=base+i,m=e.at(k)+(r+shift)*side;
        parts.get(part).add(new FrontBlock(e.x(k,m),y,e.z(k,m),state));
    }
    private byte get(int i,int r){return i<0||i>=32||r<=0||r>=WIDTH?0:area[i*WIDTH+r];}
    private void mark(int i,int r,byte val){
        if(i<0||i>=32||r<1||r>=WIDTH)return;
        int j=i*WIDTH+r;
        if(area[j]==0 || val==SPUR || (val==LIP && area[j]==DIRT)
              || (val>=WIRE && area[j]==DIRT))area[j]=val;
    }
    private String earth(int i,int r){
        double v=wave(base+i,r,7,field+227)*.76+wave(base+i,r,3,field-196)*.24;
        if(v<.245)return "gravel";
        if(v<.35)return "packed_mud";
        if(v<.54)return "coarse_dirt";
        if(v<.68)return "rooted_dirt";
        return "mud";
    }
    private boolean branchCell(int i,int r) {
        return i>=0 && i<32 && r>0 && r<WIDTH && get(i,r)==SPUR
            && r>body[i]+width(i)+1 && Math.abs(r-house[i])>6 && !depth.reserved(i,r+shift)
            && !(i==courtX && r>house[i]+6 && r<=house[i]+8);
    }
    private void trimBranches(){
        // A bend or a reserved building footprint may sever a side hollow. Keep only
        // the part reachable through an opening without crossing another strip.
        int[] pending=new int[area.length];
        boolean[] kept=new boolean[area.length];
        int head=0,end=0;
        for(int i=0;i<32;i++)if(i==courtX||i<first||i>=last){
            int r=body[i]+width(i)+2;
            if(branchCell(i,r)) {pending[end++]=i*WIDTH+r;kept[i*WIDTH+r]=true;}
        }
        while(head<end) {
            int index=pending[head++], i=index/WIDTH,r=index%WIDTH;
            for(int dir=0;dir<4;dir++){
                int j=dir==0?i-1:dir==1?i+1:i;
                int b=r+(dir==2?-1:dir==3?1:0)+side*(e.at(base+i)-e.at(base+j));
                int at=j*WIDTH+b;
                if(branchCell(j,b)&&!kept[at]){kept[at]=true;pending[end++]=at;}
            }
        }
        for(int i=0;i<area.length;i++)if(area[i]==SPUR && !kept[i])area[i]=DIRT;
    }
    private void ditch(int i,int r,int part,boolean rim,boolean path,boolean step){
        long s=hash(i,r);
        boolean post=pick(s,6)==0;
        if(rim){
            put(i,r,-1,post?"stripped_spruce_log":"spruce_planks",part);
            put(i,r,0,post?"spruce_log":pick(s,4)==0?"dark_oak_planks":"packed_mud",part);
            if(post || pick(s+30,7)<4)put(i,r,1,post?"spruce_log":pick(s+33,5)==0?"sandstone_slab":"mud_brick_slab",part);
        }else{
            put(i,r,0,"air",part);
            if(!step)put(i,r,-1,"air",part);
            put(i,r,step?-1:-2,approach(i,r)?board(r):path&&pick(s,7)<6?"spruce_planks":earth(i,r),part);
        }
    }
    private void branch(int from,int depth,int to,int end,int radius) {
        int steps=Math.max(1,Math.max(Math.abs(to-from),Math.abs(end-depth)));
        for(int j=0;j<=steps;j++) {
            int k=from+Math.round((to-from)*j/(float)steps), r=depth+Math.round((end-depth)*j/(float)steps);
            for(int x=-radius-2;x<=radius+2;x++)for(int y=-radius-2;y<=radius+2;y++) {
                double d=Math.hypot(x,y);
                if(d<radius+.6)mark(k+x,r+y,SPUR);
                else if(d<radius+1.65)mark(k+x,r+y,LIP);
                else if(d<radius+2.4)mark(k+x,r+y,DIRT);
            }
        }
    }
    private void branches(){
        int i=first<8?Math.min(30,last+1):first-2;
        int j=6+pick(seed+947,20), r=body[i]+7+pick(seed+765,8);
        int tip=5+pick(seed+234,22);
        if(pick(seed+92,6)!=0){
            branch(i,body[i]+1,i,body[i]+5,1);
            branch(i,body[i]+5,j,r,1);
            branch(j,r,tip,r+pick(seed+872,11)-3,1);
            branch(j,r,j,r,2+pick(seed+532,2));
            if(pick(seed+392,4)<2){
                int u=3+pick(seed+66,26);
                branch(j,r,u,r+7,1);
                if(pick(seed+698,3)==0)branch(u,r+7,tip,r,1);
            }
        }
        // A sloping map edge can leave a short gap even on a tightly fitted pad.
        int rim=body[courtX]+width(courtX)+1;
        if(house[courtX]-7>rim)branch(courtX,rim,courtX,house[courtX]-7,0);
        // Tracks fan out and fade at different distances from each exit.
        int length=6+pick(seed+770,10), turn=pick(seed+771,9)-4;
        for(int a=0;a<=length;a++)for(int b=-2;b<=2;b++){
            int track=courtX+b+Math.round(a*turn/(float)length);
            if(pick(seed+a*7+b,8)>Math.abs(b)+3*a/length)
                mark(track,house[courtX]+7+a+side*(e.at(base+courtX)-e.at(base+track)),DIRT);
        }
    }
    private void pits(){
        int count=1+pick(seed+519,4);
        for(int n=0;n<count;n++){
            int reach=1+pick(seed+n*137+304,4), k=reach+pick(seed+n*19+4,32-2*reach);
            int r=n==0?4+pick(seed+931,4):2+pick(seed+n*27+915,26);
            for(int i=-reach-2;i<=reach+2;i++)for(int j=-reach-2;j<=reach+2;j++){
                double d=Math.hypot(i,j*1.12)+pick(seed+31*i+j,8)*.09;
                boolean close=false;
                for(int du=-1;du<=1;du++)for(int dv=-1;dv<=1;dv++){
                    int kind=get(k+i+du,r+j+dv);
                    if(kind==WIRE||kind==WOOD)close=true;
                }
                if(!close && d<reach+.26)mark(k+i,r+j,PIT);
                else if(d<reach+1.98)mark(k+i,r+j,DIRT);
            }
        }
    }
    private void wire(){
        for(int j=0;j<2;j++){
            if(pick(seed+415+j,5)==0)continue;
            int from=j*16+pick(seed+j,6), n=Math.min((j+1)*16-from,6+pick(seed+73+j,8));
            int r0=6+pick(seed+230+j,5);
            for(int a=0;a<n;a++){
                int k=from+a, r=Math.min(body[k]-4,r0+(a>=n/2?1:0));
                if(a>0) {
                    int previous=Math.min(body[k-1]-4,r0+(a-1>=n/2?1:0));
                    int delta=e.at(base+k)-e.at(base+k-1), stop=previous-side*delta;
                    for(int b=stop;b!=r;b+=Integer.signum(r-stop))mark(k,b,WIRE);
                }
                mark(k,r,a%5==0||a==n-1?WOOD:WIRE);
            }
        }
    }
    private String bars(int i,int r){
        String[] dirs={"west","east","north","south"};
        StringBuilder state=new StringBuilder();
        for(int j=0;j<4;j++){
            int dx=j==0?-1:j==1?1:0,dz=j==2?-1:j==3?1:0;
            int k=i+e.major(dx,dz);
            int b=r+side*(e.at(base+i)+e.minor(dx,dz)-e.at(base+k));
            byte kind=get(k,b);
            if(kind==WIRE||kind==WOOD){
                if(state.length()>0)state.append(',');
                state.append(dirs[j]).append("=true");
            }
        }
        return state.length()==0?"iron_bars":"iron_bars["+state+"]";
    }

    private static String rotate(String state,int turns) {
        if (turns==0 || !state.contains("[")) return state;
        String[] compass={"north","east","south","west"};
        for(int i=0;i<4;i++) {
            String f="facing="+compass[i];
            if(state.contains(f))return state.replace(f,"facing="+compass[(i+turns)&3]);
        }
        if ((turns&1)==0) return state;
        return state.contains("axis=x")?state.replace("axis=x","axis=z"):state.replace("axis=z","axis=x");
    }

    static int pick(long seed,int count) {return Math.floorMod(FrontEdge.mix(seed),count);}
}
