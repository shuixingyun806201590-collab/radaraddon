#!/usr/bin/env python3
"""Render exported production object geometry with production GLSL into a full offscreen frame.
The town and lightmap are controlled fixtures. These PNGs are not game screenshots or evidence of pack/FPS parity.
"""
import argparse,json
from pathlib import Path
import numpy as np
from PIL import Image,ImageDraw
from gl_fixture import Fixture,compile_module

def look_at(eye,center):
    f=center-eye;f/=np.linalg.norm(f);r=np.cross(f,[0,1,0]);r/=np.linalg.norm(r);up=np.cross(r,f)
    m=np.eye(4);m[:3,:3]=np.array([r,up,-f]);m[:3,3]=-m[:3,:3]@eye;return m

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--scene',type=Path,required=True);parser.add_argument('--output',type=Path,required=True);parser.add_argument('--shaders',type=Path);parser.add_argument('--baseline',action='store_true')
    a=parser.parse_args();a.output.mkdir(parents=True,exist_ok=True)
    if a.shaders:compile_module.SHADERS=a.shaders
    def render(gl,program):
        f=Fixture(gl,program,960,720);raw=(a.scene/'town-fine.bin').read_bytes();count=f.vertices(raw)
        f.fn('glEnable',None,__import__('ctypes').c_uint)(0x0b71);f.fn('glDepthFunc',None,__import__('ctypes').c_uint)(0x0201)
        eye=np.array([91.,72.,98.]);view=look_at(eye,np.array([31.,7.,30.]));p=np.eye(4);p[0,0]=1/48;p[1,1]=1/36;p[2,2]=-2/220;p[2,3]=-1
        f.matrix('ModelViewMat',view);f.matrix('ProjMat',p);f.uniform('FarOrigin',*-eye);f.uniform('FarDhCoverageLevels',0,integer=True)
        cell=np.floor(eye[[0,2]]/16).astype(int);f.uniform('FarDhCoverageCameraCell',*cell,integer=True);f.uniform('FarDhCoverageCameraFraction',*(eye[[0,2]]-cell*16))
        shadow=np.fromfile(a.scene/'shadow.rgba32i',dtype='<i4').reshape(768,512,4);f.shadow(shadow);f.uniform('FarObjectShadowReady',1)
        def sun(direction):
            world=np.array(direction,dtype=float);world/=np.linalg.norm(world);f.uniform('FarAirSun',*world);f.uniform('SunDir',*(view[:3,:3]@world))
        sun((.7,.85,.4));f.uniform('FarLandLit',1);bg=(.53,.67,.79,1)
        day=f.render(count,bg);f.uniform('FarObjectShadowReady',0);open_sky=f.render(count,bg);f.uniform('FarObjectShadowReady',1)
        sun((-.7,.85,-.4));reverse=f.render(count,bg);sun((.7,.85,.4))
        f.lightmap(day=.025);f.uniform('FarWaterLight',.06,.06,.08);sun((.7,-.8,.4));night=f.render(count,(.035,.05,.08,1))
        f.lightmap(day=.65,weather=.55);f.uniform('FarWaterLight',.38,.4,.43);sun((.7,.85,.4));f.uniform('FarSkyParams',0,0,.3);rain=f.render(count,(.31,.37,.42,1))
        f.lightmap();f.uniform('FarWaterLight',.99,.99,.99);f.uniform('FarSkyParams',0,0,1);f.uniform('FarMode',1);f.uniform('SunColour',.65,.58,.5);pack=f.render(count,bg)
        frames={'day':day,'night':night,'rain':rain,'after-pack':pack,'no-shadow-control':open_sky,'sun-reversed':reverse}
        for name,frame in frames.items():Image.fromarray(frame).save(a.output/(name+'.png'))
        background=np.array([round(x*255) for x in bg[:3]],np.uint8);mask=np.max(np.abs(day[:,:,:3].astype(int)-background),axis=2)>3
        delta=np.max(np.abs(day.astype(int)-open_sky.astype(int)),axis=2)
        moved=np.max(np.abs(day.astype(int)-reverse.astype(int)),axis=2)
        roofs=mask&(day[:,:,0]>day[:,:,1]*1.18)&(day[:,:,0]>55)
        trees=mask&(day[:,:,1]>day[:,:,0]*1.18)&(day[:,:,1]>25)
        metrics={'production_vertices':count,'occupied_pixels':int(mask.sum()),'red_roof_pixels':int(roofs.sum()),'leaf_grass_pixels':int(trees.sum()),
                 'shadow_changed_pixels_gt8':int((delta>8).sum()),'sun_direction_changed_pixels_gt8':int((moved>8).sum()),
                 'day_mean_on_geometry':float(day[:,:,:3][mask].mean()),'night_mean_on_geometry':float(night[:,:,:3][mask].mean())}
        (a.output/'metrics.json').write_text(json.dumps(metrics,indent=2)+'\n')
        if not a.baseline:
            assert metrics['occupied_pixels']>70000,metrics
            assert metrics['red_roof_pixels']>1000 and metrics['leaf_grass_pixels']>10000,metrics
            assert metrics['shadow_changed_pixels_gt8']>1500 and metrics['sun_direction_changed_pixels_gt8']>2000,metrics
            assert metrics['night_mean_on_geometry']<metrics['day_mean_on_geometry']*.3,metrics
        panels=[('Day / real texture albedo + lightmap + AO + projected height shadows','day'),('Night / captured block lights remain local','night'),('Rain / current lightmap and reduced direct shadow contrast','rain'),('After-pack path / sky colour + own height occlusion (not pack shadow map)','after-pack')]
        sheet=Image.new('RGB',(1920,1516),(22,26,31));d=ImageDraw.Draw(sheet)
        d.text((20,8),'CONTROLLED OFFSCREEN REGRESSION / actual production mesh + GLSL / NOT a Minecraft screenshot',(235,239,244))
        for i,(label,name) in enumerate(panels):
            x=(i%2)*960;y=(i//2)*746+24;d.text((x+14,y+5),label,(235,239,244));sheet.paste(Image.fromarray(frames[name][:,:,:3]),(x,y+26))
        sheet.save(a.output/'town-lighting-matrix.png')
        print(json.dumps(metrics,indent=2));print('Full-frame controlled scene PASS' if not a.baseline else 'Baseline control rendered; no V2 acceptance claim')
    compile_module.main(render)
if __name__=='__main__':main()
