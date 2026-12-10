#!/usr/bin/env python3
"""Render production lightning GLSL using geometry emitted by old/new actual StormFlashField.

Actual Mesa/EGL compilation and drawing. Prefix input is an analytic opaque cloud-deck fixture,
not a simulated Minecraft scene or a measurement of GPU performance in the game.
"""
import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path
import sys

import numpy as np

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
sys.path.insert(0,str(ROOT/'tools/ai/farmesh_cloud_regression'))
from gl_harness import GL,read_shader,perspective,depth_for


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--before',type=Path,required=True)
    ap.add_argument('--after',type=Path,required=True)
    ap.add_argument('--output',type=Path,required=True)
    args=ap.parse_args();args.output.mkdir(parents=True,exist_ok=True)
    old=json.loads(args.before.read_text());new=json.loads(args.after.read_text())
    for key in ['tick','born','cellX','cellZ','seed','x','z']:
        assert old[key]==new[key],('different source event',key,old[key],new[key])
    gl=GL();checks=0;results={};w,h=512,256
    shader=ROOT/'src/main/resources/assets/radaraddon/shaders/cloud'
    vertex=read_shader(shader/'lightning.vert');fragment=read_shader(shader/'lightning.frag')
    program=gl.program(vertex,fragment,'unchanged production lightning GLSL')
    instanced=C.CFUNCTYPE(None,C.c_uint,C.c_int,C.c_int,C.c_int)(gl.egl.eglGetProcAddress(b'glDrawArraysInstanced'))
    gl.glDrawArrays=lambda mode,first,count:instanced(mode,first,6,24)
    near,far=.05,256.
    projection=perspective(near=near,far=far,aspect=w/h)
    inverse=np.linalg.inv(projection)

    def check(v,why):
        nonlocal checks
        checks+=1
        if not v:raise AssertionError(why)

    def draw(label,event,angle=0,prefix=False,scene=1.,dh=None):
        a=np.deg2rad(-angle);c,s=np.cos(a),np.sin(a)
        view=np.array([[1,0,0,0],[0,c,-s,0],[0,s,c,0],[0,0,0,1]],np.float32)
        uniforms={'StormCount':1,'StormOrigin[0]':[0.,event['y'],-1500.,event['intensity']],
            'StormShape[0]':[event['span'],float(event['seed'])],'CameraHeight':64.,
            'ViewProjection':projection@view,'InverseView':np.linalg.inv(view),'Viewport':[float(w),float(h)],
            'InverseProjection':inverse,'CloudInverseProjection':inverse,'CloudPrefixReady':int(prefix),
            'HasFar':0,'HasDh':int(dh is not None),'DhPlanes':[.1,16000.]}
        textures={'SceneDepth':np.full((h,w,1),scene,np.float32)}
        if prefix:
            pw,ph=160,80
            xx=(np.arange(pw)+.5)/pw*2-1;yy=(np.arange(ph)+.5)/ph*2-1
            x,y=np.meshgrid(xx,yy)
            rays=np.stack([x/projection[0,0],y/projection[1,1],-np.ones_like(x)],axis=-1)
            rays/=np.linalg.norm(rays,axis=-1,keepdims=True)
            rays=rays@np.linalg.inv(view)[:3,:3].T
            distances=16*np.expm1(np.arange(64)/63*np.log1p(5000/16))
            altitude=64+distances[:,None,None]*rays[None,:,:,1]
            blocked=altitude>=new['base']
            atlas=np.zeros((64,ph,pw,4),np.float32)
            atlas[...,:3]=blocked[...,None]*.08
            atlas[...,3]=(~blocked).astype(np.float32)
            textures['CloudPrefix']=atlas.reshape(64*ph,pw,4)
            uniforms.update(CloudPrefixSize=[float(pw),float(ph)],CloudPrefixRange=5000.)
        if dh is not None:textures['DhDepth']=np.full((h,w,1),float(depth_for(dh,.1,16000)),np.float32)
        image=gl.draw(program,w,h,textures=textures,uniforms=uniforms)
        check(np.isfinite(image).all(),label+' finite')
        # In the already-composited cloud backdrop, Lprefix=.08 with T=0 has no bolt contrast.
        emitted=np.maximum(image[:,:,:3]-.08*image[:,:,3,None],0)
        results[label]={'alpha_pixels':int(np.count_nonzero(image[:,:,3]>.002)),
            'emissive_pixels':int(np.count_nonzero(emitted.max(axis=2)>.01)),
            'emission_sum':float(emitted.sum())}
        return results[label]

    before=draw('old_ground_horizon',old)
    after=draw('new_ground_horizon',new)
    check(before['alpha_pixels']==0,'actual old high-only event is outside a normal ground-level horizon view')
    check(after['emissive_pixels']>40,'actual new low-cloud event is visibly drawn at ground-level horizon')
    bare=draw('old_looking_up_no_cloud',old,angle=35)
    buried=draw('old_looking_up_opaque_cloud',old,angle=35,prefix=True)
    emerged=draw('new_horizon_opaque_cloud',new,prefix=True)
    check(bare['emissive_pixels']>20,'old geometry itself draws when the camera looks up and no cloud occludes it')
    check(buried['emissive_pixels']==0,'old cloud-core event is correctly hidden by an opaque deck')
    check(emerged['emissive_pixels']>20,'new lower fork retains visible parts beneath the same deck')
    blocked=draw('new_near_scene_occludes',new,scene=float(depth_for(100,near,far)))
    check(blocked['alpha_pixels']==0,'real scene depth still hides lightning')
    blocked=draw('new_dh_occludes',new,dh=500.)
    check(blocked['alpha_pixels']==0,'DH depth still hides lightning')
    expired=dict(new,intensity=0.)
    check(draw('expired_flash',expired)['alpha_pixels']==0,'expired event leaves no bolt')
    report={'checks':checks,'renderer':gl.renderer,'gl':gl.version,'source_event_before':old,'source_event_after':new,
        'pixels':results,'shader_sha256':{'vertex_expanded':hashlib.sha256(vertex.encode()).hexdigest(),'fragment_expanded':hashlib.sha256(fragment.encode()).hexdigest()},
        'scope':'Actual source-generated storm event and production lightning GLSL, short 256m projection, controlled scene/DH depth and analytic opaque cloud-prefix inputs. No real game, shader pack, audio device or FPS measurement.'}
    (args.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report,indent=2))


if __name__=='__main__':main()
