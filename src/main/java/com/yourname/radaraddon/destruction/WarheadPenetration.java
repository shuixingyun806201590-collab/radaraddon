package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.world.entity.Entity;

/**
 * Shaped-charge / semi-armour-piercing jet for surface-attack missiles, in CBC toughness x blocks. Plain HE
 * (bombs, torpedoes, shells, air-to-air and nuclear warheads) gets none. Budget 4+4p: a light rack missile (p=6)
 * holes about three iron blocks or four to five toughness-6 plates before its blast; an AGM (p=12) about five iron.
 */
public final class WarheadPenetration {
    private WarheadPenetration(){}
    private static final String[] SURFACE={"agm","tvguided","antitank","missiletanshe","missile2tanshe","cruisemissile",
            "groundmissile","armmissile"};
    public static double of(Entity source,double power){
        if(source==null||!Double.isFinite(power)||power<=0)return 0;
        String n=source.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        // Rockets, mortar rounds (laser-guided ones included) and missile interceptors are plain HE.
        if(n.contains("nuclear")||n.contains("bomb")||n.contains("torpedo")||n.contains("rocket")||n.contains("mortar")
            ||n.contains("antimissile"))return 0;
        boolean surface=false;
        for(String s:SURFACE)if(n.contains(s)){surface=true;break;}
        if(!surface)return 0;
        if(AamKind.fromEntity(source).isAam())return 0;
        // Vikhr (fleet ATGM) is a tandem HEAT round like the bread anti-tank missiles.
        return budget(power,n.contains("antitank")||com.yourname.radaraddon.fleet.FleetRound.of(source)==com.yourname.radaraddon.fleet.FleetRound.VIKHR);
    }
    /** Pure: tested without a world. Anti-tank warheads are dedicated HEAT and get a higher floor. */
    public static double budget(double power,boolean antitank){
        double jet=Math.max(20,Math.min(120,4+4*power));
        return antitank?Math.max(jet,60):jet;
    }
}
