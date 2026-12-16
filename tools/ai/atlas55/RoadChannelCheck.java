package com.yourname.radaraddon.campaign.road;

/** Exercise actual waypoint design, interpolation and section writes across wet ground. */
public final class RoadChannelCheck {
    static final class River implements RoadTerrain, RoadGroundProbe {
        final int half, depth;
        River(int half, int depth) {this.half=half;this.depth=depth;}
        public int floor(int x,int z){return Math.abs(x)<=half ? 64-depth : 65;}
        public int surface(int x,int z){return Math.max(64,floor(x,z));}
        public boolean blocked(int x,int z){return false;}
        public int minY(){return -64;}
        public int maxY(){return 320;}
        public int classify(int x,int y,int z){
            return y<floor(x,z)?NATURAL:y<surface(x,z)?FLUID:AIR;
        }
    }

    static void test(int half,int depth,int step) {
        var r=new River(half,depth);
        var p=new RoadParams();
        var e=new RoadEdge();
        e.px=new int[1+512/step];
        e.pz=new int[e.px.length];
        for(int i=0;i<e.px.length;i++)e.px[i]=i*step-256;
        e.b=1;
        RoadProfile.design(e,new RoadHeights(r,step),p);
        var line=RoadCenterline.build(e,p);
        int[] deck={0}, underwater={0};
        RoadOps check=(x,y,z,op,lat)->{
            if(Math.abs(x)>half)return;
            if(op==RoadKind.OP_DECK)deck[0]++;
            if(y<=63 && op!=RoadKind.OP_CLEAR) {
                if(half<24 || lat>1 || op!=RoadKind.OP_PIER)
                    throw new AssertionError(half+" x="+x+" y="+y+" z="+z+" "+RoadKind.OP_NAMES[op]);
                underwater[0]++;
            }
        };
        for(int i=0;i<line.sections(RoadSection.SECTION);i++)
            if(!RoadSection.ops(line,i,p,r,5,check))throw new AssertionError("blocked");
        if(deck[0]==0)throw new AssertionError("no bridge");
        System.out.println("width="+(2*half+1)+" depth="+depth+" step="+step+" decks="+deck[0]+" under water="+underwater[0]);
    }

    public static void main(String[] args){
        for(int step:new int[]{1,4,8}){
            test(2,1,step);
            test(12,7,step);
            test(42,8,step);
        }
    }
}
