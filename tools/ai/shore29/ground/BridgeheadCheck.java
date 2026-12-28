package com.yourname.radaraddon.campaign.siege;

import com.yourname.radaraddon.campaign.soldier.FriendRules;

public final class BridgeheadCheck {
    private static int checks;
    static void check(boolean ok) {
        if(!ok) throw new AssertionError("bridgehead "+checks);
        checks++;
    }
    public static void main(String[] args) {
        boolean[][] touch={{false,true,false},{true,false,true},{false,true,false}};
        SiegeCapture[] zones={new SiegeCapture(),new SiegeCapture(),new SiegeCapture()};
        for(int state=0;state<27;state++){
            int held=0;
            for(int i=0,k=state;i<3;i++,k/=3)if((zones[i].holder=k%3-1)==1)held++;
            for(int q=0;q<5;q++){
                int e=BridgeheadWaves.edge(zones,touch,q);
                check((e>=0)==(held>0 && held<3));
                if(e>=0)check(touch[e/3][e%3] && zones[e/3].holder==1 && zones[e%3].holder!=1);
            }
        }
        var p=new BridgeheadWaves();
        for(int t=0;t<600;t+=20)check(!p.first(0)&&p.request(t,0,4,0)==0);
        check(p.first(1)&&!p.first(2));
        check(p.request(600,1,1,0)==2);
        p.joined();
        check(p.request(620,0,1,1)==0); // lost mid-wave
        check(!p.first(1)&&p.request(640,1,1,1)==0);
        check(p.request(700,1,0,1)==0);
        int alive=1;
        for(int t=720;t<3000;t+=20){
            int n=p.request(t,1,t<2000?1:3,alive);
            check(n>=0&&n<=2);
            for(int i=0;i<n;i++){p.joined();alive++;}
            check(alive<=(t<2000?20:24));
            if(t==1980)check(alive==20);
        }
        check(alive==24 && p.request(3000,1,1,alive)==0);
        check(p.request(3020,0,2,14)==0 && p.request(3700,0,2,14)==0);
        check(p.request(3720,1,2,14)==2 && !p.first(1));
        var loaded=new BridgeheadWaves();
        loaded.restored();
        check(!loaded.first(1)&&loaded.request(0,0,2,0)==0);
        check(!FriendRules.full(false,14,14)&&FriendRules.full(false,15,15));
        check(!FriendRules.full(true,11,11)&&FriendRules.full(true,12,12));
        System.out.println("BridgeheadCheck PASS "+checks);
    }
}
