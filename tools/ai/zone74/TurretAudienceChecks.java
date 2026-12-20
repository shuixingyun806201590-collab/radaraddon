package com.yourname.radaraddon.vs2;

import java.util.*;

public class TurretAudienceChecks {
    public static void main(String[] args){
        assert TurretAudience.turret("taov_core","cannon_comp_contraption");
        assert TurretAudience.turret("createbigcannons","pitch_contraption");
        assert !TurretAudience.turret("minecraft","pitch_contraption");
        assert !TurretAudience.turret("create","seat");
        var a=UUID.randomUUID();
        var b=UUID.randomUUID();
        var audience=new HashSet<>(Set.of(a));
        for(int baseline:new int[]{32,64,128,256,800,1024}){
            assert TurretAudience.watched(baseline,audience,a)==Math.max(800,baseline);
            assert TurretAudience.watched(baseline,audience,b)==baseline;
        }
        audience.clear();
        assert TurretAudience.watched(64,audience,a)==64;
        System.out.println("PASS turret namespace, watcher scope, distance and unpair 17");
    }
}
