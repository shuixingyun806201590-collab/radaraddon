package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.SquadTemplate;

/** Only finished corps are eligible for city defence. */
public enum CityCorps {
    MOTORIZED("摩托化部队","摩托化部队拥有十分强悍的步兵班组，配有 N-54 坦克、IFV8 步兵战车和支援火炮，但缺少空中力量。"),
    MECHANIZED("近卫坦克师","近卫坦克师拥有最强大、最先进的重型装甲单位，同时也拥有数量极多的履带式步兵战车。"),
    AIR_ASSAULT("空降部队","空降部队拥有恐怖的空中打击能力和强大的空中突击力量，但它们缺乏地面载具的支援。"),
    SPECIAL("特种作战部队",""),
    BIONIC("仿生作战部队","仿生作战部队拥有最奇特的步行机甲单位和最先进的实验单位，它们可以在陡峭的地形上通过，并配合诡异的协同步兵带给敌人强烈的心理震慑。"),
    NAVAL("海军守卫部队","");

    public final String title, description;
    CityCorps(String title,String description){this.title=title;this.description=description;}
    public SquadTemplate template(){
        return switch(this){
            case MOTORIZED -> SquadTemplate.MOTORIZED;
            case MECHANIZED -> SquadTemplate.MECHANIZED;
            case AIR_ASSAULT -> SquadTemplate.INFANTRY;
            case BIONIC -> SquadTemplate.SPIDER_HERDER;
            default -> throw new IllegalStateException(title);
        };
    }
    public boolean fields(int order){
        return order==template().order || this==BIONIC && order==SquadTemplate.ASH_FOG_WALKER.order;
    }
    public int strength(){
        return template().size()+(this==BIONIC?SquadTemplate.ASH_FOG_WALKER.size():0);
    }
}
