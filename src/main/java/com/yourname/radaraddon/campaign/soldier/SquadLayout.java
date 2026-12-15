package com.yourname.radaraddon.campaign.soldier;

public final class SquadLayout {
    private SquadLayout(){}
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
