package com.yourname.radaraddon.campaign.city;

import java.util.Set;

/** Built inside an already accepted, levelled special lot. All coordinates, including
 * fins, cornices and the entry, are clipped to that lot. Profiles are persisted by seed. */
final class CityCivic {
    private CityCivic(){}
    private static final String[] NAMES={"议事厅","铸钢炉群","航运信号楼","交易所钟塔","山地瞭望台","矿井提升架",
            "温泉玻璃宫","谷物筒仓","炼化分馏塔","天文台","古城钟楼","展览大厦"};
    static int build(CityPlan p,Set<Long> cells,double cx,double cz,int floor,int face,int doorX,int doorZ){
        var reg=p.region;
        int serial=reg.signature;
        int top=switch(reg.role){
            case STEEL, OIL, PORT, RIDGE -> 37;
            case SPA, MINE, GRAIN -> 23;
            case NEW, CAPITAL -> 43;
            default -> 32;
        }+(serial%4)*2;
        boolean stacks=reg.role==CityRegion.Role.STEEL || reg.role==CityRegion.Role.OIL;
        String wall=reg.culture.facade,tile=reg.culture.tiles;
        String belt=reg.culture.dye+"_concrete";
        String rib="polished_deepslate",light="ochre_froglight[axis=y]";
        String glass="light_blue_stained_glass";
        var dir=CityAngled.STEP[face];
        p.emblem=NAMES[reg.role.ordinal()];
        p.markerX=(int)Math.floor(cx);p.markerZ=(int)Math.floor(cz);p.markerY=floor;
        for(long c:cells){
            int x=CityPlan.cellX(c),z=CityPlan.cellZ(c);
            int a=x-p.markerX,b=z-p.markerZ;
            int u=a*dir[1]-b*dir[0],v=a*dir[0]+b*dir[1];
            double r=Math.hypot(a,b);
            int m=Math.max(Math.abs(a),Math.abs(b));
            p.set(x,floor-1,z,"minecraft:stone_bricks");
            boolean door=x==doorX&&z==doorZ;
            for(int y=0;y<=top+5;y++){
                String id=null;
                boolean window=y%5>=1&&y%5<=3&&(Math.abs(u+v)%3!=0);
                if(y<6){
                    if(r<6.45&&r>4.6)id=y==5?rib:window?glass:wall;
                    if(y==0&&r<4.6&&m==3)id="polished_andesite";
                    if(y==4&&r<4.6&&m==2)id=light;
                    if(Math.abs(u)<=1&&v>1&&y<4)id=null;
                    if(door&&y<2){p.set(x,floor+y,z,CityLandmarks.door(face,y));continue;}
                }else if(y==6&&r<7.25)id=tile;
                else if(y<=top){
                    int h=y-7,j=top-y;
                    boolean corner=Math.abs(u)==Math.abs(v);
                    switch(reg.role){
                        case STEEL,OIL,GRAIN -> {
                            int spacing=reg.role==CityRegion.Role.GRAIN?2:3;
                            double d=Math.hypot(Math.abs(u)-spacing,Math.abs(v)-spacing);
                            int end=top-((u<0?1:0)+(v>0?2:0))*(reg.role==CityRegion.Role.GRAIN?1:3);
                            if(reg.role==CityRegion.Role.GRAIN){
                                if(d<=2.25)id=y>end-3?tile:h%8==0?rib:"smooth_sandstone";
                                if(y==top&&Math.abs(u)<=4&&Math.abs(v)<=1)id=rib;
                            }else if(y<=end&&d<=(h<10?2.3:1.47)){
                                id=y==end?rib:y>end-5?(h%2==0?"red_concrete":"white_concrete"):
                                      reg.role==CityRegion.Role.OIL?(h%5==0?belt:"iron_block"):"bricks";
                            }else if(y<top-9&&h%7==0&&m==4)id=rib;
                            else if(h==5&&Math.abs(u)==3&&Math.abs(v)<=3)id="waxed_copper_block";
                        }
                        case MINE -> {
                            int w=5-h/7;
                            if(m==w&&(corner||h%5==0||Math.abs(u)==h%5||Math.abs(v)==h%5))id=rib;
                            if(j<6&&Math.abs(u)<=1&&Math.abs(v)<=3){
                                double wheel=Math.hypot(v,j-3);
                                if(wheel>=2&&wheel<3.45||v==0||j==3)id="waxed_copper_block";
                            }
                        }
                        case SPA,COLLEGE,CAPITAL -> {
                            double rad=reg.role==CityRegion.Role.SPA?6.4:4.7;
                            if(j<9)rad=6.35*Math.sqrt(Math.max(0,1-Math.pow((9.-j)/9,2)))+.55;
                            if(r<=rad&&r>=rad-1.45)id=j<9?(u==0||v==0||corner?tile:reg.role==CityRegion.Role.SPA?glass:"waxed_oxidized_copper"):
                                h%5==4?rib:window?glass:wall;
                            if(j==9&&r<6.9||j==10&&r<5.5)id=j==9?tile:belt;
                        }
                        case PORT,RIDGE -> {
                            if(r<=(j<8?5.9:3.75))id=j==0||j==7?rib:j<6?(corner||v==0||u==0?rib:glass):
                                    reg.role==CityRegion.Role.PORT&&h%10<4?"red_concrete":wall;
                            if(j==3&&r<3)id=light;
                            if(j==6&&r<7.5)id=tile;
                        }
                        case NEW -> {
                            if(m<=(j<7?3:j<16?4:5))id=h%5==0?"white_concrete":corner?belt:glass;
                        }
                        default -> {
                            int w=j<8?1+j/2:4;
                            if(m<=w)id=j<8?tile:corner?rib:h%6==0?belt:window?glass:wall;
                            if(j>=9&&j<=13&&m==4){
                                int d=Math.abs(u)==4?v:u;
                                if(Math.abs(d)<=2)id=(j==11&&d<=0||d==0&&j>=11)?rib:light;
                            }
                        }
                    }
                }
                // A stack group has no central roof. Seat the beacon on the tallest flue.
                int cap=stacks?Math.max(Math.abs(u-3),Math.abs(v+3)):m;
                if(y>top&&cap==0 && reg.role!=CityRegion.Role.GRAIN){
                    id=y==top+5?light:y==top+3?belt:"polished_blackstone_wall";
                }
                if(y==top+1&&reg.role!=CityRegion.Role.GRAIN&&cap<=1)id=rib;
                if(y==top&&cap<2)id=tile;
                if(y>=1&&y<=4&&m==5&&v==-5&&Math.abs(u)<=3)
                    id=(serial&(1<<Math.min(5,u+3)))==0?tile:belt;
                if(id!=null)p.set(x,floor+y,z,"minecraft:"+id);
            }
        }
        return top+6;
    }

    static void signs(CityPlan plan){
        if(plan.region==null)return;
        int ordinal=0;
        for(var st:plan.streets){
            if(ordinal>=Math.min(22,2+plan.radius/30))break;
            for(int i=12;i<st.n()-10;i+=7){
                double norm=Math.hypot(st.dx[i],st.dz[i]);
                if(norm<.1)continue;
                int side=ordinal%2==0?1:-1;
                int w=st.kind==0?9:7;
                int x=(int)Math.round(st.x[i]-side*w*st.dz[i]/norm);
                int z=(int)Math.round(st.z[i]+side*w*st.dx[i]/norm);
                long c=CityPlan.cell(x,z);
                Integer g=plan.street.get(c);
                if(g==null||plan.streetKind.getOrDefault(c,0)!=1||plan.bridge.contains(c)||plan.rail.contains(c))continue;
                boolean free=true;
                for(int y=1;y<=4;y++){
                    String s=plan.get(x,g+y,z);
                    if(s!=null&&!s.equals(CityPlan.AIR))free=false;
                }
                if(!free)continue;
                int rot=Math.floorMod((int)Math.round(8*Math.atan2(-side*st.dz[i],-side*st.dx[i])/Math.PI),16);
                plan.set(x,g+1,z,"minecraft:"+plan.region.culture.dye+"_concrete");
                plan.set(x,g+2,z,"minecraft:spruce_sign[rotation="+rot+",waterlogged=false]");
                String route=st.kind==0?"中央大道":plan.region.age==CityRegion.Age.EARLY?"老街":plan.region.culture.label+"路";
                plan.signs.put(CityPlan.pack(x,g+2,z),new String[]{plan.region.culture.label,plan.region.role.label,
                        route+" "+(++ordinal),plan.emblem});
                break;
            }
        }
    }
}
