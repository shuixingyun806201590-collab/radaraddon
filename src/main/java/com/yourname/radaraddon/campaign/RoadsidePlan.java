package com.yourname.radaraddon.campaign;

import java.util.ArrayList;
import java.util.List;

/** A roadside lane, in local coordinates. The first occupied column faces the shoulder.
 * Each pad has its own floor at the entrance. No grading a whole hillside to one level. */
final class RoadsidePlan {
    static final int TOWN=0, VILLAGE=1, FARM=2, INN=3;
    static final String[] NAMES={"路口小镇","田园村","果园农庄","路边旅店"};
    static final int HOUSE=0, SHOP=1, BARN=2, HALL=3, ORCHARD=4, LODGE=5, MARKET=6, WELL=7;
    final boolean fair;
    final long seed;
    final int type, length;
    final List<RoadsidePlot> plots=new ArrayList<>();

    RoadsidePlan(long seed) {
        this.seed=seed;
        java.util.Random r=new java.util.Random(seed);
        int pick=r.nextInt(100);
        type=pick<14 ? TOWN : pick<47 ? VILLAGE : pick<81 ? FARM : INN;
        // Stable separate draw so ordinary lanes retain their previous buildings.
        fair=(type==TOWN || type==INN) && new java.util.Random(seed ^ 0xbb67ae8584caa73bL).nextInt(5)==0;
        int rows=switch(type){ case TOWN -> 5; case VILLAGE -> 3; case FARM -> 2; default -> 1; };
        length=19+(rows-1)*14;
        int flip=r.nextBoolean()?1:-1;
        for(int row=0;row<rows;row++) for(int side:new int[]{flip,-flip}) {
            int use=switch(type) {
                case TOWN -> row==2 && side==flip ? HALL : row==0 || row==2 ? SHOP :
                        row==4 && side!=flip ? BARN : HOUSE;
                case VILLAGE -> row==2 ? (side==flip?BARN:ORCHARD) : row==0 && side==flip?SHOP:HOUSE;
                case FARM -> row==0 ? (side==flip?HOUSE:BARN) : ORCHARD;
                default -> side==flip ? LODGE : ORCHARD;
            };
            int width=use==HOUSE ? 3+r.nextInt(2) : 4;
            int depth=use==ORCHARD ? 12 : 7+r.nextInt(3);
            int floors=use==LODGE || use==HALL || type==TOWN && use!=BARN && r.nextBoolean()?2:1;
            if(fair && type==TOWN && row==2 && side!=flip) {use=MARKET; depth=9; floors=1;}
            if(fair && type==INN && side!=flip) {use=WELL; depth=9; floors=1;}
            plots.add(new RoadsidePlot(side,14+row*14,use,width,depth,floors,r.nextInt(4)));
        }
    }

    /** Twin stalls or a covered village well. Every block stays in its surveyed plot.
     * A waterlogged slab makes the trough self-contained even with a stepped lane. */
    private static String[] square(RoadsidePlot p,int u,int v) {
        int a=Math.abs(u), b=Math.abs(v-4);
        String[] col=new String[8];
        col[0]=(a==4||b==4)?"stone_bricks":(a+b)%2==0?"andesite":"polished_andesite";
        if(p.use()==WELL) {
            if(a==0&&b==0) col[1]="stone_brick_slab[type=bottom,waterlogged=true]";
            else if(a<=1&&b<=1) col[1]="mossy_stone_bricks";
            if(a==1&&b==1) col[2]=col[3]=col[4]="stripped_spruce_log";
            if(a<=2&&b<=2) col[7-Math.max(a,b)]="deepslate_tiles";
            if(a<=1&&b<=1) col[4]="spruce_planks";
            if(a==0&&b==0) {col[2]="chain";col[3]="ochre_froglight";}
            if(a==3&&b==3) {col[0]="rooted_dirt";col[1]="flowering_azalea";}
            if(a==0&&v==7) col[1]="spruce_slab";
        } else {
            if(a>=1 && b<=3) col[a==2||a==3?5:4]=b%2==0?"white_wool":u<0?"yellow_wool":"cyan_wool";
            if(a>=2&&b==3) col[3]="spruce_planks";
            if((a==2||a==4)&&b==3) col[1]=col[2]="stripped_spruce_log";
            if(a==2&&b<=2) {
                col[1]="spruce_planks";
                if(b!=1) col[2]=u<0?"pumpkin":b==0?"hay_block":"melon";
            }
            if(a==3&&b==0) col[4]="ochre_froglight";
        }
        return col;
    }

    /** Returns a column from the paved floor up. Empty space is checked as part of the survey. */
    static String[] column(RoadsidePlot p,int u,int v) {
        if(p.use()==MARKET || p.use()==WELL) return square(p,u,v);
        if(p.use()==ORCHARD) {
            if((Math.abs(u)==2 && (v==2 || v==7))) return new String[]{"grass_block","oak_log","oak_log","oak_log","oak_leaves[persistent=true]","oak_leaves[persistent=true]"};
            if(Math.abs(Math.abs(u)-2)<=1 && (Math.abs(v-2)<=1 || Math.abs(v-7)<=1))
                return new String[]{"grass_block",null,null,"oak_leaves[persistent=true]","oak_leaves[persistent=true]"};
            if(Math.abs(u)==4 || v==p.depth()-1) return new String[]{"grass_block","spruce_leaves[persistent=true]"};
            if(u==0 && v%4==2) return new String[]{"coarse_dirt","pumpkin"};
            return new String[]{"grass_block",null};
        }
        int w=p.width(), last=p.depth()-1;
        boolean end=v==0 || v==last, wall=end || Math.abs(u)==w;
        boolean barn=p.use()==BARN, hall=p.use()==HALL, shop=p.use()==SHOP || p.use()==LODGE;
        String body=hall?"stone_bricks":barn?"spruce_planks":switch(p.shade()){
            case 0 -> "bricks"; case 1 -> "calcite"; case 2 -> "smooth_sandstone"; default -> "white_terracotta";};
        int eaves=4*p.floors()+1, top=eaves+w-Math.abs(u);
        boolean chimney=u==w-1 && v==last-1 && !barn;
        boolean tower=hall && v<=2 && Math.abs(u)<=1;
        String[] col=new String[tower?eaves+w+6:chimney?eaves+w+2:top+1];
        col[0]=barn?"spruce_planks":"stone_bricks";
        for(int y=1;y<eaves;y++){
            int level=(y-1)%4;
            if(wall){
                boolean open=v==0 && Math.abs(u)<=(barn?1:0) && y<=(barn?3:2);
                boolean window=end ? Math.abs(u)==2 || shop && Math.abs(u)==1 : v%3==2;
                if(open)continue;
                col[y]=end && Math.abs(u)==w ? "dark_oak_log" :
                        level==3 ? "dark_oak_planks" :
                        window && (level==1||level==2) ? (barn?"spruce_trapdoor[half=top]":"glass") : body;
                if(shop && v==0 && y==3 && Math.abs(u)<w)
                    col[y]=u%2==0?"red_terracotta":"white_terracotta";
            } else if(level==3) {
                boolean opening=p.floors()==2 && y==4 && u==1-w && v==last-1;
                if(!opening) col[y]=u==0 && v==last/2 ? "ochre_froglight":"oak_planks";
            } else if(p.floors()==2 && u==1-w && v==last-1 && y<=5) {
                // Ladder on a solid gable, facing into the room.
                col[y]="ladder";
            } else if(level==0 && u==w-1 && v==2) col[y]=barn?"hay_block":"bookshelf";
            else if(level==0 && u==w-1 && v==3) col[y]="oak_planks";
        }
        if(end)for(int y=eaves;y<top;y++)col[y]=body;
        col[top]=barn || p.shade()%2==0 ? "deepslate_tiles":"bricks";
        if(chimney)for(int y=eaves;y<col.length;y++)col[y]="bricks";
        if(tower)for(int y=eaves;y<col.length;y++)col[y]=y==col.length-1?"polished_deepslate":
                y==col.length-3 && (u==0 || v==1)?"ochre_froglight":"stone_bricks";
        return col;
    }
}
