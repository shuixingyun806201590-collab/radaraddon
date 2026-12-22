package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontPass;

public final class FrontDriveCheck {
    public static void main(String[] args) {
        var watch=new FrontDriveWatch();
        assert !watch.stalled(0,80);
        assert !watch.stalled(40,78);
        assert !watch.stalled(120,79);
        assert watch.stalled(160,78);
        watch.reset();
        for(int i=0;i<20;i++)assert !watch.stalled(300+40L*i,80-i*2);
        FrontPass.Floor trench=(k,m)->(k>=0 && k<32 && m==10) ? 62 : 64;
        assert !FrontPass.clear(12,45,0,5,trench);
        for(int turn=17;turn<=18;turn++){
            int k=FrontPass.candidate(12,turn,0,32,5);
            assert FrontPass.clear(k,45,0,5,trench);
            assert !FrontPass.clear(k,45,0,5,(j,m)->m==20?FrontPass.UNKNOWN:64);
        }
        System.out.println("FrontDriveCheck OK");
    }
}
