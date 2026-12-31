"""PL-010 活动载具离线测试：真实生产类（规则/索引/动作号/状态包编解码）+ 源码约束检查 + 变异。

运行：python tools/ai/test_event_vehicles.py
- 纯类：EventVehRules / EventVehIndex / EventVehAction / EventVehEntryView / EventVehStateView 用 javac 编译，
  FriendlyByteBuf 用最小替身（与 Forge 同语义：readUtf(max) 超长抛异常）。
- 仿真：权限矩阵、5×5 区块固定区边界、旋转锚定船本地区（上下 32）、超距判定（300/跨维/离线）、冷却不缩短、
  10 s 防连点、单实例索引、召唤点不压玩家、召唤朝向、名字/文件名清洗、状态包解码边界。
- 变异：对生产源码做小改动（边界放宽、冷却取小、解码上限删掉等），断言仿真必然失败。
- 旧入口保持无防复制（FullShipIO/剥空/拆块拦截都不许有）、无死亡事件路径、VMod 只反射接入、
  独立通道、主通道未加包、顶层类、VsPhysics、客户端类不进服务端包。
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
PKG = "com/yourname/radaraddon/eventveh/"
CLIENT = "com/yourname/radaraddon/client/eventveh/"
PURE = [
    PKG + "EventVehRules.java",
    PKG + "EventVehIndex.java",
    PKG + "EventVehAction.java",
    PKG + "net/EventVehEntryView.java",
    PKG + "net/EventVehStateView.java",
]

BUF = r'''package net.minecraft.network;
public class FriendlyByteBuf {
 private byte[] a=new byte[64];private int w,r;
 private void put(int b){if(w==a.length)a=java.util.Arrays.copyOf(a,a.length*2);a[w++]=(byte)b;}
 private int get(){if(r>=w)throw new IndexOutOfBoundsException("eof");return a[r++]&0xff;}
 public FriendlyByteBuf writeByte(int b){put(b);return this;}
 public byte readByte(){return (byte)get();}
 public short readUnsignedByte(){return (short)get();}
 public FriendlyByteBuf writeBoolean(boolean b){put(b?1:0);return this;}
 public boolean readBoolean(){return get()!=0;}
 public FriendlyByteBuf writeLong(long v){for(int i=7;i>=0;i--)put((int)(v>>>(i*8)));return this;}
 public long readLong(){long v=0;for(int i=0;i<8;i++)v=(v<<8)|get();return v;}
 public FriendlyByteBuf writeVarInt(int v){while((v&~0x7F)!=0){put((v&0x7F)|0x80);v>>>=7;}put(v);return this;}
 public int readVarInt(){int v=0,s=0,b;do{b=get();v|=(b&0x7F)<<s;s+=7;if(s>35)throw new RuntimeException("VarInt too big");}while((b&0x80)!=0);return v;}
 public FriendlyByteBuf writeVarLong(long v){while((v&~0x7FL)!=0){put((int)((v&0x7F)|0x80));v>>>=7;}put((int)v);return this;}
 public long readVarLong(){long v=0;int s=0,b;do{b=get();v|=(long)(b&0x7F)<<s;s+=7;if(s>70)throw new RuntimeException("VarLong too big");}while((b&0x80)!=0);return v;}
 public FriendlyByteBuf writeUUID(java.util.UUID u){writeLong(u.getMostSignificantBits());writeLong(u.getLeastSignificantBits());return this;}
 public java.util.UUID readUUID(){return new java.util.UUID(readLong(),readLong());}
 public FriendlyByteBuf writeUtf(String s,int max){if(s.length()>max)throw new RuntimeException("String too big (was "+s.length()+" characters, max "+max+")");byte[] b=s.getBytes(java.nio.charset.StandardCharsets.UTF_8);writeVarInt(b.length);for(byte x:b)put(x);return this;}
 public String readUtf(int max){int n=readVarInt();if(n>max*3)throw new RuntimeException("String bytes too long");if(n<0)throw new RuntimeException("negative");byte[] b=new byte[n];for(int i=0;i<n;i++)b[i]=(byte)get();String s=new String(b,java.nio.charset.StandardCharsets.UTF_8);if(s.length()>max)throw new RuntimeException("String too long "+s.length()+" > "+max);return s;}
}
'''

HARNESS = r'''
import com.yourname.radaraddon.eventveh.*;
import com.yourname.radaraddon.eventveh.net.*;
import net.minecraft.network.FriendlyByteBuf;
import java.util.UUID;
public class EventVehHarness {
 static int checks;
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
 static boolean throwsOn(Runnable r){try{r.run();return false;}catch(RuntimeException e){return true;}}
 static double[] quatYaw(double deg){double h=Math.toRadians(deg)/2;return new double[]{0,Math.sin(h),0,Math.cos(h)};}
 // 本地 → 世界（四元数正向），与 worldToLocal 互逆，只在测试里用
 static double[] localToWorld(double lx,double ly,double lz,double[] q,double[] pos,double[] anchor){
  double vx=lx-anchor[0],vy=ly-anchor[1],vz=lz-anchor[2];double qx=q[0],qy=q[1],qz=q[2],qw=q[3];
  double tx=2*(qy*vz-qz*vy),ty=2*(qz*vx-qx*vz),tz=2*(qx*vy-qy*vx);
  return new double[]{vx+qw*tx+(qy*tz-qz*ty)+pos[0],vy+qw*ty+(qz*tx-qx*tz)+pos[1],vz+qw*tz+(qx*ty-qy*tx)+pos[2]};
 }
 public static void main(String[] a){
  // ---- 权限矩阵
  check(EventVehRules.canUse(false,true,true)!=null,"disabled blocks even OP");
  check(EventVehRules.canUse(true,false,false)!=null,"non-op blocked when nonOp off");
  check(EventVehRules.canUse(true,false,true)==null,"op allowed when enabled");
  check(EventVehRules.canUse(true,true,false)==null,"non-op allowed when nonOp on");
  check(EventVehRules.canCapture(false,true,true)!=null,"capture needs enabled activity");
  check(EventVehRules.canCapture(true,true,false)!=null,"capture needs op");
  check(EventVehRules.canCapture(true,false,true)!=null,"capture needs capture mode");
  check(EventVehRules.canCapture(true,true,true)==null,"active + op + capture mode ok");
  check(EventVehRules.OP_LEVEL==2,"op level 2 (user 11-03)");
  // ---- 超距判定（"阵亡"）
  check(EventVehRules.LEASH_DEFAULT==300,"leash default 300");
  check(!EventVehRules.leashBroken(true,true,300.0,300),"exactly 300 is not broken");
  check(EventVehRules.leashBroken(true,true,300.01,300),"over 300 broken");
  check(EventVehRules.leashBroken(true,false,-1,300),"other dimension broken");
  check(!EventVehRules.leashBroken(false,false,99999,300),"offline never judged");
  check(!EventVehRules.leashBroken(true,true,-1,300),"ship not found: not judged");
  check(!EventVehRules.leashBroken(true,true,Double.NaN,300),"NaN not judged");
  check(EventVehRules.leashBroken(true,true,40,5),"leash clamped up to 32 min");
  check(!EventVehRules.leashBroken(true,true,30,5),"under clamped min");
  check(EventVehRules.clampLeash(1)==32&&EventVehRules.clampLeash(99999)==4096,"leash clamp");
  double[] lb={0,60,0,10,70,100};
  check(EventVehRules.distToBox(5,65,50,lb)==0,"inside box distance 0");
  check(Math.abs(EventVehRules.distToBox(13,65,104,lb)-5)<1e-9,"nearest-point distance 3-4-5");
  check(Math.abs(EventVehRules.distToBox(-310,65,50,lb)-310)<1e-9,"nearest point, not centre");
  check(EventVehRules.distToBox(0,0,0,null)<0,"bad box -1");
  // ---- 10 s 防连点（不是冷却）
  check(EventVehRules.summonGapLeftMs(0,1000)==0,"first summon free");
  check(EventVehRules.summonGapLeftMs(1000,5000)==6000,"gap left");
  check(EventVehRules.summonGapLeftMs(1000,11000)==0,"gap over");
  check(EventVehRules.summonGapLeftMs(5000,1000)==0,"clock step back");
  // ---- 冷却
  check(EventVehRules.clampCooldown(-5)==0&&EventVehRules.clampCooldown(9999)==600&&EventVehRules.clampCooldown(30)==30,"cooldown clamp 0..600");
  long now=1_000_000L;
  long u=EventVehRules.cooldownUntil(now,30);check(u==now+30_000,"cooldown until");
  check(EventVehRules.cooldownLeftMs(u,now+10_000)==20_000,"cooldown left");
  check(EventVehRules.cooldownLeftMs(u,u+1)==0,"cooldown never negative");
  long longDeath=now+500_000;check(EventVehRules.extendCooldown(longDeath,now,30)==longDeath,"repeat judgement cannot shorten cooldown");
  check(EventVehRules.extendCooldown(0,now,30)==now+30_000,"leash starts cooldown");
  // ---- 速率
  check(!EventVehRules.rateOk(now,now+999),"rate limit 1/s");
  check(EventVehRules.rateOk(now,now+1000),"rate ok after 1 s");
  check(EventVehRules.rateOk(now,now-50_000),"clock step back does not lock player out");
  // ---- 固定区 5×5 区块
  check(EventVehRules.inFixedZone(10,-4,12,-2)&&EventVehRules.inFixedZone(10,-4,8,-6),"corners inside");
  check(!EventVehRules.inFixedZone(10,-4,13,-4)&&!EventVehRules.inFixedZone(10,-4,10,-7),"3 chunks out");
  check(EventVehRules.inFixedZone(-1,-1,-3,1)&&!EventVehRules.inFixedZone(-1,-1,-4,1),"negative chunk coords");
  int inside=0;for(int x=-10;x<=10;x++)for(int z=-10;z<=10;z++)if(EventVehRules.inFixedZone(0,0,x,z))inside++;
  check(inside==25,"exactly 25 chunks: "+inside);
  // ---- 锚定船：旋转、平移，本地区判定
  double[] box={1000,60,2000,1040,80,2120}; // 船坞盒：中心 (1020,*,2060)，上下各 +32
  double[] anchor={1020,70,2060};
  for(double yaw: new double[]{0,37,90,180,271.5}){
   double[] q=quatYaw(yaw);double[] pos={-512.3,63,880.7};
   // 本地点：中心偏 +39x、甲板上方 +30 → 在区内
   double[] w=localToWorld(1020+39,80+30,2060-39,q,pos,anchor);
   double[] l=EventVehRules.worldToLocal(w[0],w[1],w[2],pos[0],pos[1],pos[2],q[0],q[1],q[2],q[3],anchor[0],anchor[1],anchor[2]);
   check(Math.abs(l[0]-1059)<1e-6&&Math.abs(l[2]-2021)<1e-6,"round trip yaw "+yaw);
   check(EventVehRules.inAnchorZone(l[0],l[1],l[2],box),"inside anchor zone yaw "+yaw);
   double[] w2=localToWorld(1020+41,75,2060,q,pos,anchor);
   double[] l2=EventVehRules.worldToLocal(w2[0],w2[1],w2[2],pos[0],pos[1],pos[2],q[0],q[1],q[2],q[3],anchor[0],anchor[1],anchor[2]);
   check(!EventVehRules.inAnchorZone(l2[0],l2[1],l2[2],box),"41 blocks out of anchor zone yaw "+yaw);
  }
  // 90° 转向：世界 +X 方向 41 格，在旧（不旋转）判定里会出界，旋转后变成本地 Z 方向仍出界；世界 +Z 39 格 → 本地 X
  double[] q90=quatYaw(90);double[] p0={0,0,0};
  double[] lz=EventVehRules.worldToLocal(0,10,39,0,0,0,q90[0],q90[1],q90[2],q90[3],anchor[0],anchor[1],anchor[2]);
  check(Math.abs(lz[2]-anchor[2])<1e-6&&Math.abs(Math.abs(lz[0]-anchor[0])-39)<1e-6,"90 deg maps world z to local x");
  check(EventVehRules.inAnchorZone(1020,80+32,2060,box)&&!EventVehRules.inAnchorZone(1020,80+32.5,2060,box),"top +32");
  check(EventVehRules.inAnchorZone(1020,60-32,2060,box)&&!EventVehRules.inAnchorZone(1020,60-32.5,2060,box),"bottom -32");
  check(!EventVehRules.inAnchorZone(Double.NaN,70,2060,box),"NaN rejected");
  check(!EventVehRules.inAnchorZone(1020,70,2060,null),"no box rejected");
  // ---- 召唤点：保守盒在玩家前方，不压玩家；任何朝向放出的真实盒都在保守盒内
  for(int deg=0;deg<360;deg+=15)for(double hs: new double[]{0.5,2.5,8.5,20}){
   double lx=-Math.sin(Math.toRadians(deg)),lzz=Math.cos(Math.toRadians(deg));
   double[] c=EventVehRules.summonCenter(100.5,64,-200.5,lx,lzz,hs,3,hs*2);
   double[] vb=EventVehRules.summonBox(c,hs,3,hs*2);double[] pb={100.2,64,-200.8,100.8,65.8,-200.2};
   check(!EventVehRules.boxesOverlap(vb,pb),"vehicle box clear of player deg="+deg+" h="+hs);
   check(vb[1]>=65-1e-9,"vehicle bottom above feet deg="+deg);
   check((c[0]-100.5)*lx+(c[2]+200.5)*lzz>0,"vehicle in front deg="+deg);
   for(int yd=0;yd<360;yd+=30){double t=Math.toRadians(yd);double ex=Math.abs(Math.cos(t))*hs+Math.abs(Math.sin(t))*hs*2,ez=Math.abs(Math.sin(t))*hs+Math.abs(Math.cos(t))*hs*2;
    check(ex<=vb[3]-c[0]+1e-9&&ez<=vb[5]-c[2]+1e-9,"rotated footprint inside conservative box");}
  }
  check(EventVehRules.summonCenter(0,0,0,0,0,4,1,4)!=null,"zero look falls back");
  // ---- 召唤朝向：保持载具相对召唤者 = 相对采集 OP
  check(Math.abs(EventVehRules.yawOf(1,0))<1e-12&&Math.abs(EventVehRules.yawOf(0,-1)-Math.PI/2)<1e-12,"yaw convention matches R_y");
  double sy=EventVehRules.spawnYaw(0.3,1.0,1.0);check(Math.abs(sy-0.3)<1e-12,"same look keeps ship yaw");
  sy=EventVehRules.spawnYaw(0.3,0.0,Math.PI/2);check(Math.abs(sy-(0.3+Math.PI/2))<1e-12,"turn with summoner");
  sy=EventVehRules.spawnYaw(3.0,-3.0,3.0);check(sy>=-Math.PI-1e-9&&sy<=Math.PI+1e-9,"wrapped to [-pi,pi]");
  check(EventVehRules.spawnYaw(Double.NaN,0,0)==0.0,"NaN yaw -> 0");
  check(EventVehRules.boxesOverlap(new double[]{0,0,0,2,2,2},new double[]{1,1,1,3,3,3}),"overlap");
  check(!EventVehRules.boxesOverlap(new double[]{0,0,0,2,2,2},new double[]{2,0,0,3,2,2}),"touching is not overlap");
  // ---- 名字 / 玩家 / 文件名
  check("A B".equals(EventVehRules.sanitizeName(" §cA B\n ")),"strip color/control");
  check(EventVehRules.sanitizeName("   ")==null&&EventVehRules.sanitizeName(null)==null,"empty name rejected");
  check(EventVehRules.sanitizeName("x".repeat(80)).length()==32,"name clipped to 32");
  check("steve_1".equals(EventVehRules.normPlayer(" Steve_1 ")),"player lowercased");
  check(EventVehRules.normPlayer("ab")==null&&EventVehRules.normPlayer("a-b-c")==null&&EventVehRules.normPlayer("x".repeat(17))==null,"bad player names");
  check(EventVehRules.safeFileId(UUID.randomUUID().toString()),"uuid file ok");
  check(!EventVehRules.safeFileId("../../level")&&!EventVehRules.safeFileId("ABCDEF00-0000-0000-0000-000000000000")&&!EventVehRules.safeFileId(null),"path traversal blocked");
  // ---- 单实例防复制索引
  EventVehIndex.clear();EventVehIndex.add(42);EventVehIndex.addAll(java.util.List.of(43L,44L));
  check(EventVehIndex.isEventShip(42)&&EventVehIndex.isEventShip(44)&&!EventVehIndex.isEventShip(45),"index lookup");
  check(!EventVehIndex.isEventShip(0)&&!EventVehIndex.isEventShip(-1),"invalid ids never event ships");
  EventVehIndex.add(0);check(EventVehIndex.size()==3,"id 0 never indexed");
  EventVehIndex.removeAll(java.util.List.of(43L,44L));check(EventVehIndex.size()==1&&!EventVehIndex.isEventShip(43),"remove companions");
  EventVehIndex.clear();check(!EventVehIndex.isEventShip(42),"clear on stop");
  // ---- 动作号
  check(EventVehAction.fromId(2)==EventVehAction.SUMMON&&EventVehAction.fromId(10)==EventVehAction.CAPTURE,"action ids");
  check(EventVehAction.fromId(255)==null&&EventVehAction.fromId(-1)==null&&EventVehAction.fromId(9)==null,"unknown action null");
  check(EventVehAction.fromId(23)==null&&EventVehAction.fromId(24)==null&&EventVehAction.fromId(27)==EventVehAction.SET_LEASH,"pvp/keep removed, leash added");
  java.util.Set<Integer> ids=new java.util.HashSet<>();for(EventVehAction x:EventVehAction.values())check(ids.add(x.id)&&x.id>=0&&x.id<255,"unique byte id "+x);
  check(!EventVehAction.SUMMON.opOnly&&!EventVehAction.RECALL.opOnly&&!EventVehAction.OPEN_PANEL.opOnly&&!EventVehAction.REQUEST_STATE.opOnly,"player actions");
  for(EventVehAction x:EventVehAction.values())if(x.id>=10)check(x.opOnly,"management action op only "+x);
  // ---- 状态包编解码与上限
  EventVehStateView s=new EventVehStateView();s.open=1;s.isOp=true;s.enabled=true;s.inZone=true;s.cooldownSec=600;s.leashBlocks=4096;s.backend="未安装 VMod";
  s.zoneSet[1]=true;s.zoneText[1]="区块 1,2";s.anchorShipId=77;s.anchorText="「航母」";s.cooldownLeftMs=12345;s.liveShipId=9;s.hint="在固定区 2";
  for(int i=0;i<EventVehRules.MAX_ENTRIES;i++){EventVehEntryView v=new EventVehEntryView();v.id=UUID.randomUUID();v.name="车"+i;v.ships=i*100;v.sizeX=3;v.sizeY=4;v.sizeZ=5;v.mine=i%2==0;
   for(int b=0;b<EventVehRules.MAX_BINDS;b++)v.bound.add("p"+b+"xx");s.entries.add(v);}
  FriendlyByteBuf buf=new FriendlyByteBuf();s.write(buf);EventVehStateView r=EventVehStateView.read(buf);
  check(r.open==1&&r.isOp&&r.enabled&&r.inZone&&!r.captureMode&&r.cooldownSec==600&&r.leashBlocks==4096&&"未安装 VMod".equals(r.backend),"flags round trip");
  check(r.entries.size()==64&&r.entries.get(63).bound.size()==16&&r.entries.get(5).ships==500&&!r.entries.get(5).mine,"entries round trip");
  check(r.anchorShipId==77&&r.zoneSet[1]&&!r.zoneSet[0]&&r.cooldownLeftMs==12345&&r.liveShipId==9&&"在固定区 2".equals(r.hint),"tail round trip");
  // 编码端裁剪：超长名字/超额条目不会发出
  EventVehStateView big=new EventVehStateView();for(int i=0;i<70;i++){EventVehEntryView v=new EventVehEntryView();v.name="n".repeat(90);big.entries.add(v);}
  FriendlyByteBuf bb=new FriendlyByteBuf();big.write(bb);EventVehStateView br=EventVehStateView.read(bb);
  check(br.entries.size()==64&&br.entries.get(0).name.length()==32,"encoder clips");
  // 解码端拒绝：手写越界包
  check(throwsOn(()->{FriendlyByteBuf x=new FriendlyByteBuf();x.writeByte(3);EventVehStateView.read(x);}),"open 3 rejected");
  check(throwsOn(()->{FriendlyByteBuf x=new FriendlyByteBuf();x.writeByte(0);x.writeVarInt(64);EventVehStateView.read(x);}),"flags rejected");
  check(throwsOn(()->{FriendlyByteBuf x=new FriendlyByteBuf();x.writeByte(0);x.writeVarInt(0);x.writeVarInt(601);EventVehStateView.read(x);}),"cooldown rejected");
  check(throwsOn(()->{FriendlyByteBuf x=prefixLeash(31);x.writeVarInt(0);tail(x);EventVehStateView.read(x);}),"leash below min rejected");
  check(throwsOn(()->{FriendlyByteBuf x=prefixLeash(4097);x.writeVarInt(0);tail(x);EventVehStateView.read(x);}),"leash above max rejected");
  check(!throwsOn(()->{FriendlyByteBuf x=prefixLeash(32);x.writeVarInt(0);tail(x);EventVehStateView.read(x);}),"leash 32 accepted");
  check(throwsOn(()->{FriendlyByteBuf x=prefix();x.writeVarInt(65);for(int i=0;i<65;i++){entryHead(x,1);x.writeVarInt(0);}tail(x);EventVehStateView.read(x);}),"65 entries rejected");
  check(!throwsOn(()->{FriendlyByteBuf x=prefix();x.writeVarInt(64);for(int i=0;i<64;i++){entryHead(x,1);x.writeVarInt(0);}tail(x);EventVehStateView.read(x);}),"64 hand-written entries accepted");
  check(throwsOn(()->{FriendlyByteBuf x=prefix();x.writeVarInt(-1);EventVehStateView.read(x);}),"negative entries rejected");
  check(throwsOn(()->{FriendlyByteBuf x=prefix();x.writeVarInt(1);entryHead(x,5);x.writeVarInt(17);for(int i=0;i<17;i++)x.writeUtf("pl"+i,16);tail(x);EventVehStateView.read(x);}),"17 binds rejected");
  check(throwsOn(()->{FriendlyByteBuf x=prefix();x.writeVarInt(1);x.writeUUID(new UUID(0,0));x.writeUtf("a",32);x.writeVarInt(-7);EventVehStateView.read(x);}),"negative size rejected");
  check(throwsOn(()->{FriendlyByteBuf x=prefix();x.writeVarInt(1);x.writeUUID(new UUID(0,0));x.writeUtf("a".repeat(33),40);EventVehStateView.read(x);}),"long name rejected");
  System.out.println("event vehicles harness: "+checks+" checks passed");
 }
 static FriendlyByteBuf prefix(){return prefixLeash(300);}
 static FriendlyByteBuf prefixLeash(int leash){FriendlyByteBuf x=new FriendlyByteBuf();x.writeByte(0);x.writeVarInt(0);x.writeVarInt(30);x.writeVarInt(leash);x.writeUtf("",64);
  for(int i=0;i<2;i++){x.writeBoolean(false);x.writeUtf("",64);}x.writeLong(0);x.writeUtf("",64);return x;}
 static void tail(FriendlyByteBuf x){x.writeVarLong(0);x.writeLong(0);x.writeUUID(new UUID(0,0));x.writeUtf("",96);}
 static void entryHead(FriendlyByteBuf x,int size){x.writeUUID(new UUID(0,0));x.writeUtf("a",32);for(int i=0;i<4;i++)x.writeVarInt(size);x.writeBoolean(false);x.writeBoolean(false);}
}
'''

MUTANTS = [
    (PKG + "EventVehRules.java", "<= ZONE_HALF_CHUNKS && Math.abs(playerCz - zoneCz) <= ZONE_HALF_CHUNKS",
     "<= ZONE_HALF_CHUNKS + 1 && Math.abs(playerCz - zoneCz) <= ZONE_HALF_CHUNKS", "fixed zone widened"),
    (PKG + "EventVehRules.java", "return Math.max(currentUntil, cooldownUntil(nowMs, seconds));",
     "return cooldownUntil(nowMs, seconds);", "repeat judgement shortens cooldown"),
    (PKG + "EventVehRules.java", "if (!online) return false;", "", "offline player judged"),
    (PKG + "EventVehRules.java", "if (!sameDim) return true;", "if (!sameDim) return false;", "cross-dimension not judged"),
    (PKG + "EventVehRules.java", "return distToNearest > clampLeash(leash);", "return distToNearest >= clampLeash(leash);", "leash boundary off by one"),
    (PKG + "EventVehRules.java", "double dx = Math.max(Math.max(box[0] - px, 0.0), px - box[3]);",
     "double dx = px - (box[0] + box[3]) * 0.5;", "distance to centre instead of nearest point"),
    (PKG + "EventVehRules.java", "if (!isOp && !nonOpAllowed) return", "if (false) return", "non-op gate removed"),
    (PKG + "EventVehRules.java", "double ix = -qx, iy = -qy, iz = -qz, iw = qw;",
     "double ix = qx, iy = qy, iz = qz, iw = qw;", "anchor ignores rotation direction"),
    (PKG + "EventVehRules.java", "return ly >= box[1] - ANCHOR_BELOW && ly <= box[4] + ANCHOR_ABOVE;",
     "return true;", "anchor vertical unbounded"),
    (PKG + "EventVehRules.java", "public static final double ANCHOR_ABOVE = 32.0;", "public static final double ANCHOR_ABOVE = 96.0;", "anchor +96 instead of +32"),
    (PKG + "EventVehRules.java", "return nowMs - lastMs >= RATE_MS || nowMs < lastMs;", "return true;", "no rate limit"),
    (PKG + "EventVehRules.java", "return Math.max(0L, SUMMON_GAP_MS - (nowMs - lastSummonMs));", "return 0L;", "no summon gap"),
    (PKG + "EventVehRules.java", "double ahead = SUMMON_AHEAD + r * (Math.abs(dx) + Math.abs(dz));",
     "double ahead = SUMMON_AHEAD + r;", "diagonal conservative box overlaps player"),
    (PKG + "EventVehRules.java", "double r = Math.hypot(Math.abs(hx), Math.abs(hz));\n        double h = Math.abs(hy);",
     "double r = Math.max(Math.abs(hx), Math.abs(hz));\n        double h = Math.abs(hy);", "conservative box misses rotated footprint"),
    (PKG + "EventVehRules.java", "double y = shipYaw + (summonerYaw - opYaw);", "double y = shipYaw;", "summon ignores summoner facing"),
    (PKG + "EventVehIndex.java", "if (shipId > 0L) IDS.add(shipId);", "IDS.add(shipId);", "index stores id 0"),
    (PKG + "net/EventVehStateView.java", "if (n < 0 || n > EventVehRules.MAX_ENTRIES) throw",
     "if (n < 0) throw", "entry count unbounded"),
    (PKG + "net/EventVehStateView.java", "if (leash < EventVehRules.LEASH_MIN || leash > EventVehRules.LEASH_MAX) {",
     "if (leash < 0) {", "leash decode unbounded"),
    (PKG + "net/EventVehEntryView.java", "if (n < 0 || n > EventVehRules.MAX_BINDS) throw",
     "if (n < 0) throw", "bind count unbounded"),
    (PKG + "EventVehRules.java", "if (c == '\u00a7') { i++; continue; }", "", "color codes kept"),
]


def build(tmp, overrides=None):
    overrides = overrides or {}
    src = Path(tmp) / "src"
    out = Path(tmp) / "out"
    if src.exists():
        shutil.rmtree(src)
    if out.exists():
        shutil.rmtree(out)
    files = []
    for rel in PURE:
        text = overrides.get(rel) or (SRC / rel).read_text(encoding="utf-8")
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")
        files.append(str(p))
    p = src / "net/minecraft/network/FriendlyByteBuf.java"
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(BUF, encoding="utf-8")
    files.append(str(p))
    h = src / "EventVehHarness.java"
    h.write_text(HARNESS, encoding="utf-8")
    files.append(str(h))
    out.mkdir(parents=True)
    c = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True)
    if c.returncode != 0:
        return False, "javac failed:\n" + c.stdout + c.stderr
    r = subprocess.run(["java", "-cp", str(out), "EventVehHarness"], capture_output=True, text=True)
    return r.returncode == 0, (r.stdout + r.stderr).strip()


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8")


def strip_comments(t):
    t = re.sub(r"/\*.*?\*/", "", t, flags=re.S)
    t = re.sub(r"//[^\n]*", "", t)
    return re.sub(r'"(?:\\.|[^"\\])*"', '""', t)


def source_checks():
    fails = []
    def need(ok, why):
        if not ok:
            fails.append(why)
    # 用户 11-03：取消防复制 —— 其他系统不许认活动实例
    for rel in ("com/yourname/radaraddon/shipyard/FullShipIO.java", "com/yourname/radaraddon/shipyard/ShipYardOps.java",
                "com/yourname/radaraddon/blueprint/BlueprintIO.java"):
        need("eventveh" not in read(rel), rel + " must not reference event vehicles (anti-dupe removed)")
    mod = read("com/yourname/radaraddon/RadarAddonMod.java")
    need("EventVehNetwork.register()" in mod, "EventVehNetwork not registered")
    main = read("com/yourname/radaraddon/network/RadarAddonNetwork.java")
    need("EventVeh" not in main, "main channel must not get event packets")
    net = read(PKG + "net/EventVehNetwork.java")
    need('new ResourceLocation("radaraddon", "event")' in net and 'PROTOCOL = "1"' in net, "channel radaraddon:event protocol 1")
    need(len(re.findall(r"registerMessage\(", net)) == 2, "event channel has exactly 2 packets")
    sd = read(PKG + "EventVehSavedData.java")
    need('NAME = "radaraddon_event_vehicles"' in sd, "saved data key")
    hits = [p for p in SRC.rglob("*.java") if "radaraddon_event_vehicles" in p.read_text(encoding="utf-8", errors="ignore")]
    need(len(hits) == 1, "saved data key unique: %s" % hits)
    allsrv = "".join(strip_comments(p.read_text(encoding="utf-8")) for p in (SRC / PKG).rglob("*.java"))
    legacy = "".join(strip_comments(p.read_text(encoding="utf-8")) for p in (SRC / PKG).rglob("EventVeh*.java"))
    need("sanitize(" not in legacy and "EventLoadout" not in legacy, "legacy vehicles keep their original inventory")
    fleet = strip_comments(read(PKG + "EventFleet.java"))
    need("EventBlueprint.sanitize(result.data" in fleet and "EventBlueprint.sanitize(EventVehLibrary.read(path)" in fleet,
         "competition entries must be stripped on both capture and approval")
    for bad in ("FullShipIO", "AircraftBlueprint", "BlueprintImportScan", "ShipYardCaptureGuard",
                "AiDiscardDropCleanup", "LivingDeathEvent", "BreakEvent", "EntityJoinLevelEvent", "VSGameUtilsKt", "VSCompat"):
        need(bad not in allsrv, "server package must not use " + bad)
    need("import net.spaceeye" not in allsrv, "VMod only via reflection (optional dependency)")
    vm = re.sub(r"/\*.*?\*/", "", read(PKG + "EventVehVModBackend.java"), flags=re.S)
    for k in ('"makeFrom$default"', '"makeFrom"', '"placeAt$default"', '"placeAt"', '"writeSchematicToBuffer"',
              '"getSchematicFromBytes"', "0x10", "0x20", "Proxy.newProxyInstance", "ClassNotFoundException"):
        need(k in vm, "VMod backend: " + k)
    need("invoke(null, schem, level, null," in vm, "VMod called with null player (pure server)")
    ops = strip_comments(read(PKG + "EventVehOps.java"))
    h = ops.split("public static void handle(", 1)[1]
    need(h.index("EventPlatform.active(p.server)") < h.index("switch (pkt.action)") and
         "pkt.action != EventVehAction.REQUEST_STATE" in h, "competition rejects legacy writes")
    need(h.index("pkt.action.opOnly && !op") < h.index("switch (pkt.action)"), "op check before dispatch")
    need(h.index("rateOk") < h.index("switch (pkt.action)"), "rate check before dispatch")
    summon = ops.split("static String summon(", 1)[1].split("private static String finishSummon(", 1)[0]
    order = ["canUse", "unavailableReason", "isBound", "cooldownLeftMs", "summonGapLeftMs", "pending(", "zoneOf",
             "BACKEND.inspect", "checkSpace", "deleteLive", "BACKEND.spawn"]
    pos = [summon.find(k) for k in order]
    need(all(x >= 0 for x in pos) and pos == sorted(pos), "summon order: %s" % dict(zip(order, pos)))
    need("if (!deleteLive(p.server, old)) return" in summon, "old instance deleted before new spawn (single instance)")
    need("cooldownUntil" not in summon, "manual summon must not start cooldown (user 11-03)")
    need("lastSummon.put" in summon, "10 s anti-spam recorded")
    fin = ops.split("private static String finishSummon(", 1)[1].split("static String checkSpace(", 1)[0]
    need("putLive" in fin, "instance registered after VMod callback")
    leash = ops.split("public static void checkLeash(", 1)[1].split("static boolean deleteLive(", 1)[0]
    need("leashBroken" in leash and "distToBox" in leash and "cooldownUntil.put" in leash and "deleteLive" in leash,
         "leash: nearest-point distance -> delete + cooldown")
    need("getPlayer(l.player)" in leash, "leash uses online player only")
    cap_ops = ops.split("static String capture(", 1)[1].split("private static String finishCapture(", 1)[0]
    need("canCapture" in cap_ops and "verifyAimedShip" in cap_ops and "BACKEND.capture" in cap_ops, "capture checks + VMod")
    ev = strip_comments(read(PKG + "EventVehEvents.java"))
    need("checkLeash" in ev and "sweep" in ev, "events drive leash + sweep")
    for p in (SRC / PKG).rglob("*.java"):
        t = strip_comments(p.read_text(encoding="utf-8"))
        decl = re.findall(r"\b(class|enum|record|interface)\s+[A-Z]\w*", t)
        need(len(decl) == 1, "%s: top-level only, found %s" % (p.name, decl))
        need("new " not in t or not re.search(r"new\s+[\w.<>]+\([^;()]*\)\s*\{", t), "%s: no anonymous classes" % p.name)
        need("client." not in t.replace("com.yourname.radaraddon.client.eventveh.EventVehClient.onState", ""),
             "%s: server package must not touch client classes" % p.name)
    phys = read("com/yourname/radaraddon/client/screen/PhysDiagScreen.java")
    tab = phys.split('Component.literal("活动")', 1)
    need(len(tab) == 2 and "SelectableButton" in tab[0][-200:] and "EventVehAction.REQUEST_STATE, null, 0L, 1" in tab[1][:400],
         "vsphys tab opens event admin page")
    rend = strip_comments(read(CLIENT + "EventVehWorldRenderer.java"))
    guard = strip_comments(read("com/yourname/radaraddon/client/ImmediateMeshGuard.java"))
    need('MESH = ImmediateMeshGuard.worldGlow(' in rend and "MESH.begin(" in rend and
         "MESH.drawIfBuilding()" in rend and "new WorldColorBuffer(" in guard and
         "Tesselator" not in rend+guard, "world render uses own guarded buffer")
    need("finally" in rend and "depthMask(true)" in rend.split("finally", 1)[1], "render state restored in finally")
    scr = strip_comments(read(CLIENT + "EventVehScreen.java"))
    need("RadarGuiTheme.drawWindow" in scr and "RadarGuiTheme.SelectableButton" in scr and "RadarGuiTheme.PrimaryButton" in scr,
         "screen uses vsphys theme")
    need("Button.builder" not in scr, "no vanilla buttons in event screen")
    need("setScreen(parent)" in scr, "back returns to vsphys")
    keys = read(CLIENT + "EventVehKeys.java")
    need("event.register(CAPTURE)" in keys and "event.register(PANEL)" in keys, "keys registered")
    cli = read(CLIENT + "EventVehClient.java")
    need("view.open == 1 && view.isOp" in cli, "admin screen only for OP state")
    tgt = strip_comments(read(CLIENT + "EventVehTarget.java"))
    need("s.isOp && s.enabled && s.captureMode && !EventVehKeys.CAPTURE.isUnbound()" in tgt
         and "EventVehAction.CAPTURE" in tgt and "if (active())" in tgt,
         "automatic selection requires op, activity, capture and a bound key")
    cdir = SRC / CLIENT
    if cdir.exists():
        for p in cdir.rglob("*.java"):
            t = strip_comments(p.read_text(encoding="utf-8"))
            decl = re.findall(r"\b(class|enum|record|interface)\s+[A-Z]\w*", t)
            need(len(decl) == 1, "%s: top-level only, found %s" % (p.name, decl))
    return fails


def main():
    fails = source_checks()
    for f in fails:
        print("SOURCE FAIL:", f)
    with tempfile.TemporaryDirectory() as tmp:
        ok, out = build(tmp)
        print(out)
        if not ok:
            print("HARNESS FAIL")
            sys.exit(1)
        killed = 0
        for rel, old, new, why in MUTANTS:
            text = read(rel)
            if old not in text:
                print("MUTANT SETUP FAIL (pattern missing):", why)
                fails.append("mutant pattern missing: " + why)
                continue
            mok, mout = build(tmp, {rel: text.replace(old, new, 1)})
            if mok:
                print("MUTANT SURVIVED:", why)
                fails.append("mutant survived: " + why)
            else:
                killed += 1
        print("mutants killed: %d/%d" % (killed, len(MUTANTS)))
    if fails:
        print("FAIL (%d)" % len(fails))
        sys.exit(1)
    print("PASS")


if __name__ == "__main__":
    main()
