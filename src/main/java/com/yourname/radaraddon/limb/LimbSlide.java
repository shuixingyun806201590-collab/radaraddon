package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.TelescopicBoomMath;

/** One or more inline slides. Each joint receives the accumulated upstream travel. */
public final class LimbSlide {
	private byte[] groups=new byte[0];
	public int sections, mm, previous;
	private int[] travel=new int[0], prior=new int[0];
	public int travel(int i){return travel[i];}
	public int prior(int i){return prior[i];}
	int[] snapshot(){return travel.clone();}
	public boolean changed(){return !java.util.Arrays.equals(travel,prior);}
	public void apply(int[] values) {
		if(values.length!=groups.length) throw new IllegalArgumentException("slide layout");
		previous=mm;
		mm=0;
		for(int i=0;i<values.length;i++) {
			prior[i]=travel[i];
			travel[i]=Math.max(0,Math.min(count(i)*1000,values[i]));
			mm+=travel[i];
		}
	}
	void undo() {
		int[] a=travel; travel=prior; prior=a;
		int b=mm; mm=previous; previous=b;
	}
	/** Allocate stride preferentially near the hip and vertical reach near the foot. */
	public int[] targets(double drop,double stride) {
		int[] next=new int[groups.length];
		if(!Double.isFinite(drop+stride)) return snapshot();
		int step=(int)(TelescopicBoomMath.DEFAULT_SLEW*50);
		int total=(int)Math.round(1000*Math.min(sections,Math.max(0,drop+stride)));
		int remain=total, capacity=sections;
		double bias=total>0?(stride-drop)/(stride+drop):0;
		int offset=0;
		for(int i=0;i<groups.length;i++) {
			int cnt=count(i);
			if(cnt==0) continue;
			double rank=1-(2.0*offset+cnt)/sections;
			int goal=(int)Math.round(total*(double)cnt/sections*(1+0.85*bias*rank));
			capacity-=cnt;
			goal=Math.max(remain-capacity*1000,Math.min(remain,Math.min(cnt*1000,goal)));
			next[i]=travel[i]+Math.max(-step,Math.min(step,goal-travel[i]));
			remain-=goal;
			offset+=cnt;
		}
		return next;
	}
	public void configure(byte[] counts) {
		if (java.util.Arrays.equals(counts,groups)) return;
		int total=0;
		for (byte count:counts) {
			if (count<0 || count>TelescopicBoomMath.MAX_SECTIONS) throw new IllegalArgumentException("boom count");
			total+=count;
		}
		groups=counts.clone();
		sections=total;
		travel=new int[counts.length]; prior=new int[counts.length];
		mm=previous=0;
	}
	byte[] counts(){ return groups.clone(); }
	public int count(int i){ return i>=0 && i<groups.length ? groups[i] : 0; }
	public int[][] geometry(int[][] rows) {
		if (mm==0 || sections==0 || groups.length!=rows.length-1) return rows;
		int[][] out=rows.clone();
		int upstream=0;
		for (int i=1;i<out.length;i++) {
			upstream+=travel[i-1];
			if (upstream==0) continue;
			out[i]=java.util.Arrays.copyOf(rows[i],Math.max(6,rows[i].length));
			out[i][5]=upstream;
		}
		return out;
	}
	public static double legTravel(double vertical,double stand,double distance,double rest,double extended) {
		double drop=Math.max(0,vertical-stand+0.55*extended-0.08);
		return Math.min(drop,Math.max(drop*0.65,distance/0.86-rest));
	}
	public double extension(){return mm*0.001;}
}
