package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.flight.FlightAeroCoeff;
import net.minecraft.world.entity.Entity;
/** Game balance only: Mach 1 = 100 m/s. Authored BPT precedes world speed 2.5 / accel 2.
 * WORLD_DEFAULT is applied once by the flight publisher, never here. No real performance claim. */
public enum FleetRound {
    HARPOON("rgm84_harpoon", 1.6, 0.04, 80, 2000, 8000, 20),
    SPIKE("spike_nlos", 1.8, 0.12, 35, 1207, 2400, 3),
    ONIKS("p800_oniks", 5.6, 0.062759, 60, 1243, 9000, 24),
    TERMIT("p15_termit", 1.8, 0.03, 55, 1556, 6000, 22),
    ESSM("rim162_essm", 7, 0.116667, 45, 800, 4800, 6),
    SM6("sm6_standard", 8, 0.128, 65, 1200, 9000, 9),
    MK62("mk62_quickstrike", 0, 0, 0, 0, 0, 10),
    KH38MT("kh38mt", 4.4, 0.065, 45, 800, 4500, 12),
    LD10("ld10",4.6, 0.075, 35, 1100,4500,6),
    KH58("kh58",6, 0.098077, 60, 1550,7000,15),
    KH31P("kh31p",6.4, 0.112941, 50, 1222,6500,13),
    AIM54("aim54c",8, 0.117949, 60, 1250,8500,8),
    AIM260("aim260a",9, 0.158824, 40, 1100,8000,6),
    R37M("r37m",10, 0.155556, 70, 1400,11000,10),
    S400_40N6("s400_40n6",9, 0.135, 70, 1400,10500,10),
    S400_48N6("s400_48n6",8, 0.144444, 60, 1200,8500,9),
    S400_9M96E2("s400_9m96e2",7, 0.172308, 45, 900,6200,5),
    PAC2("patriot_pac2",7, 0.129231, 50, 1000,7200,8),
    PAC3_MSE("patriot_pac3_mse",8, 0.205714, 45, 950,6500,5),
    // 10-21 art-branch meshes (art/kh35u, art/kh32, art/vikhr). Scaled against the existing anti-ship set:
    // Kh-35U ~ Harpoon class (subsonic sea-skimmer, 145 kg vs 221 kg warhead), Kh-32 above Oniks (Mach 4+, 500 kg),
    // Vikhr a fast laser ATGM (~600 m/s, 10 km, 8 kg tandem HEAT: small blast, armour jet from WarheadPenetration).
    KH35U("kh35u",1.7, 0.036, 70, 2200,8500,18),
    KH32("kh32",9, 0.12375, 60, 1500,11000,30),
    VIKHR("vikhr",3.6, 0.075, 18, 347,2200,5),
    S25O("s25o",S25OPhysics.MAX_SPEED,S25OPhysics.THRUST,0,S25OPhysics.BURN_TICKS,S25OPhysics.RANGE,S25OPhysics.POWER),
    /**
     * ART-INT-1 (user 11-05): RIM-7 Sea Sparrow, medium anti-missile, its own weapon apart from the ship-to-air rounds.
     * It flies as the bread portable anti-missile interceptor (AntiMissile: SeaSparrowPortableantimissileEntity, ApsInterceptorGuidance)
     * with twice its seek range and life; these figures only mirror that (cruise 3.15 b/t, 800 m) for lists and ETA.
     */
    SEA_SPARROW("rim7_sea_sparrow",3.15,0,12,480,800,0),
    AIR_MEDIUM_ANTISHIP("air_medium_antiship",1.6,0.04,0,2000,8000,20);
    public final String id;
    public final double speed, thrust, range;
    public final int boost, burn;
    public final float power;
    FleetRound(String id,double speed,double thrust,int boost,int burn,double range,float power) {
        this.id=id;this.speed=speed;this.thrust=thrust;this.boost=boost;this.burn=burn;this.range=range;this.power=power;
    }
    public boolean unguided(){return this==S25O;}
    /** Fires an APS interceptor locked on an incoming missile (ECS / nearest threat), not a fleet missile. */
    public boolean antiMissile(){return this==SEA_SPARROW;}
    public boolean airDefense(){return this==ESSM||this==SM6||airToAir()||sam();}
    public boolean sam(){return this==S400_40N6||this==S400_48N6||this==S400_9M96E2||this==PAC2||this==PAC3_MSE;}
    public boolean airToAir(){return this==AIM54||this==AIM260||this==R37M;}
    public boolean antiRadiation(){return this==LD10||this==KH58||this==KH31P;}
    public boolean newRackRound(){return airToAir()||antiRadiation();}
    public boolean authoredModel(){return this==KH38MT||newRackRound();}
    /** Free-mesh art drawn by SamModels from sam_models/<id>.json (nose -Y, dorsal +Z, centred). */
    public boolean meshModel(){return this==KH35U||this==KH32||this==VIKHR||this==S25O||this==AIR_MEDIUM_ANTISHIP;}
    public double span(){return switch(this){case AIR_MEDIUM_ANTISHIP->.914;case HARPOON->.92;case SPIKE->.65;case ONIKS->1.7;case TERMIT->2.4;case SM6->1.08;case ESSM->.61;case MK62->.35;case KH38MT->1.14;case LD10->.72;case KH58->1.17;case KH31P->.914;case AIM54->.92;case AIM260->.4905914;case R37M->1.02;case S400_40N6->1.4;case S400_48N6->1.4;case S400_9M96E2->.9;case PAC2->.99;case PAC3_MSE->.68;case KH35U->.91;case KH32->2.06;case VIKHR->.43;case S25O->1.17;case SEA_SPARROW->1.02;};}
    public double halfLength(){return switch(this){case AIR_MEDIUM_ANTISHIP->1.9;case HARPOON->2.375;case SPIKE->.85;case ONIKS->4.3;case TERMIT,SM6->3.275;case ESSM->1.83;case MK62->1.1;case KH38MT->Kh38Mount.HALF_LENGTH;case LD10->1.965;case KH58->2.4;case KH31P->2.35;case AIM54->1.98;case AIM260->1.825;case R37M->2.03;case S400_40N6->3.9;case S400_48N6->3.65;case S400_9M96E2->2.65;case PAC2->2.65;case PAC3_MSE->2.5;case KH35U->1.95;case KH32->3.6;case VIKHR->1.3;case S25O->1.88;case SEA_SPARROW->1.82;};}
    /** Own kind per round (FleetRackKinds, FCR-W1); rounds without one keep their legacy kind. */
    public byte rackKind() { if(this==AIR_MEDIUM_ANTISHIP)return FleetRackKinds.HARPOON; byte own=FleetRackKinds.ofRound(id); return own!=0?own:legacyRackKind(); }
    /** Pre-split kind; FleetRackKinds.base(rackKind()) equals it for every round. */
    public byte legacyRackKind() { return (byte)(this==SEA_SPARROW?FleetRackKinds.ANTI_MISSILE:this==S25O?48:sam()?12:antiRadiation()?15:airToAir()?17:this==KH38MT?46:this==VIKHR?47:this==MK62?1:this==SPIKE?33:5); }
    public MissileFlightProfile profile() {
        return new MissileFlightProfile(airDefense()?10:this==VIKHR?11.5:this==KH38MT?7:this==SPIKE?10.5:4,thrust,speed,.8,75,false,antiRadiation(),
            boost,burn,1.25,.9995,.994,.012,midAcceleration(),terminalAcceleration(),this==SPIKE?.45:.4,
            FlightAeroCoeff.balance(thrust,speed),this==SPIKE?.0028:.003);
    }
    /** Game lateral acceleration in blocks/s²; not a multiplier or degrees/tick. */
    private double midAcceleration() {
        if (this==PAC3_MSE || this==S400_9M96E2 || this==ESSM) return 300;
        if (airDefense()) return 250;
        if (this==VIKHR) return 150;
        if (this==SPIKE) return 190;
        if (this==KH38MT) return 100;
        if (this==HARPOON || this==AIR_MEDIUM_ANTISHIP || this==KH35U || this==TERMIT) return 35;
        // A 2.5x world preset scales speed but not control authority. Leave room for the loft pitch-over.
        if (antiRadiation()) return 215;
        if (this==KH32) return 110;
        return 90;
    }
    private double terminalAcceleration() {
        if (this==PAC3_MSE || this==S400_9M96E2 || this==ESSM) return 380;
        if (airDefense()) return 320;
        if (this==VIKHR) return 185;
        if (this==SPIKE) return 260;
        if (this==KH38MT) return 140;
        if (this==HARPOON || this==AIR_MEDIUM_ANTISHIP || this==KH35U || this==TERMIT) return 50;
        if (antiRadiation()) return 320;
        if (this==KH32) return 145;
        return 120;
    }
    public static FleetRound byId(String id) {
        if (id == null) return null;
        for (FleetRound r : values()) if (r.id.equals(id)) return r;
        return null;
    }
    public static FleetRound of(Entity e) {
        if(e instanceof FleetCruisemissileEntity f)return f.round();
        if(e instanceof SpikeTvguidedEntity)return SPIKE;
        if(e instanceof S25RocketEntity)return S25O;
        return null;
    }
}

