package com.yourname.radaraddon.campaign.soldier;

public final class SquadLayout {
    private SquadLayout(){}
    /** Five stable wedge slots. Missing members leave holes instead of renumbering the survivors. */
    public static int lateral(int slot){
        return slot<=0?0:((slot+1)/2)*(slot%2==0?2:-2);
    }
    public static int forward(int slot){
        return 2-2*((Math.max(0,slot)+1)/2);
    }
    static void fan(double[] goal,int slot,int squad,boolean compact){
        double scale=compact?.75:1;
        double x=lateral(slot)*scale,z=forward(slot)*scale;
        switch(Math.floorMod(squad,4)){
            case 0 -> {goal[0]+=x;goal[1]+=z;}
            case 1 -> {goal[0]-=z;goal[1]+=x;}
            case 2 -> {goal[0]-=x;goal[1]-=z;}
            default -> {goal[0]+=z;goal[1]-=x;}
        }
    }
    public static int[] sizes(String op,int groups,int members,int capacity){
        if(groups<1 || members<groups || members>groups*capacity)return new int[0];
        int n=switch(op){
            case "split" -> groups==1 && members>1?2:0;
            case "merge" -> groups>1 && members<=capacity?1:0;
            case "balance" -> groups>1?groups:0;
            default -> 0;
        };
        int[] sizes=new int[n];
        for(int i=0;i<n;i++)sizes[i]=members/n+(i<members%n?1:0);
        return sizes;
    }
}
