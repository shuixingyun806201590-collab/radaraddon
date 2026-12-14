package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.TelescopicBoomMath;

/** One inline slide between two revolute joints. Never modify assembly coordinates or persisted cells. */
public final class LimbSlide {
	public int segment=-1, sections;
	public int mm,previous;
	public int[][] geometry(int[][] rows) {
		if (mm==0 || segment<0 || segment+1>=rows.length) return rows;
		int[][] out=rows.clone();
		for (int i=segment+1;i<out.length;i++) {
			out[i]=java.util.Arrays.copyOf(rows[i],6);
			out[i][5]=mm;
		}
		return out;
	}
	public static double legTravel(double vertical,double stand,double distance,double rest,double extended) {
		double drop=Math.max(0,vertical-stand+0.55*extended-0.08);
		return Math.min(drop,Math.max(drop*0.65,distance/0.86-rest));
	}
	public int approach(double wanted) {
		if (!Double.isFinite(wanted)) return mm;
		int goal=(int)Math.round(1000*Math.max(0,Math.min(sections,wanted)));
		int step=(int)(TelescopicBoomMath.DEFAULT_SLEW*50);
		return mm+Math.max(-step,Math.min(step,goal-mm));
	}
	public double extension(){return mm*0.001;}
}
