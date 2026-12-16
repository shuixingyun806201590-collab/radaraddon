#!/usr/bin/env python3
"""Exercise real CloudMotion and extracted renderer uploads/recovery draw body.

The numeric oracle uses arbitrary-precision absolute time/position, not the
production modular algorithm. Recording fixtures supply world/camera inputs,
matrices, depth bindings and GL calls; they do not implement recovery decisions.
Emitted scenarios feed actual Java uniforms and draw decisions into GL tests.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client/cloud"
MOTION = "src/main/java/" + PACKAGE + "/CloudMotion.java"
RENDERER = "src/main/java/" + PACKAGE + "/CumulusRenderer.java"


def method(source, name):
    start = source.index("    private static void " + name + "(")
    opening = source.index("{", start)
    depth = 1
    end = opening + 1
    while depth:
        if end >= len(source):
            raise ValueError("Unclosed production method " + name)
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


def draw_body(source):
    """Keep the actual AFTER_LEVEL try body, including its successful commit.

    Stage dispatch, depth capture and the surrounding catch/finally stay outside
    this narrow executable fixture. The draw's control flow is copied verbatim.
    """
    start = source.index("if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL")
    opening = source.index("try {", start) + len("try ")
    depth, end = 1, opening + 1
    while depth:
        if end >= len(source):
            raise ValueError("Unclosed production AFTER_LEVEL draw body")
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[opening + 1:end - 1]


JAVA = r'''
package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.WeatherMotion;
import java.math.*;
import java.util.*;

public final class CloudMotionProbe {
    private static final int quality = 1; // standard preset
    private static final int[] PERIODS = {
            96000, 384000, 48000, 20000, 192000, 80000, 8000, 40000, 900, 7200, 24000};
    private static final String[] NAMES = {
            "WeatherPhase", "StormWeatherPhase", "PatchLargePhase", "PatchSmallPhase",
            "StormPatchLargePhase", "StormPatchSmallPhase", "BodyPhase", "StormBodyPhase",
            "DetailPhase", "StormDetailPhase", "StratusPhase"};
    private static final double PHASE_ERROR = 0x1.0p-24;
    private static final Map<String,Integer> groups = new LinkedHashMap<>();
    private static final List<String> failures = new ArrayList<>();
    private static int checks, failed;
    private static String group;
    private static final MatrixFixture INVERSE_PROJECTION = new MatrixFixture(), INVERSE_VIEW = new MatrixFixture(), CURRENT = new MatrixFixture();
    private static final MatrixFixture PREVIOUS = new MatrixFixture(), PREVIOUS_INVERSE = new MatrixFixture();
    private static final int GL_TEXTURE_3D = 32879, noise = 17, shape = 23;
    private static final float skyR = .61f, skyG = .72f, skyB = .85f;
    private static final Map<Integer,int[]> bindings = new LinkedHashMap<>();
    private static final int GL_TEXTURE_2D=3553,GL_SCISSOR_TEST=1,GL_DEPTH_TEST=2,GL_CULL_FACE=3,
            GL_BLEND=4,GL_FRAMEBUFFER=5,GL_TRIANGLES=6,GL_FUNC_ADD=7,GL_ONE=8,GL_ONE_MINUS_SRC_ALPHA=9,GL_ZERO=0;
    private static final int sceneDepth=11,vao=41,traceTarget=301,traceColor=401,traceMeta=402;
    private static final int[] TARGETS={201,202},COLORS={211,212},META={221,222};
    @@PHASES@@
    private static final int width=128,height=64,halfWidth=64,halfHeight=32;
    private static int frame,write,currentFramebuffer,failAtDraw;
    private static int[] currentViewport={0,0,0,0};
    private static long drawn,previousGameTime;
    private static double previousX,previousY,previousZ,previousPartialTick;
    private static boolean validHistory,previousPrecipitation;
    private static CloudProgram march,resolve,composite;
    static CloudProgram activeProgram;
    private static final List<DrawRecord> drawCalls=new ArrayList<>();

    @@VOLUME_INPUTS@@

    @@WIND_PHASE@@

    @@SQUARE@@

    private static void actualDrawBody(RenderEvent event,MinecraftFixture fixture) {
        Minecraft.current=fixture;
        @@DRAW_BODY@@
    }

    @@DRAW_HELPERS@@

    // Ground-light cache is an explicit separate boundary here. Its complete owner,
    // frozen uniforms and native GL execution are tested by weather_immersion/lighting.
    private static void updateGroundShadow(Vec3 c,long t,double p,float sea,double sun,Vec3 light) {}
    private static void groundDepthInputs(CloudProgram shader) {depthInputs(shader);}
    private static void depthInputs(CloudProgram shader) {shader.pair("Resolution",halfWidth,halfHeight);}
    private static void glDisable(int ignored) {}
    private static void glEnable(int ignored) {}
    private static void glDepthMask(boolean ignored) {}
    private static void glBindVertexArray(int ignored) {}
    private static void glBlendEquationSeparate(int rgb,int alpha) {}
    private static void glBlendFuncSeparate(int src,int dst,int srcAlpha,int dstAlpha) {}
    private static void glBindFramebuffer(int target,int id) {currentFramebuffer=id;}
    private static void glViewport(int x,int y,int w,int h) {currentViewport=new int[]{x,y,w,h};}
    private static void glDrawArrays(int mode,int first,int count) {
        if(activeProgram==null)throw new AssertionError("draw has no active program");
        drawCalls.add(new DrawRecord(activeProgram.name,currentFramebuffer,currentViewport.clone(),
                new LinkedHashMap<>(activeProgram.uniforms),new LinkedHashMap<>(bindings)));
        if(failAtDraw>0&&drawCalls.size()==failAtDraw)throw new IllegalStateException("injected upload/draw failure");
    }

    private static void bindTexture(int unit,int type,int texture) {
        bindings.put(unit,new int[]{type,texture});
    }
    private static void check(boolean value,String label) {
        checks++; groups.merge(group,1,Integer::sum);
        if(!value){failed++;if(failures.size()<40)failures.add(group+": "+label);}
    }
    private static void near(double actual,double expected,double tolerance,String label) {
        check(Double.isFinite(actual) && Math.abs(actual-expected)<=tolerance,
                label+" expected="+expected+" actual="+actual);
    }
    private static double circular(double actual,double expected) {
        double difference=Math.abs(actual-expected);
        return Math.min(difference,Math.abs(1.0-difference));
    }
    private static double signedCircular(double current,double previous) {
        double difference=current-previous;
        return difference-Math.floor(difference+.5);
    }
    private static double reference(long ticks,double partial,double camera,int period,int numerator) {
        // Deliberately use the full signed long in arbitrary precision. This
        // oracle does not reduce ticks or split wind into production centi-blocks.
        BigDecimal age=BigDecimal.valueOf(ticks).add(new BigDecimal(partial));
        BigDecimal position=new BigDecimal(camera).add(age.multiply(BigDecimal.valueOf(numerator))
                .divide(BigDecimal.valueOf(100)));
        BigDecimal repeat=BigDecimal.valueOf(period), remainder=position.remainder(repeat);
        if(remainder.signum()<0)remainder=remainder.add(repeat);
        return remainder.divide(repeat,MathContext.DECIMAL128).doubleValue();
    }
    private static double referenceDelta(long ticks,double partial,long previous,double previousPartial) {
        return BigDecimal.valueOf(ticks).subtract(BigDecimal.valueOf(previous))
                .add(new BigDecimal(partial)).subtract(new BigDecimal(previousPartial))
                .divide(BigDecimal.valueOf(20),MathContext.DECIMAL128).doubleValue();
    }
    private static void phaseCase(long ticks,double partial,double camera,int period,String label) {
        float x=CloudMotion.phaseX(ticks,partial,camera,period),z=CloudMotion.phaseZ(ticks,partial,camera,period);
        check(Float.isFinite(x)&&x>=0&&x<1&&Float.floatToRawIntBits(x)!=0x80000000,label+" X domain");
        check(Float.isFinite(z)&&z>=0&&z<1&&Float.floatToRawIntBits(z)!=0x80000000,label+" Z domain");
        check(circular(x,reference(ticks,partial,camera,period,30))<=PHASE_ERROR,label+" exact X phase");
        check(circular(z,reference(ticks,partial,camera,period,9))<=PHASE_ERROR,label+" exact Z phase");
    }
    private static void invalid(Runnable action,String label) {
        try{action.run();check(false,label+" accepted");}
        catch(IllegalArgumentException expected){check(true,label);}
    }
    private static double oldTime(long ticks,float partial) {
        // Exact Java promotion order of the original CumulusRenderer expression.
        return (ticks+partial)/20.0;
    }
    private static void numerics() {
        group="exact_absolute_rational_reference";
        long[] ticks={0,1,-1,(1L<<24)-1,1L<<24,(1L<<24)+1,-(1L<<24),
                (1L<<53)-1,1L<<53,(1L<<53)+1,Long.MAX_VALUE-1,Long.MAX_VALUE,
                Long.MIN_VALUE,Long.MIN_VALUE+1};
        double[] partials={0,.25,(double)(1f/3f),.5,(double)Math.nextDown(1f),1,-.25};
        double[] cameras={0,-0.0,.125,-.125,29999999.875,-29999999.875,
                Math.scalb(1.0,48)+.125,-Math.scalb(1.0,48)-.125};
        for(int period:PERIODS)for(int ti=0;ti<ticks.length;ti++)
            for(int pi=0;pi<partials.length;pi++){
                double camera=cameras[(ti+pi)%cameras.length];
                phaseCase(ticks[ti],partials[pi],camera,period,"period="+period+" t="+ticks[ti]+" p="+partials[pi]);
            }
        for(int period:PERIODS){
            phaseCase(0,0,Double.MAX_VALUE,period,"largest finite camera");
            phaseCase(0,0,-Double.MAX_VALUE,period,"negative largest finite camera");
            phaseCase(0,0,Math.nextDown((double)period),period,"float phase wraps one to zero");
            phaseCase(0,0,-Double.MIN_VALUE,period,"subnormal negative camera");
        }
        phaseCase(Long.MAX_VALUE,.875,29999999.875,Integer.MAX_VALUE,"largest accepted int period");

        group="periodicity_and_boundary_continuity";
        for(int period:PERIODS){
            long cycle=100L*period;
            for(long tick:new long[]{-cycle-1,-1,0,1,987654321012345L}){
                for(int axis=0;axis<2;axis++){
                    float base=axis==0?CloudMotion.phaseX(tick,.375,-273.125,period):CloudMotion.phaseZ(tick,.375,-273.125,period);
                    float later=axis==0?CloudMotion.phaseX(tick+cycle,.375,-273.125,period):CloudMotion.phaseZ(tick+cycle,.375,-273.125,period);
                    float moved=axis==0?CloudMotion.phaseX(tick,.375,-273.125+period,period):CloudMotion.phaseZ(tick,.375,-273.125+period,period);
                    check(Float.floatToIntBits(base)==Float.floatToIntBits(later),"both axes close after 100*period ticks");
                    check(Float.floatToIntBits(base)==Float.floatToIntBits(moved),"whole texture repeats preserve phase");
                }
            }
            for(int axis=0;axis<2;axis++){
                float before=axis==0?CloudMotion.phaseX(cycle-1,.9,0,period):CloudMotion.phaseZ(cycle-1,.9,0,period);
                float after=axis==0?CloudMotion.phaseX(cycle,.1,0,period):CloudMotion.phaseZ(cycle,.1,0,period);
                near(signedCircular(after,before)*period,(axis==0?.3:.09)*.2,
                        2*PHASE_ERROR*period,"continuous movement through cycle boundary");
            }
        }

        group="accurate_tick_delta_and_long_limits";
        for(long base:new long[]{0,1L<<24,1L<<53,Long.MAX_VALUE-2,Long.MIN_VALUE+2}){
            near(CloudMotion.deltaSeconds(base,.75,base,.25),.025,1e-16,"subtick delta at "+base);
            near(CloudMotion.deltaSeconds(base+1,.25,base,.75),.025,1e-16,"tick rollover at "+base);
            near(CloudMotion.deltaSeconds(base,.25,base+1,.75),-.075,1e-16,"backward time remains signed");
            near(CloudMotion.deltaSeconds(base,.5,base,.5),0,0,"stationary simulation clock");
        }
        for(long[] pair:new long[][]{{Long.MAX_VALUE,Long.MIN_VALUE},{Long.MIN_VALUE,Long.MAX_VALUE},
                {Long.MAX_VALUE,-10},{Long.MIN_VALUE,10}}){
            double expected=referenceDelta(pair[0],.75,pair[1],.25);
            double actual=CloudMotion.deltaSeconds(pair[0],.75,pair[1],.25);
            near(actual,expected,Math.ulp(expected),"overflow-safe signed large jump");
            check(Math.abs(actual)>.5,"large jump remains a history cut");
        }

        group="subframe_motion_matches_real_clock";
        for(long base:new long[]{0,1L<<24,1L<<53,Long.MAX_VALUE-64,Long.MIN_VALUE+64}){
            for(int period:PERIODS){
                long previousTicks=base;
                double previousPartial=0;
                float previousX=CloudMotion.phaseX(base,0,0,period),previousZ=CloudMotion.phaseZ(base,0,0,period);
                for(int frame=1;frame<32;frame++){
                    long now=base+frame/3;
                    double partial=(double)((frame%3)/3f);
                    double dt=CloudMotion.deltaSeconds(now,partial,previousTicks,previousPartial);
                    near(dt,referenceDelta(now,partial,previousTicks,previousPartial),1e-16,"accurate 60FPS dt");
                    float x=CloudMotion.phaseX(now,partial,0,period),z=CloudMotion.phaseZ(now,partial,0,period);
                    double dx=signedCircular(x,previousX)*period,dz=signedCircular(z,previousZ)*period;
                    near(dx,6*dt,2*PHASE_ERROR*period,"X phase motion agrees with WindDelta");
                    near(dz,1.8*dt,2*PHASE_ERROR*period,"Z phase motion agrees with WindDelta");
                    check(dx>0&&dz>0,"no frozen subframe at old world age");
                    previousTicks=now;previousPartial=partial;previousX=x;previousZ=z;
                }
            }
        }

        group="original_formula_counterexamples";
        long old=1L<<24;
        check(oldTime(old,0)==oldTime(old,1f/3f),"original float tick addition loses a full subframe");
        check(CloudMotion.deltaSeconds(old,(double)(1f/3f),old,0)>0,"new delta preserves that subframe");
        double first=oldTime(old,0),second=oldTime(old+2,0),third=oldTime(old+3,0);
        near(second-first,.1,1e-9,"old clock jumps by two ticks");
        near((float)second-(float)first,.0625,0,"shader time changes by a different amount");
        near((float)third-(float)second,.125,0,"next shader time step changes size");
        near(6f*(float)second-6f*(float)first,0,0,"old density phase can stay still through a CPU clock step");
        near(6f*(float)third-6f*(float)second,1,0,"old density then jumps an entire block");
        check((double)(1L<<53)==(double)((1L<<53)+1),"casting absolute long to double also loses adjacent ticks eventually");
        near(CloudMotion.deltaSeconds((1L<<53)+1,0,1L<<53,0),.05,0,"subtract whole ticks before double conversion");

        group="invalid_input_contract";
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
            invalid(()->CloudMotion.phaseX(0,bad,0,900),"invalid X partial");
            invalid(()->CloudMotion.phaseZ(0,0,bad,900),"invalid Z camera");
            invalid(()->CloudMotion.deltaSeconds(0,bad,0,0),"invalid current partial");
            invalid(()->CloudMotion.deltaSeconds(0,0,0,bad),"invalid previous partial");
        }
        invalid(()->CloudMotion.phaseX(0,0,0,0),"zero repeat period");
        invalid(()->CloudMotion.phaseZ(0,0,0,-1),"negative repeat period");
    }

    private static float[] referenceDrift(long tick,double partial){
        double low=(Math.floorMod(tick,4800)+partial)/4800.0*(2.0*Math.PI);
        double high=(Math.floorMod(tick,8400)+partial)/8400.0*(2.0*Math.PI);
        return new float[]{(float)(104.0*Math.sin(low)),(float)(65.0*Math.cos(low)),
                (float)(830.0*Math.sin(high)),(float)(645.0*Math.cos(high))};
    }
    private static float[] driftDelta(long tick,double partial,long before,double oldPartial){
        float[] now=referenceDrift(tick,partial),old=referenceDrift(before,oldPartial);
        for(int i=0;i<now.length;i++) now[i]-=old[i];
        return now;
    }
    private static CloudProgram uploaded(long ticks,double partial,Vec3 camera){
        CloudProgram output=new CloudProgram();bindings.clear();
        volumeInputs(output,camera,ticks,partial,63f,0,new Vec3(1,1,1));
        float[] position=(float[])output.uniforms.get("Camera");
        check(position!=null&&position[0]==0&&position[1]==(float)camera.y&&position[2]==0,
                "actual volumeInputs keeps Y and removes absolute XZ");
        check(!output.uniforms.containsKey("Time"),"actual producer has no absolute float time");
        check(output.matrix==INVERSE_VIEW,"actual producer preserves world orientation");
        check(output.uniforms.get("SunSamples").equals(5),"sun sample count unchanged");
        check(output.uniforms.get("SeaLevel").equals(63f),"sea level unchanged");
        check(output.uniforms.get("Noise").equals(4)&&output.uniforms.get("Shape").equals(5),"noise sampler units unchanged");
        check(Arrays.equals(bindings.get(4),new int[]{GL_TEXTURE_3D,noise})&&
                Arrays.equals(bindings.get(5),new int[]{GL_TEXTURE_3D,shape}),"actual volume texture bindings");
        int phaseCount=0;for(String key:output.uniforms.keySet())if(key.endsWith("Phase"))phaseCount++;
        check(phaseCount==NAMES.length+1,"all horizontal texture phases plus anisotropic cirrus");
        float[] cirrus=(float[])output.uniforms.get("CirrusPhase");
        check(circular(cirrus[0],reference(ticks,partial,camera.x,28000,30))<=PHASE_ERROR,"cirrus X stretched period");
        check(circular(cirrus[1],reference(ticks,partial,camera.z,6000,9))<=PHASE_ERROR,"cirrus Z stretched period");
        for(int i=0;i<PERIODS.length;i++){
            float[] phase=(float[])output.uniforms.get(NAMES[i]);
            check(phase!=null&&phase.length==2,"actual producer emitted "+NAMES[i]);
            if(phase!=null){
                check(circular(phase[0],reference(ticks,partial,camera.x,PERIODS[i],30))<=PHASE_ERROR,NAMES[i]+" X period wiring");
                check(circular(phase[1],reference(ticks,partial,camera.z,PERIODS[i],9))<=PHASE_ERROR,NAMES[i]+" Z period wiring");
            }
        }
        return output;
    }
    private static String scenario(String name,long base,boolean moving,boolean clock,int frames){
        group="actual_renderer_uniform_uploads";
        List<String> rows=new ArrayList<>();
        long previousTicks=base;double previousPartial=0;Vec3 previousCamera=new Vec3(0,640,0);
        for(int frame=0;frame<frames;frame++){
            long ticks=base+(clock?frame/3:0);double partial=clock?(double)((frame%3)/3f):0;
            Vec3 camera=new Vec3(moving?2.0*frame:0,640,0);
            CloudProgram output=uploaded(ticks,partial,camera);
            double dt=frame==0?0:CloudMotion.deltaSeconds(ticks,partial,previousTicks,previousPartial);
            double previousOld=oldTime(previousTicks,(float)previousPartial),old=oldTime(ticks,(float)partial);
            float[] cameraDelta={(float)(camera.x-previousCamera.x),(float)(camera.y-previousCamera.y),(float)(camera.z-previousCamera.z)};
            output.scalar("WindDelta",(float)dt);output.uniforms.put("CameraDelta",cameraDelta);
            if(output.uniforms.containsKey("LayerDrift")){
                check(Arrays.equals((float[])output.uniforms.get("LayerDrift"),referenceDrift(ticks,partial)),
                      "absolute layer drift at actual world age");
                output.scalar("EyeAltitude",(float)camera.y);
                output.uniforms.put("ShearDelta",driftDelta(ticks,partial,previousTicks,previousPartial));
            }
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("ticks",Long.toString(ticks));row.put("partial",partial);
            row.put("camera",new double[]{camera.x,camera.y,camera.z});row.put("deltaSeconds",dt);
            row.put("old_time_seconds",(float)old);row.put("old_delta_seconds",frame==0?0f:(float)(old-previousOld));
            row.put("uniforms",output.uniforms);rows.add(json(row));
            previousTicks=ticks;previousPartial=partial;previousCamera=camera;
        }
        return quote(name)+":["+String.join(",",rows)+"]";
    }
    private static void resetRoutes(boolean history,int firstFrame,long ticks,float partial,Vec3 camera) {
        frame=firstFrame;write=0;drawn=0;validHistory=history;
        previousPrecipitation=false;RegionalPrecipitationRenderer.enabled=false;
        previousGameTime=ticks;previousPartialTick=partial;
        previousX=camera.x;previousY=camera.y;previousZ=camera.z;
        failAtDraw=0;drawCalls.clear();bindings.clear();activeProgram=null;
        march=new CloudProgram("march");resolve=new CloudProgram("resolve");composite=new CloudProgram("composite");
    }
    private static DrawRecord findDraw(String name) {
        DrawRecord found=null;
        for(DrawRecord draw:drawCalls)if(draw.program.equals(name)){
            check(found==null,"a pass is not drawn twice: "+name);found=draw;
        }
        return found;
    }
    private static Map<String,Object> routeFrame(String label,long ticks,float partial,Vec3 camera,boolean expectedFull) {
        int writeBefore=write,frameBefore=frame;long drawnBefore=drawn;
        boolean incomingHistory=validHistory;
        long incomingTicks=previousGameTime;double incomingPartial=previousPartialTick;
        drawCalls.clear();bindings.clear();activeProgram=null;
        actualDrawBody(new RenderEvent(partial,camera),new MinecraftFixture(ticks));
        DrawRecord m=findDraw("march"),r=findDraw("resolve"),c=findDraw("composite");
        check(m!=null&&c!=null,label+" march and composite executed");
        check(drawCalls.size()==(expectedFull?2:3),label+" recovery bypasses only resolve");
        check(drawCalls.get(0).program.equals("march")&&drawCalls.get(drawCalls.size()-1).program.equals("composite"),
                label+" pass ordering");
        int full=((Number)m.uniforms.get("FullResolution")).intValue();
        int marchFrame=((Number)m.uniforms.get("Frame")).intValue();
        float[] offset=(float[])m.uniforms.get("SampleOffset");
        int phase=(int)offset[0]+2*(int)offset[1];
        check(full==(expectedFull?1:0),label+" actual FullResolution upload");
        check(m.framebuffer==(expectedFull?TARGETS[writeBefore]:traceTarget),label+" actual march FBO");
        check(Arrays.equals(m.viewport,new int[]{0,0,expectedFull?64:32,expectedFull?32:16}),label+" actual march viewport");
        check(Arrays.equals((float[])m.uniforms.get("Resolution"),new float[]{64,32}),label+" history sampling dimensions");
        check(marchFrame==(expectedFull?0:(frameBefore&1023)),label+" fixed recovery jitter / advancing normal frame");
        check(phase==new int[]{0,3,1,2}[frameBefore&3],label+" actual four-phase ordering");
        check((r!=null)==!expectedFull,label+" resolve guard executed");
        if(r!=null){
            check(r.framebuffer==TARGETS[writeBefore]&&Arrays.equals(r.viewport,new int[]{0,0,64,32}),label+" resolve writes current history");
            check(((Number)r.uniforms.get("HistoryValid")).intValue()==1,label+" only valid history resolves");
            check(Arrays.equals(r.bindings.get(4),new int[]{GL_TEXTURE_2D,COLORS[1-writeBefore]})&&
                    Arrays.equals(r.bindings.get(5),new int[]{GL_TEXTURE_2D,META[1-writeBefore]}),label+" resolve reads previous ping-pong target");
            near(((Number)r.uniforms.get("WindDelta")).floatValue(),
                    (float)CloudMotion.deltaSeconds(ticks,partial,incomingTicks,incomingPartial),0,label+" actual resolve clock upload");
            if(m.uniforms.containsKey("LayerDrift")){
                check(Arrays.equals((float[])r.uniforms.get("ShearDelta"),
                        driftDelta(ticks,partial,incomingTicks,incomingPartial)),label+" actual resolve shear change");
                near(((Number)r.uniforms.get("EyeAltitude")).floatValue(),(float)camera.y,0,
                        label+" actual resolve eye height");
            }
        }
        check(c.framebuffer==101&&Arrays.equals(c.viewport,new int[]{0,0,128,64}),label+" composite writes main viewport");
        check(Arrays.equals(c.bindings.get(2),new int[]{GL_TEXTURE_2D,COLORS[writeBefore]})&&
                Arrays.equals(c.bindings.get(3),new int[]{GL_TEXTURE_2D,META[writeBefore]}),label+" composite reads this frame's completed target");
        for(String name:NAMES)check(Arrays.equals((float[])m.uniforms.get(name),(float[])c.uniforms.get(name)),label+" march/composite share "+name);
        check(validHistory&&write==1-writeBefore&&drawn==drawnBefore+1,label+" successful history/write/frame commit");
        check(frame==frameBefore+1,label+" one sequence advance per rendered frame");
        check(previousGameTime==ticks&&previousPartialTick==(double)partial,label+" successful clock baseline commit");
        check(previousX==camera.x&&previousY==camera.y&&previousZ==camera.z,label+" successful camera baseline commit");
        check(previousPrecipitation==RegionalPrecipitationRenderer.active(),label+" successful precipitation baseline commit");
        Map<String,Object> row=new LinkedHashMap<>();
        row.put("frame",frameBefore);row.put("phase",phase);row.put("sample_offset",offset);
        row.put("history_valid",incomingHistory);row.put("full_resolution",full);row.put("march_frame",marchFrame);
        row.put("march_size",new int[]{m.viewport[2],m.viewport[3]});row.put("march_target",m.framebuffer);
        row.put("resolve_executed",r!=null);row.put("write_before",writeBefore);row.put("write_after",write);
        row.put("history_valid_after",validHistory);row.put("draw_count",drawCalls.size());
        row.put("input_ticks",Long.toString(ticks));row.put("input_partial",partial);
        row.put("input_camera",new double[]{camera.x,camera.y,camera.z});
        row.put("precipitation_active",RegionalPrecipitationRenderer.active());
        row.put("precipitation_after",previousPrecipitation);
        return row;
    }
    private static List<Map<String,Object>> routeScenario(String name) {
        group="actual_renderer_recovery_routing";
        resetRoutes(false,0,0,0,new Vec3(0,640,0));
        List<Map<String,Object>> rows=new ArrayList<>();
        for(int i=0;i<32;i++){
            // These are external test inputs. Decisions, FBOs, viewport and
            // uniforms in the returned record come only from the actual body.
            boolean reset=name.equals("always_invalid")
                    || (name.equals("invalidate_every_four")&&i%4==0)
                    || (name.equals("reset_resume")&&i==12)
                    || (name.equals("multiple_invalid_then_resume")&&i>=12&&i<=14);
            if(reset)validHistory=false;
            Map<String,Object> row=routeFrame(name+"/"+i,i/3,(i%3)/3f,new Vec3(0,640,0),i==0||reset);
            row.put("externally_invalidated",reset);rows.add(row);
        }
        return rows;
    }
    private static void cutCase(Map<String,Object> cases,String name,long ticks,float partial,Vec3 camera,boolean cut) {
        resetRoutes(true,0,100,0,new Vec3(0,640,0));
        cases.put(name,routeFrame(name,ticks,partial,camera,cut));
        cases.put(name+"_resume",routeFrame(name+" resume",ticks+1,partial,camera,false));
    }
    private static Map<String,Object> recoveryRouting() {
        Map<String,Object> scenarios=new LinkedHashMap<>();
        for(String name:new String[]{"normal","always_invalid","invalidate_every_four","reset_resume","multiple_invalid_then_resume"})
            scenarios.put(name,routeScenario(name));
        group="actual_renderer_cut_boundaries_and_commit";
        Map<String,Object> cases=new LinkedHashMap<>();
        cutCase(cases,"negative_time",99,0,new Vec3(0,640,0),true);
        cutCase(cases,"large_stall",111,0,new Vec3(0,640,0),true);
        cutCase(cases,"vertical_teleport",100,0,new Vec3(0,768.001,0),true);
        cutCase(cases,"horizontal_teleport",100,0,new Vec3(128.001,640,0),true);
        cutCase(cases,"exact_half_second",110,0,new Vec3(0,640,0),false);
        cutCase(cases,"exact_128_blocks",100,0,new Vec3(128,640,0),false);
        cutCase(cases,"ordinary_subtick",100,1f/3f,new Vec3(0,640,0),false);
        resetRoutes(true,1023,0,0,new Vec3(0,640,0));
        cases.put("jitter_sequence_last",routeFrame("jitter sequence last",0,0,new Vec3(0,640,0),false));
        cases.put("jitter_sequence_wrap",routeFrame("jitter sequence wrap",0,0,new Vec3(0,640,0),false));
        // The actual draw body invalidates the entire history when distant
        // precipitation ownership changes; unchanged rain must retain normal
        // interleaving. The fixture controls only the external active() input.
        group="actual_renderer_precipitation_history";
        resetRoutes(true,0,100,0,new Vec3(0,640,0));
        cases.put("rain_off_steady",routeFrame("rain off steady",100,.1f,new Vec3(0,640,0),false));
        RegionalPrecipitationRenderer.enabled=true;
        cases.put("rain_enabled",routeFrame("rain enabled",100,.2f,new Vec3(0,640,0),true));
        cases.put("rain_on_steady",routeFrame("rain on steady",100,.3f,new Vec3(0,640,0),false));
        RegionalPrecipitationRenderer.enabled=false;
        cases.put("rain_disabled",routeFrame("rain disabled",100,.4f,new Vec3(0,640,0),true));
        cases.put("rain_off_resumed",routeFrame("rain off resumed",100,.5f,new Vec3(0,640,0),false));
        for(int failedPass=1;failedPass<=2;failedPass++){
            resetRoutes(true,0,100,0,new Vec3(0,640,0));
            RegionalPrecipitationRenderer.enabled=true;failAtDraw=failedPass;
            try{
                actualDrawBody(new RenderEvent(.25f,new Vec3(0,640,0)),new MinecraftFixture(100));
                check(false,"rain-toggle failure reached successful commit");
            }catch(IllegalStateException expected){
                check(!previousPrecipitation,"failed rain-toggle draw cannot commit precipitation baseline");
                check(write==0&&drawn==0,"failed rain-toggle draw cannot commit ping-pong target");
            }
        }
        group="actual_renderer_cut_boundaries_and_commit";
        for(int failedPass=1;failedPass<=3;failedPass++){
            resetRoutes(true,0,100,0,new Vec3(0,640,0));failAtDraw=failedPass;
            try{
                actualDrawBody(new RenderEvent(.25f,new Vec3(2,640,0)),new MinecraftFixture(100));
                check(false,"injected failure reached successful commit");
            }catch(IllegalStateException expected){
                check(write==0&&drawn==0,"failed pass "+failedPass+" cannot commit ping-pong target");
                check(previousGameTime==100&&previousPartialTick==0&&previousX==0&&previousY==640&&previousZ==0,
                        "failed pass "+failedPass+" cannot commit clock/camera baseline");
            }
        }
        failAtDraw=0;
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("history_size",new int[]{64,32});result.put("display_size",new int[]{128,64});
        result.put("scenarios",scenarios);result.put("cut_cases",cases);
        result.put("scope","production cloud draw body and phase/square declarations; external inputs and GL calls are fixtures; outer event gating, resize/depth capture, matrix math and catch/finally are not executed");
        return result;
    }
    private static String quote(String value){return "\""+value.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
    private static String json(Object value){
        if(value instanceof String s)return quote(s);
        if(value instanceof Number||value instanceof Boolean)return value.toString();
        if(value instanceof int[] array){List<String> items=new ArrayList<>();for(int v:array)items.add(Integer.toString(v));return "["+String.join(",",items)+"]";}
        if(value instanceof float[] array){List<String> items=new ArrayList<>();for(float v:array)items.add(Float.toString(v));return "["+String.join(",",items)+"]";}
        if(value instanceof double[] array){List<String> items=new ArrayList<>();for(double v:array)items.add(Double.toString(v));return "["+String.join(",",items)+"]";}
        if(value instanceof Map<?,?> map){List<String> items=new ArrayList<>();for(var e:map.entrySet())items.add(quote(e.getKey().toString())+":"+json(e.getValue()));return "{"+String.join(",",items)+"}";}
        if(value instanceof List<?> list){List<String> items=new ArrayList<>();for(Object item:list)items.add(json(item));return "["+String.join(",",items)+"]";}
        throw new IllegalArgumentException("Unexpected JSON value "+value);
    }
    public static void main(String[] args){
        numerics();
        group="actual_renderer_uniform_uploads";
        uploaded((1L<<24)+3,.625,new Vec3(-29999999.875,-63.25,29999999.125));
        uploaded(Long.MAX_VALUE,.125,new Vec3(12345.875,3410.5,-65432.375));
        List<String> scenarios=List.of(
                scenario("static_zero",0,false,false,32),
                scenario("camera_translate_time_zero",0,true,false,32),
                scenario("time_flow",0,false,true,32),
                scenario("old_world_2p24",1L<<24,false,true,32),
                scenario("old_world_2p53",1L<<53,false,true,12),
                scenario("near_long_max",Long.MAX_VALUE-64,false,true,12));
        Map<String,Object> routing=recoveryRouting();
        System.out.println("{\"checks\":"+checks+",\"failed_checks\":"+failed+
                ",\"groups\":"+json(groups)+",\"failures\":"+json(failures)+
                ",\"scenarios\":{"+String.join(",",scenarios)+"},\"routing\":"+json(routing)+"}");
    }
}

final class Vec3 {
    final double x,y,z;
    Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
}
final class StormWeatherVisual {static CloudProgram program(){return null;}static void draw(MatrixFixture v,MatrixFixture iv,Vec3 c,long t,double p,int w,int h){}}
final class RegionalPrecipitationRenderer {static boolean enabled;static boolean active(){return enabled;}static CloudProgram drawProgram(){return null;}static void draw(MatrixFixture v,MatrixFixture iv,Vec3 c,long t,double p,int w,int h){}}
final class CloudWeatherUniforms {static void bind(CloudProgram s,Vec3 c,long t,double p){}static float historyRetain(long t,double p){return 1;}}
final class CloudPrefixVolume {static CloudProgram prepare(int w,int h){return null;}static void dispatch(MatrixFixture inverse,int scene){}}
final class CloudTerrain {static void bind(CloudProgram s,Vec3 c,long t,double p,float sea){}}
final class CloudGroundShadow {static void bind(CloudProgram s,Vec3 c,long t,double p){}static void bindTexture(CloudProgram s){}}
class CloudProgram {
    final Map<String,Object> uniforms=new LinkedHashMap<>();Object matrix;final String name;
    CloudProgram(){this("record-only");}CloudProgram(String name){this.name=name;}
    void use(){CloudMotionProbe.activeProgram=this;}
    void scalar(String name,float value){uniforms.put(name,value);}
    void integer(String name,int value){uniforms.put(name,value);}
    void pair(String name,float x,float z){uniforms.put(name,new float[]{x,z});}
    void quartet(String name,float x,float y,float z,float w){uniforms.put(name,new float[]{x,y,z,w});}
    void vector(String name,float x,float y,float z){uniforms.put(name,new float[]{x,y,z});}
    void matrix(String name,Object value){matrix=value;}
}
final class MatrixFixture {
    MatrixFixture set(MatrixFixture other){return this;}
    MatrixFixture invert(){return this;}
}
final class RenderEvent {
    final float partial;final CameraFixture camera;
    RenderEvent(float partial,Vec3 camera){this.partial=partial;this.camera=new CameraFixture(camera);}
    CameraFixture getCamera(){return camera;}float getPartialTick(){return partial;}
}
final class CameraFixture {
    final Vec3 position;CameraFixture(Vec3 position){this.position=position;}Vec3 getPosition(){return position;}
}
final class Minecraft {static MinecraftFixture current;static MinecraftFixture getInstance(){return current;}}
final class MinecraftFixture {
    final LevelFixture level;MinecraftFixture(long ticks){level=new LevelFixture(ticks);}
    RenderTargetFixture getMainRenderTarget(){return new RenderTargetFixture();}
}
final class LevelFixture {
    final long ticks;LevelFixture(long ticks){this.ticks=ticks;}long getGameTime(){return ticks;}
    float getSunAngle(float partial){return 0;}Vec3 getCloudColor(float partial){return new Vec3(1,1,1);}
    int getSeaLevel(){return 63;}
}
final class RenderTargetFixture {final int frameBufferId=101;}
final class DhGroundComposite {
    static final int CLOUD_MARCH=1,CLOUD_RESOLVE=2,CLOUD_COMPOSITE=3,CLOUD_PREFIX=4,CLOUD_WATER_REPAIR=5;
    static void gpuBegin(int pass){}static void gpuEnd(int pass){}
}
final class DrawRecord {
    final String program;final int framebuffer;final int[] viewport;
    final Map<String,Object> uniforms;final Map<Integer,int[]> bindings;
    DrawRecord(String program,int framebuffer,int[] viewport,Map<String,Object> uniforms,Map<Integer,int[]> bindings){
        this.program=program;this.framebuffer=framebuffer;this.viewport=viewport;this.uniforms=uniforms;this.bindings=bindings;
    }
}
'''


def execute(root=ROOT):
    root = Path(root)
    motion = root / MOTION
    renderer = root / RENDERER
    renderer_bytes = renderer.read_bytes()
    motion_bytes = motion.read_bytes()
    renderer_text = renderer_bytes.decode()
    split_draw = "private static void drawClouds(" in renderer_text
    if split_draw:
        production = method(renderer_text, "drawClouds")
        body = production[production.index("{") + 1:-1]
        helpers = method(renderer_text, "setupDraw") + "\n" + method(renderer_text, "compositeCloud")
    else:
        body, helpers = draw_body(renderer_text), ""
    draw_key = "opaqueDrawBody" if split_draw else "afterLevelDrawBody"
    parts = {"volumeInputs": method(renderer_text, "volumeInputs"),
             "windPhase": method(renderer_text, "windPhase"),
             draw_key: body,
             "drawHelpers": helpers,
             "phaseDeclaration": re.search(r"private static final int\[\] PHASES\s*=\s*\{[^}]+\};", renderer_text).group(),
             "square": re.search(r"private static double square\(double value\)\s*\{[^}]+\}", renderer_text).group()}
    java = (JAVA.replace("@@VOLUME_INPUTS@@", parts["volumeInputs"])
            .replace("@@WIND_PHASE@@", parts["windPhase"])
            .replace("@@DRAW_BODY@@", body if split_draw else "var mc=fixture; var main=mc.getMainRenderTarget();\n" + body)
            .replace("@@DRAW_HELPERS@@", helpers)
            .replace("@@PHASES@@", parts["phaseDeclaration"])
            .replace("@@SQUARE@@", parts["square"]))
    routing = {
        "precise_delta_used": "double dt = CloudMotion.deltaSeconds(gameTime, partialTick, previousGameTime, previousPartialTick);" in renderer_text,
        "march_uses_same_snapshot": "volumeInputs(march, camera, gameTime, partialTick, seaLevel, sunAngle, light);" in renderer_text,
        "composite_uses_same_snapshot": "volumeInputs(composite, camera, gameTime, partialTick, seaLevel, sunAngle, light);" in renderer_text,
        "history_keeps_tick_and_partial_separate": "previousGameTime = gameTime; previousPartialTick = partialTick;" in renderer_text,
    }
    weather_dir = Path("src/main/java/com/yourname/radaraddon/weather")
    weather_sources = {weather_dir / name: (root / weather_dir / name).read_bytes()
                       for name in ("RegionalWeatherField.java", "WeatherMotion.java", "WeatherNoise.java", "WeatherSample.java")}
    if "CloudShear." in renderer_text:
        shear = Path(MOTION).with_name("CloudShear.java")
        weather_sources[shear] = (root / shear).read_bytes()
    with tempfile.TemporaryDirectory(prefix="cloud-motion-probe-") as temporary:
        temporary = Path(temporary)
        sources = temporary / PACKAGE
        sources.mkdir(parents=True)
        (sources / motion.name).write_bytes(motion_bytes)
        for path, content in weather_sources.items():
            (sources / path.name).write_bytes(content)
        (sources / "CloudMotionProbe.java").write_text(java)
        classes = temporary / "classes"
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main",
                        "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(classes),
                        *map(str, sorted(sources.glob("*.java")))], check=True)
        result = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes),
                                 PACKAGE.replace("/", ".") + ".CloudMotionProbe"], text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        report = json.loads(result.stdout)
    report["renderer_routing_text_checks"] = routing
    report["checks"] += len(routing)
    report["groups"]["renderer_routing_text_checks"] = len(routing)
    for name, passed in routing.items():
        if not passed:
            report["failed_checks"] += 1
            report["failures"].append(name)
    report.update({
        "kind": "actual_CloudMotion_numeric_and_extracted_renderer_uniform_recovery_regression",
        "source_sha256": {MOTION: hashlib.sha256(motion_bytes).hexdigest(),
                          RENDERER: hashlib.sha256(renderer_bytes).hexdigest(),
                          **{path.as_posix(): hashlib.sha256(content).hexdigest() for path, content in weather_sources.items()}},
        "probe_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
        "extracted_methods_sha256": {name: hashlib.sha256(text.encode()).hexdigest() for name, text in parts.items()},
        "phase_error_tolerance_cycles": 2**-24,
        "fixture_contract": "scenarios contain actual Java float uniform uploads; routing.scenarios contain actual draw-body decisions recorded at GL calls; ticks are decimal strings to preserve signed 64-bit values; old_time_seconds reproduces the original float-tick expression and uniform cast",
        "scope": "real helper plus verbatim volumeInputs/windPhase and cloud draw body compiled as Java 17 with recorded external calls; no full renderer, Forge build, event ordering, matrix accuracy, or game performance claim",
        "limits": ["periodic horizontal coordinates only; world-space height is preserved",
                   "finite double camera inputs cannot recover precision already absent from the source camera coordinate",
                   "phase accuracy is bounded by normalized float uploads; circular comparisons account for repeat seams",
                   "integer wind model is 6 and 1.8 blocks/second at 20 TPS; period/rate changes require updating the contract"],
    })
    report["routing"]["renderer_sha256"] = report["source_sha256"][RENDERER]
    report["routing"]["extracted_body_sha256"] = report["extracted_methods_sha256"][draw_key]
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--summary", action="store_true", help="Print counts and hashes without large GPU fixture arrays")
    args = parser.parse_args()
    report = execute(args.root)
    if args.report:
        args.report.write_text(json.dumps(report, indent=2) + "\n")
    if args.summary:
        displayed = {key: value for key, value in report.items() if key not in ("scenarios", "routing")}
        displayed["routing_summary"] = {
            "frames_by_scenario": {name: len(rows) for name, rows in report["routing"]["scenarios"].items()},
            "cut_case_count": len(report["routing"]["cut_cases"]),
            "renderer_sha256": report["routing"]["renderer_sha256"],
            "extracted_body_sha256": report["routing"]["extracted_body_sha256"],
            "scope": report["routing"]["scope"],
        }
    else:
        displayed = report
    print(json.dumps(displayed, indent=2))
    return 0 if report["failed_checks"] == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())

