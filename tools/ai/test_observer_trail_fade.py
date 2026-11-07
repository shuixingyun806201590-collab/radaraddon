"""Exercise production replay-time fading and independent vehicle/munition trail windows."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
PKG = ROOT / "src/main/java/com/yourname/radaraddon/client/observer/replay"
HARNESS = r'''
package com.yourname.radaraddon.client.observer.replay;
import java.util.*;
public class ReplayTrailFadeChecks {
    static int checks;
    static void check(boolean value,String reason){checks++;if(!value)throw new AssertionError(reason);}
    static ReplayVec3 v(double x){return new ReplayVec3(x,100,0);}
    static ReplayPose p(long id,double x){return new ReplayPose(id,v(x),new ReplayVec3(1,0,0),new ReplayVec3(0,1,0),new ReplayVec3(0,0,1));}
    static ReplayFrame frame(long time,double x){return new ReplayFrame(time,List.of(p(1,x)),List.of(new ReplayProjectile(new UUID(1,2),"test:shot",v(x))));}
    static ReplayClip clip(List<ReplayFrame> frames){return new ReplayClip(3,"minecraft:overworld",0,"stop",List.of(),frames,"");}
    static long shots(List<ReplayTrailSegment> segments){return segments.stream().filter(ReplayTrailSegment::projectile).count();}
    public static void main(String[] args){
        ReplayTrailSegment body=new ReplayTrailSegment(v(0),v(1),1000,1,false,0xffffff);
        ReplayTrailSegment shot=new ReplayTrailSegment(v(0),v(1),1000,0,true,0xffffff);
        check(ReplayTrailFade.alpha(shot,1000,120)==1,"new observation full opacity");
        check(ReplayTrailFade.alpha(shot,4000,120)==.5f,"six-second munition tail half opacity at three seconds");
        check(ReplayTrailFade.alpha(shot,7000,120)==0,"munition tail reaches zero at six seconds");
        check(ReplayTrailFade.alpha(shot,8000,120)==0,"no permanent twelve-percent opacity floor");
        check(ReplayTrailFade.alpha(body,16000,30)==.5f,"vehicle thirty-second tail independent of munition lifetime");
        check(ReplayTrailFade.alpha(body,31000,30)==0,"vehicle tail also expires exactly");
        check(ReplayTrailFade.alpha(body,1000,0)==0,"vehicle trails can be disabled");
        check(ReplayTrailFade.alpha(shot,1000,0)==1,"disabling vehicle trails does not disable munition trails");
        check(ReplayTrailFade.alpha(shot,999,120)==0,"future sample invisible after backward seek");
        check(ReplayTrailFade.alpha(shot,Double.NaN,30)==0,"nonfinite clock rejected");
        check(ReplayTrailFade.alpha(Double.POSITIVE_INFINITY,1000,6000)==0,"infinite clock rejected");
        check(ReplayTrailFade.alpha(1000,Double.NaN,6000)==0,"nonfinite sample rejected");
        check(ReplayTrailFade.alpha(1000,1000,Double.NaN)==0,"nonfinite lifetime rejected");
        check(ReplayTrailFade.alpha(1000,1000,-1)==0,"negative lifetime rejected");
        check(ReplayTrailFade.alpha(null,1000,30)==0,"missing segment rejected");
        check(ReplayTrailFade.vehicleSeconds(999)==120,"bounded vehicle history");
        check(ReplayTrailFade.vehicleSeconds(-3)==0,"negative setting disables");
        check(ReplayTrailFade.vehicleSeconds(1)==5,"nonzero lifetime remains usable");
        float previous=1;
        for(int age=0;age<=6000;age+=100){float alpha=ReplayTrailFade.alpha(shot,1000+age,120);check(alpha>=0&&alpha<=previous,"smooth monotone fade "+age);previous=alpha;}
        float paused=ReplayTrailFade.alpha(shot,3500,120);
        check(paused==ReplayTrailFade.alpha(shot,3500,120),"paused replay retains the same evidence without a wall clock");
        check(ReplayTrailFade.alpha(shot,2000,120)>paused,"backward seek restores recorded trail brightness deterministically");
        check(ReplayTrailFade.headAlpha(1000,1000)==1,"visible head still bright at last sighting");
        check(ReplayTrailFade.headAlpha(1400,1000)==.5f,"disappearance marker fades during eight-tenths second");
        check(ReplayTrailFade.headAlpha(1800,1000)==0,"disappearance marker cannot stay forever");
        check(ReplayTrailFade.headAlpha(Double.NaN,1000)==0,"invalid disappearance clock rejected");

        List<ReplayFrame> frames=new ArrayList<>();
        for(int i=0;i<=100;i++)frames.add(frame(i*100,i));
        ReplayClip source=clip(frames);ReplayTrailWindow window=new ReplayTrailWindow();
        List<ReplayTrailSegment> full=window.update(source,10000,120);
        check(shots(full)==60,"only last six seconds of projectile observations retained");
        check(full.size()-shots(full)==100,"longer vehicle path retained independently");
        check(full.stream().filter(ReplayTrailSegment::projectile).allMatch(s->s.timeMillis()>4000),"expired projectile observations excluded at rebuild");
        List<ReplayTrailSegment> hidden=window.update(source,10000,0);
        check(shots(hidden)==60&&hidden.size()==60,"vehicle off still supplies finite projectile history");
        check(!window.capped(),"turning off vehicle trail does not report a fake truncation");
        // OBS-05 decoys: own colour per type and the DECOY body id, so the player hides them with its own toggle
        List<ReplayFrame> decoyFrames=new ArrayList<>();
        for(int i=0;i<=10;i++)decoyFrames.add(new ReplayFrame(i*100,List.of(),List.of(new ReplayProjectile(new UUID(5,1),"radaraddon:decoy_flare",v(i)),
                new ReplayProjectile(new UUID(5,2),"radaraddon:decoy_chaff",new ReplayVec3(i,90,0)),new ReplayProjectile(new UUID(5,3),"radaraddon:decoy_both",new ReplayVec3(i,80,0)),
                new ReplayProjectile(new UUID(5,4),"test:missile",new ReplayVec3(i,70,0)))));
        List<ReplayTrailSegment> decoys=new ReplayTrailWindow().update(clip(decoyFrames),1000,30);
        check(decoys.size()==40&&decoys.stream().allMatch(ReplayTrailSegment::projectile),"decoy and munition trails are both projectile segments");
        check(decoys.stream().filter(d->d.from().y()==100).allMatch(d->d.bodyId()==ReplayTrailWindow.DECOY&&d.color()==ReplayDecoys.FLARE_COLOR),"flare trail: decoy id, flare colour");
        check(decoys.stream().filter(d->d.from().y()==90).allMatch(d->d.bodyId()==ReplayTrailWindow.DECOY&&d.color()==ReplayDecoys.CHAFF_COLOR),"chaff trail: decoy id, chaff colour");
        check(decoys.stream().filter(d->d.from().y()==80).allMatch(d->d.bodyId()==ReplayTrailWindow.DECOY&&d.color()==ReplayDecoys.BOTH_COLOR),"combined decoy trail colour");
        check(decoys.stream().filter(d->d.from().y()==70).allMatch(d->d.bodyId()==0&&d.color()==ReplayDecoys.MUNITION_COLOR),"munition trail unchanged (id 0, munition orange)");
        check(ReplayDecoys.is("radaraddon:decoy_flare")&&!ReplayDecoys.is("radaraddon:missile")&&!ReplayDecoys.is(null),"decoy kinds by prefix");
        check(ReplayDecoys.flare("radaraddon:decoy_flare")&&!ReplayDecoys.chaff("radaraddon:decoy_flare")&&ReplayDecoys.chaff("radaraddon:decoy_chaff")&&!ReplayDecoys.flare("test:flare"),"flare / chaff split");
        check(ReplayDecoys.label("radaraddon:decoy_flare").equals("热诱饵弹")&&ReplayDecoys.label("radaraddon:decoy_chaff").equals("箔条")
                &&ReplayDecoys.label("radaraddon:decoy_both").contains("红外")&&ReplayDecoys.label("test:missile").equals("test:missile"),"hover labels");
        List<ReplayTrailSegment> shortVehicles=window.update(source,10000,5);
        check(shortVehicles.size()-shots(shortVehicles)==50,"vehicle and projectile cutoffs use separate windows");
        check(window.update(source,5000,30).stream().allMatch(s->s.timeMillis()<=5000),"seeking backward drops future trajectories");
        check(window.update(source,0,30).isEmpty(),"first sample never creates a guessed path");
        List<ReplayTrailSegment> cached=window.update(source,10000,30);
        check(cached==window.update(source,10050,30),"same sampled frame reuses geometry");
        check(window.update(source,40000,30).stream().allMatch(s->ReplayTrailFade.alpha(s,40000,30)==0),"cached final frame cannot render immortal tails");
        List<ReplayFrame> emptyFrames=new ArrayList<>();
        for(int i=0;i<=100;i++)emptyFrames.add(new ReplayFrame(i*100,List.of(),List.of()));
        ReplayClip second=clip(emptyFrames);
        check(window.update(second,10000,30).isEmpty(),"cache identity cannot reuse another clip with same frame/settings");
        ReplayClip cutoff=clip(List.of(frame(0,0),frame(100,1),new ReplayFrame(6050,List.of(),List.of())));
        check(new ReplayTrailWindow().update(cutoff,6050,0).size()==1,"segment ending inside projectile window survives a start just outside cutoff");
        ReplayClip absent=clip(List.of(frame(0,0),frame(100,1),new ReplayFrame(200,List.of(),List.of()),frame(300,3)));
        List<ReplayTrailSegment> gap=new ReplayTrailWindow().update(absent,300,30);
        check(gap.size()==2&&gap.stream().allMatch(s->s.timeMillis()==100),"no trail bridges loss of observation");
        ReplayClip jump=clip(List.of(frame(0,0),frame(100,1000)));
        check(new ReplayTrailWindow().update(jump,100,30).isEmpty(),"teleport does not become a flight path");
        List<ReplayFrame> dense=new ArrayList<>();
        for(int t=0;t<=300;t++){List<ReplayPose> poses=new ArrayList<>();for(int id=1;id<=128;id++)poses.add(p(id,t));dense.add(new ReplayFrame(t*100,poses,List.of()));}
        ReplayTrailWindow capped=new ReplayTrailWindow();
        check(capped.update(clip(dense),30000,120).size()<=ReplayTrailWindow.MAX_SEGMENTS&&capped.capped(),"existing global segment budget retained");
        System.out.println("PASS "+checks+" production replay trail/fade checks; game/GL NOT_RUN");
    }
}
'''


def main():
    javac, java = java_tools()
    names = ["ReplayVec3", "ReplayTrailSegment", "ReplayTrailFade", "ReplayTrailWindow", "ReplayDecoys", "ReplayClip",
             "ReplayFrame", "ReplayPose", "ReplayProjectile", "ReplayVanish", "ReplayBody", "ReplayBlock"]
    with tempfile.TemporaryDirectory(prefix="observer-trail-fade-") as tmp:
        work = Path(tmp)
        probe = work / "ReplayTrailFadeChecks.java"
        probe.write_text(HARNESS, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes),
                        str(PKG.parents[2]/'observer/ReplayCombatEvent.java'), *[str(PKG / f"{name}.java") for name in names], str(probe)], check=True)
        subprocess.run([str(java), "-cp", str(classes),
                        "com.yourname.radaraddon.client.observer.replay.ReplayTrailFadeChecks"], check=True)


if __name__ == "__main__":
    main()
