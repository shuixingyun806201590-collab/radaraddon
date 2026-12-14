package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.TelescopicBoomMath;

/** One or more inline slides. Each joint receives the accumulated upstream travel. */
public final class LimbSlide {
	private byte[] groups=new byte[0];
	public int sections, mm, previous;
	public void configure(byte[] counts) {
		if (java.util.Arrays.equals(counts,groups)) return;
		int total=0;
		for (byte count:counts) {
			if (count<0 || count>TelescopicBoomMath.MAX_SECTIONS) throw new IllegalArgumentException("boom count");
			total+=count;
		}
		groups=counts.clone();
		sections=total;
		mm=previous=0;
	}
	byte[] counts(){ return groups.clone(); }
	public int count(int i){ return i>=0 && i<groups.length ? groups[i] : 0; }
	public int[][] geometry(int[][] rows) {
		if (mm==0 || sections==0 || groups.length!=rows.length-1) return rows;
		int[][] out=rows.clone();
		int upstream=0;
		for (int i=1;i<out.length;i++) {
			upstream+=count(i-1);
			if (upstream==0) continue;
			out[i]=java.util.Arrays.copyOf(rows[i],6);
			out[i][5]=(int)Math.round((double)mm*upstream/sections);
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
