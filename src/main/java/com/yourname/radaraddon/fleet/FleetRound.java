package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.flight.FlightAeroCoeff;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;
/** Game balance only; BPT, ticks, blocks. No real weapon performance claim. */
public enum FleetRound {
    HARPOON("rgm84_harpoon", 3.2, .035, 80, 1000, 8000, 20),
    SPIKE("spike_nlos", 2.6, .040, 30, 650, 2400, com.yourname.radaraddon.munitions.TaovHeBlast.AGM1_POWER),
    ONIKS("p800_oniks", 5.8, .065, 60, 1200, 9000, 24),
    TERMIT("p15_termit", 2.8, .030, 55, 1000, 6000, 22);
    public final String id;
    public final double speed, thrust, range;
    public final int boost, burn;
    public final float power;
    FleetRound(String id,double speed,double thrust,int boost,int burn,double range,float power) {
        this.id=id;this.speed=speed;this.thrust=thrust;this.boost=boost;this.burn=burn;this.range=range;this.power=power;
    }
    public byte rackKind() { return (byte)(this==SPIKE?33:5); }
    public MissileFlightProfile profile() {
        return new MissileFlightProfile(this==SPIKE?6:4,thrust,speed,.8,75,false,false,
            boost,burn,1.25,.9995,.994,.012,this==SPIKE?110:85,this==SPIKE?135:110,1.2,
            FlightAeroCoeff.balance(thrust,speed),.003);
    }
    public static FleetRound of(Entity e) {
        if(e instanceof FleetCruisemissileEntity f)return f.round();
        if(e instanceof SpikeTvguidedEntity)return SPIKE;
        return null;
    }
}
