package com.yourname.radaraddon.campaign;

/** Slot numbers interleave regions. Assignment stays stable when other towns are discovered or captured. */
public enum CityCorps {
    MOTORIZED("摩托化部队","摩托化部队拥有十分强悍的步兵班组，同时也拥有灵活的步兵战车和强大的支援火炮，但是缺乏空中力量和重型装备。"),
    MECHANIZED("机械化部队","机械化部队拥有最强大、最先进的重型装甲单位，同时也拥有数量极多的履带式步兵战车。"), AIR_ASSAULT("空中突击旅",""), SPECIAL("特种作战部队",""),
    BIONIC("仿生作战部队",""), NAVAL("海军守卫部队","");

    public final String title, description;
    CityCorps(String title,String description){this.title=title;this.description=description;}
    public static CityCorps forTown(int slot){
        if(slot<0 || slot>=CampaignCityData.SLOTS) return MOTORIZED;
        return ((slot / CampaignCityData.ZONES) & 1)==1 ? MECHANIZED : MOTORIZED;
    }
}
