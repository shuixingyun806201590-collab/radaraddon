#!/usr/bin/env python3
"""Execute the actual pure-Java cloud field and transition classes.

The tests check user-facing properties (continuous fuselage coverage, bounded
memory, safe frame changes and per-frame fades). No alternate cloud algorithm
is implemented here. This does not compile Forge or measure game frame times.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/client/vapor"
SOURCE = "src/main/java/" + PACKAGE + "/"
PRODUCTION = ["VaporAero", "VaporAeroJob", "VaporAeroResult", "VaporField",
              "VaporWing", "VaporMesh", "VaporTets", "VaporCloudField", "VaporCloudState"]

JAVA = r'''
package com.yourname.radaraddon.client.vapor;
import java.util.*;

public final class VaporCloudFieldProbe {
    private static final List<Map<String,Object>> checks=new ArrayList<>();
    private static final double[] EX={1,0,0},EY={0,1,0},EZ={0,0,1};
    private static Map<String,Object> map(Object... values){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}
    private static String json(Object value){
        if(value==null)return "null";
        if(value instanceof String s)return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";
        if(value instanceof Map<?,?> m){List<String> e=new ArrayList<>();for(var x:m.entrySet())e.add(json(x.getKey())+":"+json(x.getValue()));return "{"+String.join(",",e)+"}";}
        if(value instanceof Iterable<?> a){List<String> e=new ArrayList<>();for(Object x:a)e.add(json(x));return "["+String.join(",",e)+"]";}
        return value.toString();
    }
    private static void check(String name,boolean pass,Object detail){checks.add(map("name",name,"pass",pass,"detail",detail));}
    private static VaporWing wing(double scale){
        VaporWing w=new VaporWing(16);
        for(int side=0;side<2;side++)for(int i=0;i<8;i++)w.set(side*8+i,(side==0?-1:1)*(1.5+i)*scale,.5*scale,(4-.30*i)*scale,(-3+.12*i)*scale,0,side);
        return w;
    }
    private static VaporAeroResult result(VaporCloudField cloud,long key,int version,double[] ex){
        return result(cloud,key,version,ex,EZ);
    }
    private static VaporAeroResult result(VaporCloudField cloud,long key,int version,double[] ex,double[] ez){
        VaporField physical=new VaporField(1,1,1,0,0,0,1,new float[1],0,0,60,0);
        return new VaporAeroResult(physical,new VaporMesh[0],ex,EY,ez,0,key,version,cloud);
    }
    private static List<double[]> probes(VaporCloudField f){
        List<double[]> p=new ArrayList<>();
        for(int k=1;k<f.nz-1;k+=3)for(int j=1;j<f.ny-1;j+=2)for(int i=1;i<f.nx-1;i+=3)
            if(f.at(i,j,k)>.025)p.add(new double[]{f.ox+i*f.h,f.oy+j*f.h,f.oz+k*f.h});
        return p;
    }
    private static float[] snapshot(VaporCloudState state,List<double[]> points,double tick){
        float[] samples=new float[points.size()];
        for(int i=0;i<samples.length;i++){double[] p=points.get(i);samples[i]=state.sample(p[0],p[1],p[2],tick);}return samples;
    }
    private static double maxDiff(float[] a,float[] b){double d=0;for(int i=0;i<a.length;i++)d=Math.max(d,Math.abs(a[i]-b[i]));return d;}
    private static double mass(float[] a){double s=0;for(float v:a)s+=v;return s;}
    private static float[] samples(VaporCloudField field,List<double[]> points){
        float[] r=new float[points.size()];for(int i=0;i<r.length;i++){double[] p=points.get(i);r[i]=field.sample(p[0],p[1],p[2]);}return r;
    }
    private static int components(VaporCloudField f,float threshold){
        boolean[] seen=new boolean[f.density.length];int count=0;int[] queue=new int[seen.length];
        for(int start=0;start<seen.length;start++){
            if(seen[start]||f.density[start]<=threshold)continue;
            count++;int head=0,tail=0;queue[tail++]=start;seen[start]=true;
            while(head<tail){int q=queue[head++],i=q%f.nx,j=q/f.nx%f.ny,k=q/(f.nx*f.ny);
                int[] neighbours={i>0?q-1:-1,i+1<f.nx?q+1:-1,j>0?q-f.nx:-1,j+1<f.ny?q+f.nx:-1,k>0?q-f.nx*f.ny:-1,k+1<f.nz?q+f.nx*f.ny:-1};
                for(int n:neighbours)if(n>=0&&!seen[n]&&f.density[n]>threshold){seen[n]=true;queue[tail++]=n;}
            }
        }return count;
    }
    private static void fields(){
        VaporWing w=wing(1);VaporCloudField zero=VaporCloudField.build(w,0),mid=VaporCloudField.build(w,.45),full=VaporCloudField.build(w,1);
        check("zero_preserves_geometry",zero.sameGrid(mid)&&mid.sameGrid(full)&&zero.isEmpty()&&!mid.isEmpty()&&!full.isEmpty(),map("zero_mass",zero.total(),"medium_mass",mid.total(),"full_mass",full.total()));
        check("strength_grows_integrated_cloud",zero.total()==0&&mid.total()>0&&full.total()>mid.total(),map("medium",mid.total(),"full",full.total()));
        boolean finite=true,border=true;double sum=0,max=0;
        for(int k=0;k<full.nz;k++)for(int j=0;j<full.ny;j++)for(int i=0;i<full.nx;i++){
            float d=full.at(i,j,k);sum+=d;max=Math.max(max,d);finite&=Float.isFinite(d)&&d>=0&&d<=1;
            if(i==0||j==0||k==0||i==full.nx-1||j==full.ny-1||k==full.nz-1)border&=d==0;
        }
        check("field_finite_bounded_zero_border",finite&&border,map("dimensions",List.of(full.nx,full.ny,full.nz),"points",full.density.length,"max_density",max));
        check("density_integral_matches_samples",Math.abs(sum*full.h*full.h*full.h-full.total())<=1e-10*Math.max(1,full.total()),full.total());
        check("full_cloud_is_connected",components(full,.025f)==1,components(full,.025f));
        double minimum=1;for(double z=-4;z<=4;z+=.1)minimum=Math.min(minimum,full.sample(-1,.65,z));
        check("fuselage_gap_bridged",minimum>.01,map("line","x=-1 y=.65 z=-4..4","minimum_density",minimum));
        check("outside_air_is_clear",full.sample(1e6,1e6,1e6)==0&&full.sample(Double.NaN,0,0)==0&&full.sample(0,Double.POSITIVE_INFINITY,0)==0,"outside and nonfinite coordinates");
        check("deterministic_field",Arrays.equals(full.density,VaporCloudField.build(wing(1),1).density),full.density.length);
        float[] retained=full.density.clone();w.xLe[0]=999;w.y[0]=999;w.z[0]=999;
        check("published_field_independent_of_input_mutation",Arrays.equals(retained,full.density),"wing snapshot changed after build");
        boolean budgets=true;List<Object> sizes=new ArrayList<>();
        for(double scale:new double[]{.01,.1,1,8,1000}){
            VaporCloudField f=VaporCloudField.build(wing(scale),1);
            budgets&=f.nx<=VaporCloudField.MAX_DIMENSION&&f.ny<=VaporCloudField.MAX_DIMENSION&&f.nz<=VaporCloudField.MAX_DIMENSION&&f.density.length<=VaporCloudField.MAX_POINTS&&Double.isFinite(f.total());
            sizes.add(map("scale",scale,"dimensions",List.of(f.nx,f.ny,f.nz),"points",f.density.length,"total",f.total()));
        }
        check("size_budget_without_aircraft_limit",budgets,sizes);
        check("null_and_empty_wings_clear",VaporCloudField.build(null,1).isEmpty()&&VaporCloudField.build(new VaporWing(0),1).isEmpty(),"empty inputs");
        check("nonfinite_strength_clear",VaporCloudField.build(wing(1),Double.NaN).isEmpty()&&VaporCloudField.build(wing(1),Double.POSITIVE_INFINITY).isEmpty(),"NaN and positive infinity");
        VaporWing bad=wing(1);bad.y[0]=Double.NaN;bad.halfWidth[1]=-1;bad.xLe[2]=Double.POSITIVE_INFINITY;
        VaporCloudField filtered=VaporCloudField.build(bad,1);boolean ok=true;for(float d:filtered.density)ok&=Float.isFinite(d)&&d>=0&&d<=1;
        check("invalid_strips_filtered",ok&&!filtered.isEmpty(),filtered.total());
        VaporAeroResult legacy=new VaporAeroJob(wing(1),60,4,EX,EY,EZ,1,1).call();
        VaporAeroResult cloudOnly=new VaporAeroJob(wing(1),60,4,EX,EY,EZ,1,1,false).call();
        boolean noShells=true,legacyShells=false;for(VaporMesh shell:cloudOnly.shells)noShells&=shell==null;
        for(VaporMesh shell:legacy.shells)legacyShells|=shell!=null&&shell.triangles>0;
        check("optional_shells_preserve_physics_and_cloud",noShells&&legacyShells&&Arrays.equals(legacy.field.density,cloudOnly.field.density)
            &&Arrays.equals(legacy.cloudField.density,cloudOnly.cloudField.density)&&Arrays.equals(legacy.emitPoints,cloudOnly.emitPoints)
            &&Arrays.equals(legacy.emitCumulative,cloudOnly.emitCumulative),map("legacy_has_shells",legacyShells,"cloud_only_has_no_shells",noShells));
        VaporWing roundA=new VaporWing(2),roundB=new VaporWing(2);
        double spanA=19.48196674839289,spanB=19.481966748492887;
        for(int side=0;side<2;side++){
            roundA.set(side,(side==0?-1:1)*(spanA/2-.5),.5,4,-3,0,side);
            roundB.set(side,(side==0?-1:1)*(spanB/2-.5),.5,4,-3,0,side);
        }
        VaporCloudField fa=VaporCloudField.build(roundA,1),fb=VaporCloudField.build(roundB,1);VaporCloudState rounding=new VaporCloudState();
        rounding.accept(result(fa,1,1,EX),100);float beforeRounding=rounding.sample(-1,.65,0,110);rounding.accept(result(fb,1,1,EX),110);
        check("ceil_boundary_rounding_keeps_cloud",fa.sameGrid(fb)&&Math.abs(rounding.sample(-1,.65,0,110)-beforeRounding)<1e-6,
            map("first_dimensions",List.of(fa.nx,fa.ny,fa.nz),"next_dimensions",List.of(fb.nx,fb.ny,fb.nz),"before",beforeRounding,"after",rounding.sample(-1,.65,0,110)));
        VaporWing transformed=wing(1);double cs=Math.cos(.71),sn=Math.sin(.71),origin=28000000;
        for(int i=0;i<transformed.count;i++){
            double x=transformed.xLe[i],z=transformed.z[i],wx=origin+cs*x+sn*z,wz=-origin-sn*x+cs*z;
            transformed.xLe[i]=cs*(wx-origin)-sn*(wz+origin);transformed.z[i]=sn*(wx-origin)+cs*(wz+origin);
        }
        VaporCloudField original=VaporCloudField.build(wing(1),1),roundtrip=VaporCloudField.build(transformed,1);
        rounding.clear();rounding.accept(result(original,1,1,EX),100);beforeRounding=rounding.sample(-1,.65,0,110);rounding.accept(result(roundtrip,1,1,EX),110);
        check("world_transform_roundtrip_keeps_cloud",original.sameGrid(roundtrip)&&Math.abs(rounding.sample(-1,.65,0,110)-beforeRounding)<1e-6,
            map("before",beforeRounding,"after",rounding.sample(-1,.65,0,110),"same_grid",original.sameGrid(roundtrip)));
    }
    private static void transitions(){
        VaporCloudField full=VaporCloudField.build(wing(1),1),mid=VaporCloudField.build(wing(1),.45),zero=VaporCloudField.build(wing(1),0);
        List<double[]> points=probes(full);check("probe_points_nonempty",points.size()>100,points.size());
        float[] target=samples(full,points),middle=samples(mid,points);
        VaporAeroResult a=result(full,1,1,EX),b=result(mid,1,1,EX),z=result(zero,1,1,EX);
        VaporCloudState state=new VaporCloudState();state.accept(a,100);
        check("first_field_starts_clear",mass(snapshot(state,points,100))==0,"no initial full-strength pop");
        float[] half=snapshot(state,points,102),end=snapshot(state,points,104);boolean bounded=true;
        for(int i=0;i<half.length;i++)bounded&=half[i]>=0&&half[i]<=target[i];
        check("first_field_gradual_then_exact",bounded&&mass(half)>0&&mass(half)<mass(target)&&maxDiff(end,target)<1e-6,map("middle_mass",mass(half),"target_mass",mass(target),"end_max_error",maxDiff(end,target)));
        float[] before=snapshot(state,points,105);state.accept(b,105);float[] after=snapshot(state,points,105);
        check("same_grid_update_no_instant_jump",maxDiff(before,after)<1e-6,maxDiff(before,after));
        check("same_grid_update_reaches_target",maxDiff(snapshot(state,points,109),middle)<1e-6,maxDiff(snapshot(state,points,109),middle));
        state.clear();state.accept(a,100);before=snapshot(state,points,101);state.accept(b,101);after=snapshot(state,points,101);
        check("interrupted_fade_starts_at_displayed_field",maxDiff(before,after)<1e-6,maxDiff(before,after));
        check("interrupted_fade_reaches_new_target",maxDiff(snapshot(state,points,105),middle)<1e-6,maxDiff(snapshot(state,points,105),middle));
        state.accept(z,106);before=snapshot(state,points,106);half=snapshot(state,points,108);end=snapshot(state,points,110);
        check("zero_target_fades_instead_of_disappearing",mass(before)>0&&mass(half)>0&&mass(half)<mass(before)&&mass(end)==0,map("before_mass",mass(before),"half_mass",mass(half),"end_mass",mass(end)));
        check("completed_zero_target_invisible",!state.visible(110),state.visible(110));
        state.clear();state.accept(a,100);before=snapshot(state,points,103);state.accept(a,103);after=snapshot(state,points,103);
        check("same_result_does_not_restart_fade",maxDiff(before,after)==0&&maxDiff(snapshot(state,points,104),target)<1e-6,map("repeat_error",maxDiff(before,after),"finish_error",maxDiff(snapshot(state,points,104),target)));
        state.clear();state.accept(a,100);before=snapshot(state,points,101);state.fadeOut(101);after=snapshot(state,points,101);
        check("explicit_fade_starts_at_visible_field",maxDiff(before,after)<1e-6&&mass(before)>0,maxDiff(before,after));
        half=snapshot(state,points,103);state.fadeOut(103);state.accept(a,103);
        check("repeated_fade_and_old_result_do_not_restart",maxDiff(half,snapshot(state,points,103))==0&&mass(snapshot(state,points,105))==0,map("repeat_difference",maxDiff(half,snapshot(state,points,103)),"end_mass",mass(snapshot(state,points,105))));
        state.accept(b,106);check("new_result_recovers_after_fade",mass(snapshot(state,points,106))==0&&maxDiff(snapshot(state,points,110),middle)<1e-6,maxDiff(snapshot(state,points,110),middle));
        for(String change:new String[]{"identity","scan_version","axes","grid"}){
            state.clear();state.accept(a,100);VaporAeroResult next=switch(change){
                case "identity"->result(full,2,1,EX);case "scan_version"->result(full,1,2,EX);
                case "axes"->result(full,1,1,new double[]{0,0,-1},new double[]{1,0,0});default->result(VaporCloudField.build(wing(1.4),1),1,1,EX);};
            state.accept(next,110);float[] reset=snapshot(state,points,110);
            check("safe_reset_"+change,mass(reset)==0&&state.result()==next,map("initial_mass",mass(reset),"correct_result",state.result()==next));
        }
        for(long base:new long[]{1000L,1L<<24,1L<<32})for(int fps:new int[]{60,144}){
            state.clear();state.accept(a,base);Set<Float> values=new HashSet<>();double[] p=points.get(points.size()/2);boolean monotone=true;float previous=-1;
            int frames=fps/5;for(int frame=0;frame<=frames;frame++){
                double tick=base+frame*20.0/fps;float v=state.sample(p[0],p[1],p[2],tick);values.add(v);monotone&=v>=previous;previous=v;
            }
            check("transition_every_render_frame_"+base+"_"+fps,monotone&&values.size()==frames+1,map("frames",frames+1,"distinct_density",values.size()));
        }
        state.clear();state.accept(a,100);before=snapshot(state,points,101.123456);after=snapshot(state,points,101.123456);
        check("paused_frame_repeat_exact",Arrays.equals(before,after),maxDiff(before,after));
        state.accept(result(full,1,1,new double[]{0,0,-1}),110);
        check("invalid_nonorthogonal_axes_clear",state.result()==null&&!state.visible(111),"duplicated chord/span direction");
        state.clear();check("clear_releases_cloud_state",state.result()==null&&state.field().isEmpty()&&!state.visible(999)&&state.sample(-1,.65,0,999)==0,"after clear");
    }
    public static void main(String[] args){fields();transitions();long failures=checks.stream().filter(m->!(Boolean)m.get("pass")).count();System.out.println(json(map("checks",checks,"passed",checks.size()-failures,"failed",failures,"pass",failures==0)));}
}
'''


def run(root):
    hashes = {}
    with tempfile.TemporaryDirectory(prefix="vapor-cloud-fields-") as directory:
        scratch = Path(directory)
        for name in PRODUCTION:
            target = scratch / PACKAGE / (name + ".java")
            target.parent.mkdir(parents=True, exist_ok=True)
            content = (root / SOURCE / (name + ".java")).read_bytes()
            target.write_bytes(content)
            hashes[SOURCE + name + ".java"] = hashlib.sha256(content).hexdigest()
        (scratch / PACKAGE / "VaporCloudFieldProbe.java").write_text(JAVA)
        jvm = ["java", "-XX:ActiveProcessorCount=2", "-Xmx512m"]
        compile_command = jvm + ["-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(scratch / "classes")]
        compile_command.extend(str(path) for path in sorted(scratch.rglob("*.java")))
        compiled = subprocess.run(compile_command, capture_output=True, text=True)
        if compiled.returncode:
            raise RuntimeError(compiled.stderr)
        result = subprocess.run(jvm + ["-cp", str(scratch / "classes"), PACKAGE.replace("/", ".") + ".VaporCloudFieldProbe"], capture_output=True, text=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        payload = json.loads(result.stdout)
        payload["source_sha256"] = hashes
        payload["tool_sha256"] = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
        payload["scope"] = "Unmodified production pure-Java field and transition classes; no Minecraft, Forge, rendering driver or game frame-time assertions."
        return payload


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    report = run(args.root.resolve())
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2, allow_nan=False) + "\n")
    print(json.dumps({"report": str(args.out), "pass": report["pass"], "passed": report["passed"], "failed": report["failed"], "failures": [r for r in report["checks"] if not r["pass"]]}, indent=2))
    return 0 if report["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
