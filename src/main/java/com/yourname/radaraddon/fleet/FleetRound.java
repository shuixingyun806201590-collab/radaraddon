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
    KH38MT("kh38mt", 4.4, .065, 45, 800, 4500, 12);
    public final String id;
    public final double speed, thrust, range;
    public final int boost, burn;
    public final float power;
    FleetRound(String id,double speed,double thrust,int boost,int burn,double range,float power) {
        this.id=id;this.speed=speed;this.thrust=thrust;this.boost=boost;this.burn=burn;this.range=range;this.power=power;
    }
    public boolean airDefense(){return this==ESSM||this==SM6;}
    public double halfLength(){return switch(this){case HARPOON->2.375;case SPIKE->.85;case ONIKS->4.3;case TERMIT,SM6->3.275;case ESSM->1.83;case MK62->1.1;case KH38MT->Kh38Mount.HALF_LENGTH;};}
    public byte rackKind() { return (byte)(this==KH38MT?46:this==MK62?1:this==SPIKE?33:5); }
    public MissileFlightProfile profile() {
        return new MissileFlightProfile(airDefense()?10:this==KH38MT?7:this==SPIKE?6:4,thrust,speed,.8,75,false,false,
            boost,burn,1.25,.9995,.994,.012,airDefense()?140:this==SPIKE?110:85,airDefense()?160:this==SPIKE?135:110,.4,
            FlightAeroCoeff.balance(thrust,speed),.003);
    }
    public static FleetRound of(Entity e) {
        if(e instanceof FleetCruisemissileEntity f)return f.round();
        if(e instanceof SpikeTvguidedEntity)return SPIKE;
        return null;
    }
}
