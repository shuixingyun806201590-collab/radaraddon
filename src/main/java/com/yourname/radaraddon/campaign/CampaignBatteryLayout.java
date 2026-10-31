package com.yourname.radaraddon.campaign;

/** Pure geometry used only when a new static component is created. Saved/live units are never reseated here. */
public final class CampaignBatteryLayout {
    private CampaignBatteryLayout() {}

    /**
     * World X/Z offsets, before the existing bounded terrain seating search.
     * index is the occurrence within a role: ASM/ENGINEER 0 and 1 share the two launcher-sized sites.
     * PAC2/PAC3 each have their own fixed site, independent of the caller's array index.
     */
    public static int[] offset(long seed,String role,int index) {
        int slot=switch(role){
            case "RADAR" -> 0;
            case "PAC2" -> 1;
            case "PAC3" -> 2;
            case "ASM","ENGINEER" -> 1+Math.floorMod(index,2);
            case "COMMAND" -> 3;
            case "SUPPLY" -> 4;
            case "CIWS" -> 5;
            default -> throw new IllegalArgumentException("Unsupported static battery role: "+role);
        };
        int[][] base={{-23,-16},{25,-13},{4,30},{-8,5},{12,5},{-34,14}};
        long local=mix(seed+0x9e3779b97f4a7c15L*(slot+1));
        int x=base[slot][0]+Math.floorMod((int)local,5)-2;
        int z=base[slot][1]+Math.floorMod((int)(local>>>32),5)-2;
        long orientation=mix(seed);
        if((orientation&0x2000000000000000L)!=0)x=-x;
        return switch((int)(orientation>>>62)){
            case 1 -> new int[]{-z,x};
            case 2 -> new int[]{-x,-z};
            case 3 -> new int[]{z,-x};
            default -> new int[]{x,z};
        };
    }

    /** Terrain-score tie break only: CampaignBases.openFacing must rank safe terrain before this outward heading. */
    public static int preferredQuarter(long seed,String role,int index) {
        int[] p=offset(seed,role,index);
        return Math.abs(p[0])>Math.abs(p[1])?p[0]>0?1:3:p[1]>0?2:0;
    }

    /** Terrain scores are indexed north/east/south/west. Unknown/non-finite directions never win a tie. */
    public static int facing(double[] rise,boolean[] known,int preferredQuarter) {
        if(rise==null||known==null||rise.length!=4||known.length!=4)throw new IllegalArgumentException("Four terrain headings required");
        double minimum=Double.POSITIVE_INFINITY;
        for(int q=0;q<4;q++)if(known[q]&&Double.isFinite(rise[q]))minimum=Math.min(minimum,rise[q]);
        if(!Double.isFinite(minimum))return 2;
        if(preferredQuarter>=0&&preferredQuarter<4&&known[preferredQuarter]&&Double.isFinite(rise[preferredQuarter])
                &&Math.abs(rise[preferredQuarter]-minimum)<=1e-9)return preferredQuarter;
        for(int q:new int[]{2,1,0,3})if(known[q]&&Double.isFinite(rise[q])&&Math.abs(rise[q]-minimum)<=1e-9)return q;
        return 2;
    }

    /**
     * Local cells [x,y,z,material], open toward -Z. Placement uses the actual seated root and launcher facing.
     * Material 0 is earth/foundation/outer slope; 1 is the stone/concrete inner wall and cap.
     * Sensors have only two short side berms, one block above the foundation. Other weapons have a stepped U,
     * two blocks above the foundation on its inner face, with a three-wide rear service opening.
     */
    public static java.util.List<int[]> fortificationCells(int extent,int padRadius,boolean sensor) {
        if(extent<0||padRadius<0||extent>9||padRadius>10)throw new IllegalArgumentException("Unsupported battery footprint");
        int r=Math.max(extent+5,padRadius+4);
        if(r>14)throw new IllegalArgumentException("Battery footprint exceeds bounded fortification radius");
        java.util.List<int[]> cells=new java.util.ArrayList<>();
        int top=sensor?1:2;
        for(int y=0;y<=top;y++)for(int z=0;z<=r;z++)for(int x=-r;x<=r;x++){
            boolean side=Math.abs(x)>=r-1&&(!sensor||z<=Math.min(5,r/2));
            boolean rear=!sensor&&z>=r-1&&Math.abs(x)>1;
            if(!side&&!rear)continue;
            boolean outer=Math.abs(x)==r||z==r;
            if(y==2&&outer)continue; // one-high earth slope outside, two-high wall inside
            cells.add(new int[]{x,y,z,y==0||outer?0:1});
        }
        return cells;
    }

    private static long mix(long x){
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
}
