package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.SquadTemplate;

/** Only finished corps are eligible for city defence. */
public enum CityCorps {
    MOTORIZED("摩托化部队","摩托化部队拥有十分强悍的步兵班组，同时也拥有灵活的步兵战车和强大的支援火炮，但是缺乏空中力量和重型装备。"),
    MECHANIZED("近卫坦克师","近卫坦克师拥有最强大、最先进的重型装甲单位，同时也拥有数量极多的履带式步兵战车。"),
    AIR_ASSAULT("空降部队","空降部队拥有恐怖的空中打击能力和强大的空中突击力量，但它们缺乏地面载具的支援。"),
    SPECIAL("特种作战部队",""),
    BIONIC("仿生作战部队",""), NAVAL("海军守卫部队","");

    public final String title, description;
    CityCorps(String title,String description){this.title=title;this.description=description;}
    public SquadTemplate template(){
        return switch(this){
            case MOTORIZED -> SquadTemplate.MOTORIZED;
            case MECHANIZED -> SquadTemplate.MECHANIZED;
            case AIR_ASSAULT -> SquadTemplate.INFANTRY;
            default -> throw new IllegalStateException(title);
        };
    }
}
