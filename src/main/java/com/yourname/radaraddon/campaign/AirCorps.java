package com.yourname.radaraddon.campaign;

import java.util.List;

/** Exact bundled keys. The special mission airframe is owned exclusively by CampaignFront. */
final class AirCorps {
    static final List<String> JETS=List.of("default:jh17","default:jh17-s25","default:jh17-bomb",
            "default:jh17-jdam","default:jh17-cbu");
    static final List<String> HELIS=List.of("default:rseji","default:rseji-AGM","default:rseji-rk");
    static final String AA="default:rseji-aa";
    static boolean flies(String key){
        return key!=null && (JETS.contains(key) || HELIS.contains(key) || AA.equals(key));
    }
    static boolean canLift(boolean enabled,boolean pending,int room,int squad,long elapsed){
        return canLift(enabled,pending,room,squad,elapsed,45*20L);
    }
    static boolean canLift(boolean enabled,boolean pending,int room,int squad,long elapsed,long interval){
        return enabled && !pending && room>=squad && elapsed>=interval;
    }
    private AirCorps(){}
}
