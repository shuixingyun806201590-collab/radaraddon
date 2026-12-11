#!/usr/bin/env python3
"""Diagnose actual ground-shadow GLSL publication, fade and world-anchor behavior.

This is a bounded controlled-input diagnostic. It does not claim that every
cloud/weather/lightning scene or a shader pack has been tested.
"""
import argparse
import ctypes as C
import hashlib
import importlib.util
import json
from pathlib import Path
import numpy as np

ROOT=Path(__file__).resolve().parents[4]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--root',type=Path,default=ROOT)
parser.add_argument('--report',type=Path,required=True)
args=parser.parse_args()
spec=importlib.util.spec_from_file_location('shadow_compare',ROOT/'tools/ai/weather_perf/gpu/shadow_compare.py')
support=importlib.util.module_from_spec(spec)
spec.loader.exec_module(support)
folder=args.root/'src/main/resources/assets/radaraddon/shaders/cloud'
gl=support.GL()
fragment='''#version 330 core
in vec2 uv;
out vec4 result;
uniform vec3 Camera, Sun, ProbePoint;
uniform mat4 InverseView;
'''+support.read_shader(folder/'depth.glsl')+'\n'+support.read_shader(folder/'ground_shadow.glsl')+'''
void main(){
 vec3 ray=ProbePoint-Camera;
 float range=length(ray);
 vec4 surface=cloudOverLitSurface(vec4(.1,.2,.3,.25),ray,range);
 result=vec4(cloudSurfaceLight(ray,range),surface.a,surface.r,surface.b);
}
'''
program=gl.program(support.read_shader(folder/'cumulus.vert'),fragment,'actual ground shadow helpers')
target=support.output_target(gl,4,4)
records=[]
def check(name,passed,**details):
    records.append({'name':name,'passed':bool(passed),**details})
def draw(texture,point=(0.,63.,0.),bounds=(0.,0.,8192.,1.),ready=1,sun=(0.,1.,0.)):
    gl.glBindFramebuffer(support.FBO,target)
    gl.glViewport(0,0,4,4)
    gl.glUseProgram(program)
    support.bind_texture(gl,program,8,'GroundShadowMap',texture)
    for name,value in {'Camera':[0.,100.,0.],'Sun':list(sun),'InverseView':np.eye(4),'ProbePoint':list(point),'GroundShadowReady':ready,'GroundShadowLayout':[64.,8.],'GroundShadowHeights':[51.,3340.],'GroundShadowBounds':list(bounds)}.items():
        gl.uniform(program,name,value)
    gl.glDrawArrays(0x0004,0,3)
    gl.glFinish()
    data=support.read_output(gl,4,4)
    assert np.isfinite(data).all()
    assert float(np.max(abs(data-data[0,0])))==0.
    return data[0,0].copy()

dark=support.upload_field(gl,np.zeros((8,64,64),np.float32),False)
first=draw(dark)
check('full_shadow_is_attenuation_not_additive',abs(float(first[0])-.7)<1e-6 and abs(float(first[1])-.475)<1e-6,rgba=first.tolist())
same=[draw(dark) for _ in range(32)]
check('identical_frames_do_not_brighten',all(np.array_equal(x,first) for x in same),frames=32)
same_texture=support.upload_field(gl,np.zeros((8,64,64),np.float32),False)
check('identical_complete_texture_swap_is_exact',np.array_equal(draw(same_texture),first))
fade=[float(draw(dark,bounds=(0.,0.,8192.,float(f)))[0]) for f in np.linspace(0.,1.,17)]
check('initial_fade_only_darkens',all(b<=a+1e-6 for a,b in zip(fade,fade[1:])) and abs(fade[0]-1)<1e-6 and abs(fade[-1]-.7)<1e-6,factors=fade)
edge=[float(draw(dark,point=(float(x),63.,0.))[0]) for x in np.arange(0,8192+16,16)]
steps=np.diff(edge)
check('cache_edge_fades_continuously',float(steps.min())>=-1e-6 and float(steps.max())<.0055 and abs(edge[-1]-1)<1e-6,max_step_per_16m=float(steps.max()),points=len(edge))
check('not_ready_is_the_explicit_full_light_fallback',float(draw(dark,ready=0)[0])==1.,maximum_fallback_light_change=float(draw(dark,ready=0)[0]-first[0]))
check('night_has_no_sun_shadow',float(draw(dark,sun=(0.,-1.,0.))[0])==1.)
check('above_all_clouds_has_no_sun_shadow',float(draw(dark,point=(0.,4000.,0.))[0])==1.)

def aligned_field(center):
    centers=center+((np.arange(64)+.5)/64*2-1)*8192
    values=.45+.2*np.sin(centers*.0007)
    return support.upload_field(gl,np.broadcast_to(values,(8,64,64)).astype(np.float32),False)
old_field,new_field=aligned_field(0.),aligned_field(256.)
anchor_errors=[]
for x in [-5000.,-1500.,-10.,0.,1200.,5000.]:
    for z in [-1024.,0.,1450.]:
        before=draw(old_field,point=(x,63.,z))
        after=draw(new_field,point=(x-256,63.,z))
        anchor_errors.append(float(np.max(abs(before-after))))
check('256m_reanchor_preserves_same_world_receivers',max(anchor_errors)<2e-6,receivers=len(anchor_errors),max_error=max(anchor_errors))

# Exercise the real production cache shader and the existing explicit two-buffer
# test controller. The schedule itself is separately run as actual Java.
variant=support.Variant(gl,'diagnostic',folder)
fields=support.fixtures(gl)
variant.generation(support.common(),*fields['clear'])
old_map=variant.field.read_front().copy()
old_front=variant.field.front
old_light=draw(variant.field.textures[old_front])
partial=[]
for layer in range(7):
    variant.draw_layer(layer,support.common(),*fields['storm'])
    gl.glFinish()
    map_equal=np.array_equal(variant.field.read_front(),old_map)
    light_equal=np.array_equal(draw(variant.field.textures[variant.field.front]),old_light)
    partial.append(map_equal and light_equal and variant.field.front==old_front)
check('seven_back_layers_never_clear_published_light',all(partial),layers=len(partial),light_before=old_light.tolist())
variant.draw_layer(7,support.common(),*fields['storm'])
gl.glFinish()
published=draw(variant.field.textures[variant.field.front])
check('eighth_layer_publishes_complete_shadow',variant.field.front!=old_front and float(published[0])<float(old_light[0])-.1,old_light=float(old_light[0]),new_light=float(published[0]))

paths=[folder/name for name in ['ground_shadow.glsl','ground_shadow.frag','composite.frag','volume.glsl']]
result={'scope':'Actual production shadow helper/cache GLSL with controlled atlas, density and depth inputs; complete-swap controller is explicit test support. No live game, BSL, user GPU, all-weather or whole-compositor-scene claim.','baseline_commit':'d9bae296ad9dbe427f21bc34760e2275e1f64f1d','renderer':gl.renderer,'version':gl.version,'checks':len(records),'failures':sum(not x['passed'] for x in records),'tests':records,'source_sha256':{str(p.relative_to(args.root)):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths},'production_changed':False}
args.report.parent.mkdir(parents=True,exist_ok=True)
args.report.write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result))
raise SystemExit(1 if result['failures'] else 0)
