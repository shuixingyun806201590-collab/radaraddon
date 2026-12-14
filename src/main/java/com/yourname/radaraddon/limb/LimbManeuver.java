package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreCommand;

/** Server-side input edges. No client supplied speeds or timers. */
public final class LimbManeuver {
	private final long[] tap={-100,-100,-100,-100};
	private int held, burst;
	private long end, ready;
	private boolean braking;
	public void update(CoreCommand c,int keys,long now,double speed) {
		int move=keys&15;
		int rising=move&~held;
		for(int i=0;i<4;i++) if((rising&(1<<i))!=0) {
			if(now-tap[i]<=6 && now>=ready && (Integer.bitCount(move)==1 || i>=2 && (move&3)==1)) {
				burst=move;
				end=now+13;
				ready=now+20;
			}
			tap[i]=now;
		}
		if((move&2)==0) braking=false;
		else if((rising&2)!=0) braking=speed>0.5;
		held=move;
		c.manual=true;
		c.low=(move&3)==3;
		if(c.low || (move&2)!=0 && burst!=2 || move!=0 && (move&burst)==0) end=0;
		c.dash=now<end;
		if(c.dash) move=burst | (burst>=4 ? move&1 : 0);
		c.brake=c.low || braking && !c.dash;
		int z=(move&1)-((move>>1)&1), x=((move>>3)&1)-((move>>2)&1);
		boolean sprint=(keys&32)!=0;
		double norm=Math.max(1,Math.hypot(x,z));
		c.speed=c.brake?0:z*(z<0?5:c.dash?12:sprint?18:5)/norm;
		c.side=c.brake?0:x*(c.dash?9:sprint?7:4)/norm;
	}
}
