package com.yourname.radaraddon.audio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.Test;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;
import static org.junit.Assert.*;

/** Decode the shipped events and mix to memory only. */
public class FlightPcmTest {
    private final RadarPcmMixer mixer = new RadarPcmMixer();
    private final byte[] pcm = new byte[4 * BLOCK];

    private int sample(int side) {
        int i = 4*(BLOCK-1)+2*side;
        return (short)((pcm[i]&255) | (pcm[i+1]<<8));
    }

    private static Handle source(String id, boolean loop) {
        Handle h = new Handle(Group.LOOP,loop,false,0,Pose.spatial(-3,0,0,1,0,0,.2,1));
        BattleAcoustics.route(h,id,Group.LOOP,3,false,false);
        return h;
    }

    @Test public void ignitionPowerAndShutdown() throws Exception {
        Path root = Path.of("src/main/resources/assets/radaraddon");
        RadarSoundCatalog files = new RadarSoundCatalog((ns,path)->Files.newInputStream(root.resolve(path)),new Random(9));
        for (String id : List.of("flight_jet_start","flight_jet_loop","flight_jet_stop",
                "flight_prop_start","flight_prop_loop","flight_prop_stop",
                "flight_rotor_start","helirotor","helinear","helifar","flight_rotor_stop")) {
            boolean loop = !id.endsWith("_start") && !id.endsWith("_stop");
            var clip = files.load(id,false);
            assertTrue(id,clip.range()>3);
            if (loop && id.startsWith("flight_")) {
                // Include both sides of the wrap. The old short loop had a 100 ms silent gap.
                short[] wave = clip.samples();
                int quiet = 0;
                for (int i=0; i<wave.length+RATE/20; i++) {
                    quiet = Math.abs(wave[i%wave.length])<64 ? quiet+1 : 0;
                    assertTrue(id,quiet<RATE/20);
                }
            }
            var h = source(id,loop);
            mixer.play(h,clip.samples(),clip.volume(),clip.pitch(),clip.range(),0);
            int blocks = 0, peak = 0;
            while (mixer.active() && blocks < 30*RATE/BLOCK) {
                mixer.render(pcm,BLOCK);
                for (int i=0; i<pcm.length; i+=2) peak=Math.max(peak,Math.abs((short)((pcm[i]&255)|(pcm[i+1]<<8))));
                if (++blocks==2) Pose.spatial(h,3,0,0,1,0,0,.13,1);
                if (loop && blocks*BLOCK>clip.samples().length/clip.pitch()+BLOCK) {
                    assertTrue(id,h.active());
                    Pose.spatial(h,3,0,0,1,0,0,.06,.6);
                    mixer.render(pcm,1);
                    assertTrue(id, mixer.pitch(h)>.6*clip.pitch() && mixer.pitch(h)<clip.pitch());
                    mixer.render(pcm,BLOCK);
                    assertEquals(.6*clip.pitch(),mixer.pitch(h),1e-6);
                    h.stop();
                    mixer.render(pcm,BLOCK);
                    break;
                }
            }
            assertTrue(id,peak>0 && peak<32767);
            assertFalse(id,h.active());
            assertFalse(id,mixer.active());
            System.out.printf(Locale.ROOT,"%s %s %.3fs range=%.0f peak=%d released%n",
                    id,clip.asset(),clip.samples().length/(double)RATE,clip.range(),peak);
        }
    }

    @Test public void propulsionMovesAndYieldsToCockpitAlert() {
        short[] source = new short[BLOCK];
        Arrays.fill(source,(short)10000);
        for (String id : List.of("flight_jet_start","flight_prop_loop","flight_rotor_stop","helirotor","helinear","helifar")) {
            var motor = source(id,true);
            mixer.play(motor,source,1,1,0,0);
            mixer.render(pcm,BLOCK);
            assertEquals(2000,sample(0));
            assertEquals(0,sample(1));
            Pose.spatial(motor,3,0,0,1,0,0,.13,1);
            mixer.render(pcm,BLOCK);
            assertEquals(0,sample(0));
            assertEquals(1300,sample(1));
            Handle alert = new Handle(Group.ALERT,true,false,0,new Pose(0,-1,1,1));
            BattleAcoustics.route(alert,"alarm",Group.ALERT,0,true,false);
            mixer.play(alert,source,1,1,0,0);
            for (int i=0; i<12; i++) mixer.render(pcm,BLOCK);
            assertEquals(10000,sample(0));
            assertEquals(id,390,sample(1),2);
            assertTrue(motor.active());
            alert.stop();
            for (int i=0; i<350; i++) mixer.render(pcm,BLOCK);
            assertEquals(1300,sample(1),3);
            mixer.clear();
        }
    }
}
