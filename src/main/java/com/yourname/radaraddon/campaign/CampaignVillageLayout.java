package com.yourname.radaraddon.campaign;

/** Versioned deterministic scenery: new nodes use one compact compound, old journals retain their original village grammar. */
public final class CampaignVillageLayout {
    private CampaignVillageLayout() {}
    public static long seed(long world, int id, int x, int z) {
        long n=world ^ id*0x9e3779b97f4a7c15L ^ (long)x*0xc2b2ae3d27d4eb4fL ^ (long)z*0x165667b19e3779f9L;
        n=(n^(n>>>30))*0xbf58476d1ce4e5b9L;n=(n^(n>>>27))*0x94d049bb133111ebL;return n^(n>>>31);
    }
    public static int variant(long seed) { return (int)Math.floorMod(seed,3); }
    public static String[] buildings(String type,int variant){return buildings(type,variant,2);}
    public static String[] buildings(String type,int variant,int revision){
        if(revision<=1){String[] old=legacyBuildings(type,variant);for(int i=0;i<old.length;i++)old[i]="legacy/"+old[i];return old;}
        String name=switch(type){case "DEPOT","STRIKE","RADAR","COASTAL"->type.toLowerCase(java.util.Locale.ROOT);default->"pac";};
        return new String[]{"compound_"+name+"_"+Math.floorMod(variant,3)};
    }
    public static String[] legacyBuildings(String type,int variant) {
        String[] common=switch(type){
            case "DEPOT" -> new String[]{"workshop","supply_shed","aid_station","barracks","checkpoint"};
            case "STRIKE" -> new String[]{"command_house","barracks","mess_hall","aid_station","checkpoint"};
            case "RADAR" -> new String[]{"radar_hut","command_house","supply_shed","watchtower"};
            case "COASTAL" -> new String[]{"watchtower","barracks","supply_shed","radar_hut"};
            default -> new String[]{"command_house","radar_hut","supply_shed","watchtower"};
        };
        if(variant==1){String t=common[0];common[0]=common[1];common[1]=t;}
        if(variant==2)common[common.length-1]="mess_hall";
        return common;
    }
    /** Move the entire compound to another side/diagonal if an approach road or terrain blocks its first site. */
    public static int[] offset(int slot,int variant,int attempt){return offset(slot,variant,attempt,2);}
    public static int[] offset(int slot,int variant,int attempt,int revision){
        if(revision<=1)return legacyOffset(slot,variant,attempt);
        int[][] sides={{0,1},{1,0},{0,-1},{-1,0}},diagonals={{60,60},{60,-60},{-60,-60},{-60,60}};
        int v=Math.floorMod(variant,3);
        if(attempt<4){int[] side=sides[(v+attempt)&3];return new int[]{side[0]*78,side[1]*78};}
        if(attempt<8)return diagonals[(v+attempt-4)&3].clone();
        int[] side=sides[v];return new int[]{side[0]*90,side[1]*90};
    }
    public static int[] legacyOffset(int slot,int variant,int attempt) {
        int[][][] plots={{{-50,-34},{48,-35},{-48,36},{49,36},{0,59}},
                        {{-52,-31},{44,-40},{-45,41},{52,31},{-8,59}},
                        {{-44,-41},{52,-31},{-52,31},{45,41},{8,59}}};
        int[] p=plots[Math.floorMod(variant,3)][slot%5];
        int d=attempt==0?0:attempt<=4?5:9;
        int a=(attempt-1)&3;return new int[]{p[0]+(a==0?d:a==2?-d:0),p[1]+(a==1?d:a==3?-d:0)};
    }
    /** Rotation from asset entrance -Z toward a local road/courtyard; clockwise MC quarters. */
    public static int facing(int dx,int dz){return Math.abs(dx)>Math.abs(dz)?dx>0?1:3:dz>0?2:0;}
    public static int[] rotate(int x,int z,int q){return switch(q&3){case 1->new int[]{-z,x};case 2->new int[]{-x,-z};case 3->new int[]{z,-x};default->new int[]{x,z};};}
    public static boolean weaponPad(int min,int max,int base){return max-min<=3&&max-base<=1&&base-min<=3;}
    public static boolean suitable(int min,int max,int floor,int maxRise){return min!=Integer.MAX_VALUE&&max-min<=maxRise&&floor==max-1;}
}
