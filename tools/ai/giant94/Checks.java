package com.yourname.radaraddon.vehicle.wheel;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public class Checks implements TrackCrushWorld {
	static int checks;
	static void check(boolean ok, String label) {
		if (!ok) throw new AssertionError(label);
		checks++;
	}
	private static final TrackCrushBlock AIR = new TrackCrushBlock(true,false,true,false,false,false,0,1,false,false);
	private static final TrackCrushBlock SOIL = TrackCrushBlock.of(0.6,1,true);
	private final Map<Long,TrackCrushBlock> map = new HashMap<>();
	int limit = 100;
	public boolean loaded(int x,int y,int z) { return z < limit; }
	public boolean solid(int x,int y,int z) { return block(x,y,z,1).solid(); }
	public double top(int x,int y,int z) { return solid(x,y,z) ? 1 : 0; }
	public TrackCrushBlock block(int x,int y,int z,int thick) {
		check(loaded(x,y,z),"unloaded lookup");
		return map.getOrDefault(BlockPos.asLong(x,y,z), y < 64 ? SOIL : AIR);
	}
	void put(int x,int y,int z,TrackCrushBlock b) { map.put(BlockPos.asLong(x,y,z),b); }
	static WheelSpec spec(double speed, long deck, double brake) {
		WheelKind k = WheelKind.TRACK_GIANT;
		WheelCommand cmd = new WheelCommand(brake,0,1,speed,3);
		return new WheelSpec(1,new WheelVec(0,64+k.anchorY,0),new WheelVec(0,0,1),k,
				new WheelGround(0,0,0,1,-4,new double[]{64,64,64,64,64,64,64,64,64},1,new double[]{-3,1,1,0,0,1,3,1,1}),
				cmd,1,deck);
	}
	static GiantGrade snapshot(WheelSpec... specs) {
		WheelBodyState body = new WheelBodyState(WheelVec.ZERO,WheelVec.ZERO,WheelFrame.IDENTITY,WheelVec.ZERO,WheelVec.ZERO,730000);
		double[] a = new double[specs.length];
		java.util.Arrays.fill(a,100);
		return GiantGrade.capture(body,specs,new WheelStepResult(WheelVec.ZERO,WheelVec.ZERO,a,a,a,a,specs.length,0,0,0),1);
	}
	void grade() {
		GiantGrade g = snapshot(spec(4,0,0));
		int[] out = new int[GiantGrade.MAX_BLOCKS*3];
		check(g.sweep(this,2,out)==0,"flat");
		put(0,64,4,SOIL);
		put(0,65,4,SOIL);
		check(g.sweep(this,2,out)==2 && out[1]==65 && out[4]==64,"two-layer stalled start, top first");
		check(g.sweep(this,200000000,out)==0,"expired");
		check(snapshot(spec(-4,0,0)).sweep(this,2,out)==0,"opposite");
		put(0,64,-5,SOIL);
		check(snapshot(spec(-4,0,0)).sweep(this,2,out)==1,"reverse");
		check(snapshot(spec(4,0,1))==null && snapshot(spec(0,0,0))==null,"brakes or idle");
		check(snapshot(spec(4,2,0))==null && snapshot(spec(4,0,0),spec(-4,0,0))==null,"deck or pivot");
		limit = 5;
		check(g.sweep(this,2,out)==0,"unknown exit");
		limit = 100;
		for (int m=0;m<7;m++) {
			put(0,65,4,new TrackCrushBlock(true,m==0,false,m==1,m==2,true,m==3?-1:m==4?50:1,1,false,m==5,m==6));
			check(g.sweep(this,2,out)==0,"unsafe top "+m);
		}
		put(0,65,4,SOIL);
		put(0,66,4,SOIL);
		check(g.sweep(this,2,out)==0,"high wall");
		map.clear();
		for (int i=4;i<=10;i++) put(0,64,i,SOIL);
		check(g.sweep(this,2,out)==0,"no mining");
		map.clear();
		for (int x=-3;x<=3;x++) for (int z=2;z<=4;z++) for (int y=64;y<=65;y++) put(x,y,z,SOIL);
		check(g.sweep(this,2,out)==16,"budget");
		for (int i=0;i<48;i+=3) check(out[i]>=-2 && out[i]<2,"width");
		map.clear();
		double d=Math.sqrt(0.5);
		GiantGrade diag=new GiantGrade(new WheelVec(5,64,5), new WheelVec(d,0,d),2,0.8,1);
		put(5,64,5,SOIL);
		check(diag.sweep(this,2,out)==1,"diagonal");
	}
	static void damage() {
		GiantLayout l = new GiantLayout(Direction.SOUTH,0,0,0,new GiantKind[]{GiantKind.ROAD,GiantKind.SUSP},
				new int[]{0,0},new int[]{0,2},new BlockPos[]{BlockPos.ZERO,new BlockPos(0,2,0)});
		GiantDamage d=new GiantDamage(), remote=new GiantDamage();
		d.fit(l,256);
		remote.sync(d.save(),l,Long.MIN_VALUE);
		check(d.partAt(l,null,40,16)==1 && d.partAt(l,null,16,16)==0,"separate strut and wheel");
		check(spec(3,0,0).cmd().giantGrip()==5 && !d.disabled(l),"intact");
		WheelVec fw = new WheelVec(0,0,-1);
		GroundDriveOverride ai = GroundDriveOverride.drive(12,10,0,fw,WheelVec.ZERO,11);
		for (int side : new int[]{-1,1}) {
			WheelVec pos = new WheelVec(side*4,0,0);
			WheelCommand command = GroundDriveOverride.command(ai,12,WheelKind.TRACK_GIANT,pos,fw,0,0,1,0,3,0,Double.NaN,0);
			check(command.driveSpeed()==7-side && (command.track()&WheelCommand.AI_DRIVE)!=0,"AI side and governor");
			GroundDriveOverride pivot = GroundDriveOverride.drive(3,-3,0,fw,WheelVec.ZERO,11);
			WheelCommand pivoted = GroundDriveOverride.command(pivot,12,WheelKind.TRACK_GIANT,pos,fw.mul(-1),0,0,1,0,3,0,Double.NaN,0);
			check(pivoted.driveSpeed()==side*0.8,"reversed assembly pivot");
			check(!GroundDriveOverride.command(ai,12,WheelKind.TRACK_GIANT,pos,fw,0,0,1,0,3,0,Double.NaN,WheelCommand.TRACK_NO_DRIVE).driving(),"AI broken side off");
		}
		d.wheelHit(1,55);
		check((d.roadFlags(l,0)&WheelCommand.GIANT_WORN)!=0,"worn");
		d.wheelHit(1,55);
		int flags=d.roadFlags(l,0);
		check((flags&WheelCommand.GIANT_COLLAPSED)!=0 && (flags&WheelCommand.TRACK_NO_DRIVE)!=0 && !d.wheelGone(0) && d.state()==TrackDamage.OK,"collapse");
		remote.sync(d.save(),l,90);
		remote.sync(d.save(),l,95);
		check(remote.disabled(l) && remote.brokenStruts(l)==1 && remote.lossAge(1,96,0.5f)==6.5,"clock retained");
		GiantDamage reconnect=new GiantDamage();
		reconnect.sync(d.save(),l,Long.MIN_VALUE);
		check(reconnect.lossAge(1,97,0)>22,"no replay");
		d.breakBelt();
		remote.sync(d.save(),l,100);
		check(remote.lossAge(-1,103,0)==3 && !d.roll(2) && d.roll(1),"unwind");
		d.repairAll();
		remote.sync(d.save(),l,110);
		check(!remote.disabled(l) && !remote.damaged() && remote.roadFlags(l,0)==0 && remote.lossAge(1,112,0)>22,"repair");
	}
	public static void main(String[] args) {
		new Checks().grade();
		damage();
		System.out.println("PASS giant94 grade, guards, damage, sync, clocks incl. "+checks+" assertions");
	}
}
