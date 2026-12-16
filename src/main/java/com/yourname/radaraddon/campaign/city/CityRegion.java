package com.yourname.radaraddon.campaign.city;

import static com.yourname.radaraddon.campaign.city.CityDistricts.District;

/** V55: the province is the older name pool. Climate, relief and transport give towns
 * within one province different industries, building materials and growth patterns. */
public final class CityRegion {
    public enum Culture {
        NORTH("北境",0,5,0,0,4,0,2,"bricks","deepslate_tiles","blue"),
        PRAIRIE("西原",4,6,3,3,7,1,1,"smooth_sandstone","bricks","yellow"),
        FOUNDRY("东部煤带",5,7,1,1,5,2,2,"red_nether_bricks","polished_blackstone_bricks","red"),
        COAST("南岸",3,4,2,3,6,1,2,"calcite","bricks","cyan"),
        PLATEAU("石原",6,4,3,1,3,2,0,"stone_bricks","polished_blackstone_bricks","purple"),
        DELTA("水乡",1,8,0,0,0,0,1,"bricks","dark_prismarine","light_blue"),
        DRY("旱谷",2,4,2,3,8,1,3,"smooth_sandstone","cut_sandstone","orange"),
        ALPINE("山地",6,0,3,0,4,2,0,"spruce_planks","deepslate_tiles","green");
        final int a,b,wall,roof,gable,street,tree;
        public final String label;
        final String facade,tiles,dye;
        Culture(String label,int a,int b,int wall,int roof,int gable,int street,int tree,String facade,String tiles,String dye){
            this.label=label;this.a=a;this.b=b;this.wall=wall;this.roof=roof;this.gable=gable;this.street=street;
            this.tree=tree;this.facade=facade;this.tiles=tiles;this.dye=dye;
        }
    }
    public enum Role {
        CAPITAL("首府"),STEEL("钢铁城"),PORT("海港"),TRADE("河埠商都"),RIDGE("山城"),MINE("矿城"),
        SPA("疗养城"),GRAIN("粮食中心"),OIL("石油城"),COLLEGE("大学城"),OLD("古城"),NEW("新城");
        public final String label;
        Role(String name){label=name;}
    }
    public enum Shape {
        TWIN("双中心"),STRIP("沿轴带状"),ISLAND("群岛"),VALLEY("山谷"),CLUSTERS("多中心"),
        CAPE("半岛"),DIVIDED("新旧双城"),LAKE("环湖");
        public final String label;
        Shape(String name){label=name;}
    }
    public enum Age {
        EARLY("古镇延伸"),STEAM("工业扩张"),BOOM("新区扩张"),RENEW("旧区改造"),DECLINE("产业衰退");
        public final String label;
        Age(String name){label=name;}
    }
    public final Culture culture;
    public final Role role;
    public final Shape shape;
    public final Age age;
    public final int signature;
    final int gap;
    private final double phase;
    private final int scale;
    CityRegion(CityParams p,CityTerrain t,int x,int z,int province,int relief,boolean sea,boolean river,int kind,long seed){
        scale=p.radius;
        long k=CitySites.mix(seed,x,z);
        int q=Math.floorMod(k,100);
        int climate=p.climate;
        int wet=0,contacts=0,fall=0;
        double sideX=0,sideZ=0;
        boolean last=false,first=false;
        for(int i=0;i<32;i++){
            double a=i*Math.PI/16;
            int dx=(int)Math.round(.68*scale*Math.cos(a)), dz=(int)Math.round(.68*scale*Math.sin(a));
            boolean water=t.wet(x+dx,z+dz);
            if(water){wet++;sideX+=dx;sideZ+=dz;}
            if(i==0) first=water;
            else if(last!=water)contacts++;
            last=water;
            if(!water && t.ground(x+dx,z+dz)>94)fall++;
        }
        if(last!=first)contacts++;
        boolean cold=climate==CityNature.SNOWY||climate==CityNature.TAIGA;
        boolean dry=climate==CityNature.BADLANDS||climate==CityNature.DESERT;
        boolean high=fall>=12||climate==CityNature.HIGHLAND;
        culture=cold?Culture.NORTH:dry?Culture.DRY:
                relief>22?Culture.ALPINE:high?Culture.PLATEAU:river||climate==CityNature.SWAMP?Culture.DELTA:
                sea?Culture.COAST:kind==CityIdentity.INDUSTRY||province==3?Culture.FOUNDRY:Culture.PRAIRIE;
        role=p.capital?Role.CAPITAL:
                sea&&!river?(q<15?Role.SPA:q<25?Role.COLLEGE:q<35?Role.NEW:
                        q>=78&&kind==CityIdentity.INDUSTRY?(dry?Role.OIL:Role.STEEL):Role.PORT):
                kind==CityIdentity.INDUSTRY?(dry?Role.OIL:high?Role.MINE:Role.STEEL):
                river?(q<17?Role.COLLEGE:Role.TRADE):
                relief>18?(q<44?Role.MINE:Role.RIDGE):
                dry?(q<45?Role.OIL:Role.OLD):
                high?Role.MINE: q<13?Role.COLLEGE:q<24?Role.NEW:q<38?Role.OLD:
                culture==Culture.FOUNDRY?Role.STEEL:cold?Role.SPA:Role.GRAIN;
        shape=contacts>=6?Shape.ISLAND:wet>=16?Shape.CAPE:
                river?(contacts>=4?Shape.TWIN:Shape.LAKE):sea?(q<25?Shape.DIVIDED:q>=78?Shape.CLUSTERS:Shape.STRIP):
                relief>18?Shape.VALLEY:high?Shape.CLUSTERS:
                switch((int)(k>>>10)&3){case 0 -> Shape.DIVIDED;case 1 -> Shape.STRIP;case 2 -> Shape.TWIN;default -> Shape.CLUSTERS;};
        age=role==Role.OLD?Age.EARLY:role==Role.NEW?Age.BOOM:role==Role.STEEL||role==Role.MINE?
                (((k>>>6)&3)==0?Age.DECLINE:Age.STEAM):Age.values()[(int)((k>>>12)%5)];
        // Each campaign slot has a distinct six-bit crest over the entrance.
        signature=p.citySlot<0?(int)(k>>>23)&63:(p.citySlot*29+7)&63;
        phase=wet>0?Math.atan2(sideZ,sideX):((k>>>15)&7)*Math.PI/4;
        gap=switch(role){case STEEL,MINE,OIL,NEW -> 54;case GRAIN,SPA,COLLEGE -> 50;case OLD,TRADE -> 40;default -> 44;};
    }

    public String description(){return culture.label+" · "+role.label+" · "+shape.label+" · "+age.label;}
    double radius(double dx,double dz,double axis,double old){
        if(Double.isNaN(axis))axis=phase;
        double a=Math.atan2(dz,dx);
        double v=Math.sin(a-axis);
        double q=switch(shape){
            case TWIN -> .79+.21*Math.cos(2*(a-phase));
            case STRIP -> 1-.47*v*v;
            case ISLAND -> .82+.17*Math.cos(4*a+phase);
            case VALLEY -> 1-.49*Math.abs(v)+.05*Math.sin(3*a+phase);
            case CLUSTERS -> .82+.18*Math.cos(3*(a-phase));
            case CAPE -> .81-.16*Math.cos(a-phase)+.10*Math.sin(2*a);
            case DIVIDED -> .8+.19*Math.cos(a-phase);
            case LAKE -> .85-.13*Math.cos(2*(a-phase));
        };
        return Math.min(old,scale*Math.max(.50,q+.035*Math.sin(7*a+phase)));
    }
    District quarter(District base,int dx,int dz){
        if(base==District.QUAY||base==District.WORKS||base==District.BANK||base==District.STATION)return base;
        double u=(dx*Math.cos(phase)+dz*Math.sin(phase))/scale;
        double v=(dz*Math.cos(phase)-dx*Math.sin(phase))/scale;
        double r=Math.hypot(u,v);
        if(shape==Shape.TWIN && Math.hypot(Math.abs(u)-.49,v)<.18)return District.CENTRE;
        if(shape==Shape.CLUSTERS && Math.abs(r-.56)<.13 && Math.cos(3*Math.atan2(v,u))>.78)return District.CENTRE;
        if(r<.18)return base;
        if(shape==Shape.DIVIDED)return u<-.1?District.OLD:u>.15?District.MODERN:base;
        if((role==Role.STEEL||role==Role.OIL||role==Role.MINE)&&v>.26)return u>0?District.WORKS:District.WORKERS;
        if(role==Role.SPA && r>.42)return District.GARDEN;
        if(role==Role.COLLEGE&&u<-.32)return District.MODERN;
        if(age==Age.EARLY && r<.64 || age==Age.RENEW && v<-.32)return District.OLD;
        if(age==Age.BOOM && r<.77 || age==Age.RENEW && v>.32)return District.MODERN;
        if(age==Age.DECLINE&&r>.56&&u>0)return District.WORKERS;
        return base;
    }
    String recolour(String id){
        if(id.equals("minecraft:"+CityPlanner.WALLS[culture.wall]+"s"))return "minecraft:"+culture.facade;
        if(id.equals("minecraft:"+CityPlanner.ROOFS_T[culture.roof]+"s"))return "minecraft:"+culture.tiles;
        return id;
    }
    int fieldSpacing(){
        if(role==Role.GRAIN)return 86;
        if(culture==Culture.ALPINE||culture==Culture.NORTH)return 48;
        return 60;
    }
}
