package com.yourname.radaraddon.campaign;

public final class NodeCheck {
    public static void main(String[] args) {
        CampaignNode n = new CampaignNode();
        CampaignSavedData d = new CampaignSavedData();
        d.clock=90; n.lockShip=72; n.lockSince=5; n.lockSeen=89;
        for (boolean disabled : new boolean[]{true,false}) for (int occupation : new int[]{-1,0,1,7}) {
            n.disabled=disabled;
            n.occupied=occupation;
            boolean expected=!disabled && occupation<0;
            if (CampaignIff.armed(n)!=expected || CampaignBases.fireReady(d,n,72,60)!=expected)
                throw new AssertionError("remembered lock "+occupation);
        }
        if (CampaignIff.armed(null)) throw new AssertionError("removed node");
        System.out.println("NodeCheck 9 OK");
    }
}
