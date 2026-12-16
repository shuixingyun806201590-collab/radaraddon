#!/usr/bin/env python3
"""Independent review of the production footprint at dense heights and camera offsets."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import numpy as np

ROOT=Path(__file__).resolve().parents[5]
sys.path.insert(0,str(ROOT/'tools/ai/farmesh_cloud_regression'))
sys.path.insert(0,str(ROOT/"tools/ai/cloud60"))
from FormsWind import layer_drift
from gl_harness import GL, read_shader
from storm_footprint_probe import volume_texture

def main(a):
    here=Path(__file__).parent
    a.output.mkdir(parents=True,exist_ok=True)
    classes=a.output/'classes';classes.mkdir(exist_ok=True)
    base=ROOT/'src/main/java/com/yourname/radaraddon'
    sources=[base/'weather'/f'{name}.java' for name in ('RegionalWeatherField','WeatherMotion','WeatherNoise','WeatherSample')]
    sources.append(base/'dhground/client/cloud/CloudShear.java')
    sources.append(base/'dhground/client/cloud/StormCloudFootprint.java')
    result=subprocess.run([str(a.javac),'--release','17','-d',str(classes),*map(str,sources),str(here/'ExtendedFootprintProbe.java')],capture_output=True,text=True)
    (a.output/'compile.txt').write_text(result.stdout+result.stderr)
    assert result.returncode==0,result.stderr
    result=subprocess.run([str(a.javac.with_name('java')),'-cp',str(classes),'com.yourname.radaraddon.dhground.client.cloud.ExtendedFootprintProbe',str(a.shape),str(a.columns),str(a.output)],capture_output=True,text=True)
    (a.output/'java.txt').write_text(result.stdout+result.stderr)
    assert result.returncode==0,result.stderr
    columns=np.genfromtxt(a.output/'columns.csv',delimiter=',',names=True,dtype=None,encoding='utf-8')
    expected=np.genfromtxt(a.output/'samples.csv',delimiter=',',names=True)
    shape=a.shape.read_bytes();noise=a.noise.read_bytes()
    assert hashlib.sha256(shape).hexdigest()=='af5cd13bf0408f6b8e69f2d849fd9c17ce9ca5be508e2af8c7b2f9de62cfb803'
    assert hashlib.sha256(noise).hexdigest()=='c5717ef0cba3f171348d3a79659a610ebfd9013163f30815718203434579b32f'
    gl=GL()
    textures={'Shape':volume_texture(gl,np.frombuffer(shape,dtype=np.uint8),128,0x8058,0x1401),'Noise':volume_texture(gl,np.frombuffer(noise,dtype='<f4'),32,0x881A,0x1406)}
    folder=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud'
    fragment='#version 330 core\nout vec4 result;\n'+read_shader(folder/'depth.glsl')+read_shader(folder/'volume.glsl')+'''
uniform float TestBase;
uniform vec2 TestOffset;
void main(){
    float y=TestBase-128.0+floor(gl_FragCoord.x)*6.25;
    vec3 p=vec3(TestOffset.x,y,TestOffset.y);vec2 extra;vec4 w=weatherAt(p,extra);
    // Isolate thunder from the independent shelf supporting surface rain.
    float scale=impulseAt(p).x;
    result=vec4(clamp(stormForm(p,w.z,extra.x,true)*scale,0.0,1.0),w.z,120.0+extra.x*220.0,scale);
}
'''
    program=gl.program(read_shader(folder/'cumulus.vert'),fragment,'review dense eye/camera offset')
    cases=[];max_violation=0;false_inside=0;without_overhead=0;allowed_total=0;occupied_eyes=0;weak_without_overhead=0;strong_columns=0
    for row in columns:
        uniforms={'TestBase':float(row['base']),'TestOffset':[row['offsetX'],row['offsetZ']],'SeaLevel':63.,'ImpulseCount':0,'WeatherEvolution':float(row['evolution'])}
        uniforms['LayerDrift']=layer_drift(row['tick'])
        if a.impulse=='clearing':
            # A single maximum server-generated event; all tested heights are in its cleared interior.
            uniforms.update({'ImpulseCount':1,'ImpulseCenterAge[0]':[row['offsetX'],row['base']+1400,row['offsetZ'],20.],'ImpulseRadiusStrength[0]':[2700.,1.5]})
        elif a.impulse=='ring':
            # The existing eight-event cap, coincident rings, maximizes amplification near the cloud floor.
            uniforms['ImpulseCount']=8
            for i in range(8):
                uniforms[f'ImpulseCenterAge[{i}]']=[row['offsetX']+340,row['base']+210,row['offsetZ'],1.]
                uniforms[f'ImpulseRadiusStrength[{i}]']=[2700.,1.5]
        for name,a1,a2 in [('WeatherPhase','weatherX','weatherZ'),('StormWeatherPhase','stormX','stormZ'),('StormPatchLargePhase','patchLX','patchLZ'),('StormPatchSmallPhase','patchSX','patchSZ'),('StormBodyPhase','bodyX','bodyZ'),('StormDetailPhase','detailX','detailZ')]:uniforms[name]=[row[a1],row[a2]]
        actual=gl.draw(program,513,1,textures,uniforms)[0]
        java=expected[expected['index']==row['index']]
        # stormForm is now bounded to one before the final impulse, as in the CPU gate.
        raw_upper=java['upper']
        violation=float(np.maximum(np.clip(java['lower']*actual[:,3],0,1)-actual[:,0],actual[:,0]-np.clip(raw_upper*actual[:,3],0,1)).max())
        max_violation=max(max_violation,violation)
        allowed=java['allows'].astype(bool);inside=actual[:,0]>.002
        # At least one actual GPU cloud sample strictly higher than the listener.
        overhead=np.r_[np.maximum.accumulate(inside[:0:-1])[::-1],False]
        bad_inside=int((allowed&inside).sum());bad_overhead=int((allowed&~overhead).sum())
        eligible=row['storm']>=.65 or a.impulse=='none'
        if eligible:
            false_inside+=bad_inside;without_overhead+=bad_overhead;allowed_total+=int(allowed.sum());occupied_eyes+=int(inside.sum());strong_columns+=1
        else:weak_without_overhead+=bad_overhead
        cases.append({'index':int(row['index']),'storm':float(row['storm']),'thunder_strength_eligible':bool(row['storm']>=.65),'offset':[float(row['offsetX']),float(row['offsetZ'])],'bound_violation':max(0.,violation),'allowed':int(allowed.sum()),'gpu_occupied_eyes':int(inside.sum()),'allowed_inside':bad_inside,'allowed_without_overhead':bad_overhead,'impulse_scale_min':float(actual[:,3].min()),'impulse_scale_max':float(actual[:,3].max()),'peak_gpu_density':float(actual[:,0].max())})
    report={'candidate':'working tree identified by source_sha256','impulse':a.impulse,'columns':len(columns),'eligible_columns':strong_columns,'eye_heights':len(expected),'renderer':gl.renderer,'maximum_density_bound_violation':max_violation,'bound_tolerance':.0002,'allowed_eye_positions':allowed_total,'gpu_occupied_eye_positions':occupied_eyes,'allowed_inside_gpu_cloud':false_inside,'allowed_without_gpu_overhead':without_overhead,'weak_storm_ineligible_without_gpu_overhead':weak_without_overhead,'cases':cases,'source_sha256':{str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sources+[folder/'volume.glsl',folder/'cloud_forms.glsl',folder/'cloud_wind.glsl',folder/'disturbance.glsl']},'scope':'Independent dense-height and camera-offset probe; production Java and GLSL with exact shape. Impulse runs count only storm>=.65 in failures because weaker fronts cannot pass the production thunder gate. Source identities recorded; not live game, BSL, sound or FPS.'}
    report['passed']=max_violation<.0002 and false_inside==0 and without_overhead==0 and allowed_total>0 and occupied_eyes>0
    (a.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps({k:v for k,v in report.items() if k not in ('cases','source_sha256')}))
    return report['passed']

if __name__=='__main__':
    p=argparse.ArgumentParser()
    for name in ('javac','shape','noise','columns','output'):p.add_argument('--'+name,type=Path,required=True)
    p.add_argument('--impulse',choices=['none','clearing','ring'],default='none')
    raise SystemExit(0 if main(p.parse_args()) else 1)
