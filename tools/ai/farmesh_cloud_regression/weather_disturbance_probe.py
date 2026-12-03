"""Production GLSL against Java disturbance oracle; no visual/performance acceptance."""
from pathlib import Path
import numpy as np,json
from gl_harness import GL
ROOT=Path(__file__).resolve().parents[3];OUT=ROOT/'build/weather-tests';SH=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud'
gl=GL();source=(SH/'disturbance.glsl').read_text()
p=gl.program((SH/'cumulus.vert').read_text(),'#version 330 core\nin vec2 uv;out vec4 result;uniform vec3 Point;\n'+source+'\nvoid main(){result=vec4(impulseAt(Point),0,1);}','weather disturbance')
rows=np.loadtxt(OUT/'disturbance-oracle.csv',delimiter=',',skiprows=1);maximum=0.;checks=0
for age,x,y,z,count,expected,flash in rows:
 count=int(count);uniforms={'ImpulseCount':count,'Point':[x,y,z]}
 for i in range(count):uniforms.update({f'ImpulseCenterAge[{i}]':[i*40,63,i*-25,age],f'ImpulseRadiusStrength[{i}]':[1800,1.]})
 actual=gl.draw(p,1,1,uniforms=uniforms)[0,0,:2]
 error=float(np.max(np.abs(actual-[expected,flash])));maximum=max(maximum,error);checks+=1
 assert np.isfinite(actual).all() and error<.00002,(age,x,y,z,count,actual,expected,flash,error)
report={'checks':checks,'failed':0,'maximum_error':maximum,'tolerance':.00002,'renderer':gl.renderer,'scope':'production Java / GLSL same shared impulses, 0..8 simultaneous, ages and boundaries; not Minecraft performance or multiplayer acceptance'}
(OUT/'disturbance-gpu.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
