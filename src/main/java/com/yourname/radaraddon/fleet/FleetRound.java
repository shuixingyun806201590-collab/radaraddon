package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.flight.FlightAeroCoeff;
import net.minecraft.world.entity.Entity;
/** Game balance only; BPT, ticks, blocks. No real weapon performance claim. */
public enum FleetRound {
    HARPOON("rgm84_harpoon", 3.2, .035, 80, 1000, 8000, 20),
    SPIKE("spike_nlos", 2.6, .040, 30, 650, 2400, 3),
    ONIKS("p800_oniks", 5.8, .065, 60, 1200, 9000, 24),
    TERMIT("p15_termit", 2.8, .030, 55, 1000, 6000, 22),
    ESSM("rim162_essm", 6.0, .10, 45, 800, 4800, 6),
    SM6("sm6_standard", 7.5, .12, 65, 1200, 9000, 9),
    MK62("mk62_quickstrike", 0, 0, 0, 0, 0, 10),
    KH38MT("kh38mt", 4.4, .065, 45, 800, 4500, 12),
    LD10("ld10",4.6,.075,35,1100,4500,6),
    KH58("kh58",5.2,.085,60,1550,7000,15),
    KH31P("kh31p",6.8,.12,50,1150,6500,13),
    AIM54("aim54c",7.8,.115,60,1250,8500,8),
    AIM260("aim260a",8.5,.15,40,1100,8000,6),
    R37M("r37m",9.0,.14,70,1400,11000,10),
    S400_40N6("s400_40n6",8.0,.12,70,1400,10500,10),
    S400_48N6("s400_48n6",7.2,.13,60,1200,8500,9),
    S400_9M96E2("s400_9m96e2",6.5,.16,45,900,6200,5),
    PAC2("patriot_pac2",6.5,.12,50,1000,7200,8),
    PAC3_MSE("patriot_pac3_mse",7.0,.18,45,950,6500,5),
    // 10-21 art-branch meshes (art/kh35u, art/kh32, art/vikhr). Scaled against the existing anti-ship set:
    // Kh-35U ~ Harpoon class (subsonic sea-skimmer, 145 kg vs 221 kg warhead), Kh-32 above Oniks (Mach 4+, 500 kg),
    // Vikhr a fast laser ATGM (~600 m/s, 10 km, 8 kg tandem HEAT: small blast, armour jet from WarheadPenetration).
    KH35U("kh35u",3.4,.036,70,1100,8500,18),
    KH32("kh32",8.0,.11,60,1500,11000,30),
    VIKHR("vikhr",4.8,.10,18,260,2200,5),
    S25O("s25o",S25OPhysics.MAX_SPEED,S25OPhysics.THRUST,0,S25OPhysics.BURN_TICKS,S25OPhysics.RANGE,S25OPhysics.POWER);
    public final String id;
    public final double speed, thrust, range;
    public final int boost, burn;
    public final float power;
    FleetRound(String id,double speed,double thrust,int boost,int burn,double range,float power) {
        this.id=id;this.speed=speed;this.thrust=thrust;this.boost=boost;this.burn=burn;this.range=range;this.power=power;
    }
    public boolean unguided(){return this==S25O;}
    public boolean airDefense(){return this==ESSM||this==SM6||airToAir()||sam();}
    public boolean sam(){return this==S400_40N6||this==S400_48N6||this==S400_9M96E2||this==PAC2||this==PAC3_MSE;}
    public boolean airToAir(){return this==AIM54||this==AIM260||this==R37M;}
    public boolean antiRadiation(){return this==LD10||this==KH58||this==KH31P;}
    public boolean newRackRound(){return airToAir()||antiRadiation();}
    public boolean authoredModel(){return this==KH38MT||newRackRound();}
    /** Free-mesh art drawn by SamModels from sam_models/<id>.json (nose -Y, dorsal +Z, centred). */
    public boolean meshModel(){return this==KH35U||this==KH32||this==VIKHR||this==S25O;}
    public double span(){return switch(this){case HARPOON->.92;case SPIKE->.65;case ONIKS->1.7;case TERMIT->2.4;case SM6->1.08;case ESSM->.61;case MK62->.35;case KH38MT->1.14;case LD10->.72;case KH58->1.17;case KH31P->.914;case AIM54->.92;case AIM260->.4905914;case R37M->1.02;case S400_40N6->1.4;case S400_48N6->1.4;case S400_9M96E2->.9;case PAC2->.99;case PAC3_MSE->.68;case KH35U->.91;case KH32->2.06;case VIKHR->.43;case S25O->1.17;};}
    public double halfLength(){return switch(this){case HARPOON->2.375;case SPIKE->.85;case ONIKS->4.3;case TERMIT,SM6->3.275;case ESSM->1.83;case MK62->1.1;case KH38MT->Kh38Mount.HALF_LENGTH;case LD10->1.965;case KH58->2.4;case KH31P->2.35;case AIM54->1.98;case AIM260->1.825;case R37M->2.03;case S400_40N6->3.9;case S400_48N6->3.65;case S400_9M96E2->2.65;case PAC2->2.65;case PAC3_MSE->2.5;case KH35U->1.95;case KH32->3.6;case VIKHR->1.3;case S25O->1.88;};}
    /** Own kind per round (FleetRackKinds, FCR-W1); rounds without one keep their legacy kind. */
    public byte rackKind() { byte own=FleetRackKinds.ofRound(id); return own!=0?own:legacyRackKind(); }
    /** Pre-split kind; FleetRackKinds.base(rackKind()) equals it for every round. */
    public byte legacyRackKind() { return (byte)(this==S25O?48:sam()?12:antiRadiation()?15:airToAir()?17:this==KH38MT?46:this==VIKHR?47:this==MK62?1:this==SPIKE?33:5); }
    public MissileFlightProfile profile() {
        return new MissileFlightProfile(airDefense()?10:this==VIKHR?9:this==KH38MT?7:this==SPIKE?6:4,thrust,speed,.8,75,false,false,
            boost,burn,1.25,.9995,.994,.012,airDefense()?140:this==SPIKE?110:85,airDefense()?160:this==SPIKE?135:110,.4,
            FlightAeroCoeff.balance(thrust,speed),.003);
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
