package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.client.perf.FlightTraceContext;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Run with assertions on the main classpath. Optional args: a baseline CSV and "pulse"
 * if the continuity attachment is on the test JVM classpath. No game or GPU required. */
public final class FrameEvidenceCheck {
    private static Field field(String name) throws ReflectiveOperationException {
        Field f = DhGroundFrameTrace.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    private static int index(String name) throws ReflectiveOperationException {
        return field(name).getInt(null);
    }
    public static void main(String[] args) throws Exception {
        if (!FrameEvidenceCheck.class.desiredAssertionStatus()) throw new IllegalStateException("use -ea");
        long[] a = {10,11,12,13,14,-1,0,0,1,0,1};
        assert DhGroundFrameEvidence.classify(a,0,1,1) == 2;
        assert DhGroundFrameEvidence.classify(a,0,2,1) == 0;
        assert DhGroundFrameEvidence.classify(a,0,1,0) == 0;
        a[7]=1;
        assert DhGroundFrameEvidence.classify(a,0,1,1) == 1;
        for (int i:new int[]{0,1,2,3,4,7,8,10}) {
            long was=a[i];
            a[i]=i<5?-1:2;
            assert DhGroundFrameEvidence.classify(a,0,1,1) == 0;
            a[i]=was;
        }
        a[2]=15;
        assert DhGroundFrameEvidence.classify(a,0,1,1) == 0;

        var pulse = new DhGroundFrameEvidence();
        pulse.begin();
        if (args.length>1 && args[1].equals("pulse")) {
            var method=Class.forName("haihou.frame.continuity.FramePulse").getMethod("present",int.class,boolean.class);
            method.invoke(null,0,false);
            method.invoke(null,1000001003,true);
            method.invoke(null,-1,true);
            pulse.sample(a,0);
            assert a[0]==2 && a[1]==1;
            pulse.sample(a,0);
            assert a[0]==0 && a[1]==0;
        } else {
            pulse.sample(a,0);
            assert a[0]==-1 && a[1]==-1;
        }

        int width=index("W"), extra=index("C_DETAIL");
        long[] batch=new long[3*width];
        CombatPerfProbe.enable(true);
        CombatPerfProbe.admitted(true,CombatPerfProbe.start(),false);
        CombatPerfProbe.admitted(true,CombatPerfProbe.start(),true);
        CombatPerfProbe.admitted(false,CombatPerfProbe.start(),true);
        CombatPerfProbe.simulated(3,17,41);
        CombatPerfProbe.guided(121);
        CombatPerfProbe.max(CombatPerfProbe.SERVER_GAP_NS,17_000_000_000L);
        CombatPerfProbe.max(CombatPerfProbe.SERVER_GAP_NS,123);
        CombatPerfProbe.drainDetails(batch,extra);
        CombatPerfProbe.drainDetails(batch,width+extra);
        assert batch[extra]==17_000_000_000L && batch[width+extra]==0;
        assert batch[extra+1]==1 && batch[extra+3]==1;
        assert batch[extra+5]==1 && batch[extra+6]==121;
        assert batch[extra+7]==3 && batch[extra+8]==17 && batch[extra+9]==41;
        CombatPerfProbe.enable(false);
        CombatPerfProbe.simulated(4,2,1);
        CombatPerfProbe.drainDetails(batch,2*width+extra);
        assert batch[2*width+extra+7]==0;
        for (int i=0;i<3;i++) {
            batch[i*width+index("C_START")]=16_000_000*i;
            batch[i*width+index("C_WHOLE")]=16_000_000;
            batch[i*width+index("C_VERIFY")]=2;
            batch[i*width+index("C_PRESENT")]=i==1?2:1;
            batch[i*width+index("C_GENERATED")]=i==1?1:0;
            batch[i*width+index("C_TAIL")+8]=1;
        }
        ((long[][])field("pages").get(null))[0]=batch;
        field("n").setInt(null,3);
        String report=DhGroundFrameTrace.report();
        assert report.contains("Verified scene renders including stalls: n=3 flip_bypass=3 rate=62.50");
        assert report.contains("successful presents=4") && report.contains("generated=1");
        assert report.contains("longest gap between completed ticks 17000.00");
        assert report.contains("Launch windows:") && report.contains("event_to_500ms n=3");
        String[] csv=DhGroundFrameTrace.csv().split("\n");
        assert csv.length==4 && csv[0].split(",",-1).length==csv[1].split(",",-1).length;
        if(args.length>0) try(var input=Files.newBufferedReader(Path.of(args[0]))) {
            String old=input.readLine();
            assert csv[0].startsWith(old+",");
            var cols=Arrays.asList(old.split(","));
            int t=cols.indexOf("level_event_end_ms"),gap=cols.indexOf("gap_2s");
            int n=0, scenes=0, active=0;
            String row;
            FlightTraceContext.reset();
            while((row=input.readLine())!=null) {
                String[] cells=row.split(",",-1);
                for(int i=0;i<11;i++) a[i]=cells[t+i].isEmpty()?-1:Math.round(Double.parseDouble(cells[t+i])*(i<5?1e6:1));
                // Old traces lack the exact tick event counters; assume one pair if stamps exist.
                boolean verified=DhGroundFrameEvidence.classify(a,0,1,1)!=0;
                if(verified) scenes++;
                if(FlightTraceContext.interval(1,cells[gap].equals("1"),verified)==0) active++;
                n++;
            }
            System.out.printf("baseline n=%d scene_candidates=%d non_gap_candidates=%d%n",n,scenes,active);
        }
        System.out.println("PASS scene evidence, raw flip preservation, presentation deltas, admission/flight separation, CSV append, server heartbeat");
    }
}
