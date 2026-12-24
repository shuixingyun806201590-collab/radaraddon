package com.yourname.radaraddon.campaign.soldier;
public final class RadioAgeChecks {
    public static void main(String[] args){
        for(int age=-1;age<=300;age++){
            int state=RadioSight.visibility(age);
            if(state!=(age<0 || age>=100?-1:age<20?1:0))throw new AssertionError(age);
        }
        System.out.println("Radio sight PASS 302 age checks");
    }
}
