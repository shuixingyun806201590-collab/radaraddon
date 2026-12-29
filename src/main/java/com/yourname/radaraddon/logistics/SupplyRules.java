package com.yourname.radaraddon.logistics;

import java.util.Map;
import java.util.Set;

/** All quantities are whole units. Timestamps are overworld game ticks, never the daylight clock. */
public final class SupplyRules {
    private SupplyRules() {}
    public static final String MATERIALS="radaraddon:industrial_materials", FUEL="radaraddon:fuel_supply";
    public static final int RADIUS=96, AIRFIELD=128, BUNKER=128, REARM=3600, STOCK=65536, INFANTRY_SECONDS=120, VEHICLE_SECONDS=300;
    static final int MAX_SITES=512, MAX_UNITS=128, MAX_JOBS=128, MAX_CARGO=192;
    static final int[] X={15,9,12,11,15}, Z={15,9,12,11,15}, Y={8,5,6,5,8};
    private static final Set<String> AMMO=Set.of(
        "createbigcannons:big_cartridge","createbigcannons:ap_shot","createbigcannons:autocannon_cartridge",
        "radaraddon:far_missile_1","radaraddon:agmmissile_1",
        "radaraddon:jdam_2","radaraddon:cluster500_bomb",
        "radaraddon:spike_nlos","radaraddon:kh38mt","radaraddon:laser_guided_missile","radaraddon:closemissile_1","radaraddon:tvguidedmissile",
        "radaraddon:rockets","radaraddon:machinegun_normal_ammunition","radaraddon:ammobox_1",
        "radaraddon:antitankmissile_2","radaraddon:ap_sammo","radaraddon:ur77_line_charge");
    /** Shared recipe routing. Server receipt also requires a registered item. */
    public static boolean ammunition(String output){
        return output!=null && AMMO.contains(output);
    }

    static final Set<String> INF=Set.of("infantry","squad");
    static final Set<String> GROUND=Set.of("truck","ifv8","n54","n90m","z90m","n1000");
    static final Set<String> AIR=Set.of("rseji","rseji-aa","rseji-AGM","rseji-rk","rseji-tv","rseji-kh38","ch53","il76","attack","fighter");
    static final Set<String> VTOL=Set.of("ch53","rseji","rseji-aa","rseji-AGM","rseji-rk","rseji-tv","rseji-kh38");
    private static final Set<String> LANDING=Set.of("infantry","ifv8","n54","n90m","z90m","n1000");
    static final Map<String,Integer> PRICE=Map.of("truck",5200,"ifv8",8000,"n54",12000,"n90m",16000,"z90m",18000,"rseji",22000,"ch53",13500);
    static final String[] OFFERS={"ifv8","n54","n90m","z90m","rseji"};
    static int group(String model){ return INF.contains(model)?0:GROUND.contains(model)?1:AIR.contains(model)?2:-1; }
    static int cap(int group){return group==2?2:group==1||group==0?4:0;}
    static boolean carrierAllows(String model){return carrierAllows(model,false);}
    public static boolean carrierAllows(String model,boolean barracks){
        return model!=null&&(VTOL.contains(model)||barracks&&LANDING.contains(model)
                ||ammunition(model)||MATERIALS.equals(cargo(model))||FUEL.equals(cargo(model)));
    }
    static boolean accept(boolean fob,boolean sea,boolean barracks,boolean airport,boolean runway){
        return !fob && (barracks || airport && runway);
    }
    static boolean direct(boolean fromSea,boolean toSea,double distanceSquared){
        return fromSea!=toSea && distanceSquared>=0 && distanceSquared<=300*300;
    }
    static boolean area(int slot,int sx,int sy,int sz){
        return slot>=0 && slot<X.length && sx>=X[slot] && sy>=Y[slot] && sz>=Z[slot];
    }
    static boolean fuse(float power){return power>5 && Float.isFinite(power);}
    static boolean low(int have,int max,int trigger){return have*100L < (long)max*trigger;}
    static int shipment(String item,int have,int source,int threshold,int outstanding){
        if(threshold<=0||source<=0||have<0||have>=STOCK)return 0;
        int nominal=nominal(item);
        int target=Math.min(STOCK,Math.max(nominal,outstanding));
        if(!low(have,nominal,threshold)&&have>=outstanding)return 0;
        return Math.min(source,Math.min(256,target-have));
    }
    public static int nominal(String item){
        return FUEL.equals(item)?64:MATERIALS.equals(item)?16:256;
    }
    static int available(int stock,int count){return count>0 && count<=STOCK-stock ? stock+count:-1;}
    static String cargo(String id){
        if(id==null)return "";
        return switch(id){case "industrial_materials" -> MATERIALS;case "fuel_supply" -> FUEL;default -> id;};
    }
    static int strength(int type){return type==0?5:type==1?8:12;}
    static int price(String model){return INF.contains(model)?2000:PRICE.getOrDefault(model,0);}
}
