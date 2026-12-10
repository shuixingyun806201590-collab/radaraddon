#!/usr/bin/env python3
"""Actual GLSL pixels: projected sun occlusion, negative coordinates, day/night/AO, lightmap and four-way ownership."""
import numpy as np
from gl_fixture import Fixture,compile_module

def probe(gl,program):
    f=Fixture(gl,program);f.triangle();f.constants();tests=[]
    def pixel():return tuple(map(int,f.render()[0,0]))
    def check(name,ok,data):
        if not ok:raise AssertionError(name+': '+str(data))
        tests.append((name,data))
    daytime=pixel();check('actual day lightmap gives material red, not green heightfield',daytime[0]>150 and daytime[0]>daytime[1]*3,daytime)
    f.constants(ao=.6);ao=pixel();check('captured contact AO darkens same face',ao[0]<daytime[0]*.65,ao);f.constants()
    f.lightmap(day=.03);night=pixel();check('night uses actual low sky texel',max(night[:3])<20,night)
    f.constants(light=0x0f);torch=pixel();check('block light persists in dark enclosed columns',torch[0]>150 and torch[0]>night[0]*8,torch)
    f.constants(lava=True,light=0);lava=pixel();check('emissive lava survives night',lava[0]>=200,lava);f.constants();f.lightmap()
    f.lightmap(weather=.4);rain=pixel();check('rain lightmap darkens geometry',rain[0]<daytime[0]*.5,rain);f.lightmap()
    atlas=np.zeros((768,512,4),np.int32)
    # Fragment is at world x=8,z=7.5 and y=0. +X solar ray intersects a detached tall block at x=12..14.
    atlas[512+3,6]=(12,6,3,1);f.shadow(atlas);f.uniform('FarObjectShadowReady',1)
    blocked=pixel();check('height caster projects onto a separate face',blocked[0]<daytime[0]*.6,blocked)
    f.uniform('FarAirSun',-.7,.7,0);reverse=pixel();check('moving sun moves projected shadow',reverse[0]>blocked[0]*1.6,reverse)
    f.uniform('FarAirSun',.7,.7,0);atlas[515,6]=(12,262,3,1);f.shadow(atlas);stale=pixel()
    check('wrapped stale occluder does not cast a false shadow',stale==daytime,stale)
    atlas[:]=0;f.shadow(atlas);unknown=pixel();check('unknown height data is not a fabricated blocker',unknown==daytime,unknown)
    # Negative coordinates and the near-cascade integer tag path.
    f.uniform('FarOrigin',-8,0,-8);f.uniform('FarDhCoverageCameraCell',0,0,integer=True)
    atlas[512+251,254]=(12,-2,-5,1);f.shadow(atlas);negative=pixel()
    check('negative world shadow tags use floor and signed absolute cells',negative[0]<daytime[0]*.6,negative)
    f.uniform('FarOrigin',8,0,8);f.uniform('FarObjectShadowReady',0);f.owners(coarse=1);f.uniform('FarObject',0)
    check('coarse A suppresses procedural old mountain',pixel()==(0,0,0,0),pixel())
    f.uniform('FarObject',1);f.uniform('FarObjectLod',1);coarse=pixel();check('coarse draws behind its own A claim',coarse[3]==255,coarse)
    f.owners(coarse=2);check('complete empty A=2 clips wide coarse cell',pixel()==(0,0,0,0),pixel())
    f.uniform('FarObject',0);check('complete empty A=2 also removes old mountain',pixel()==(0,0,0,0),pixel());f.uniform('FarObject',1)
    f.owners();check('unknown chunk cannot receive fabricated wide-cell geometry',pixel()==(0,0,0,0),pixel())
    f.owners(coarse=1);f.constants(normal=(1,0,0));f.uniform('FarOrigin',16,0,8);check('max boundary wall uses inward source ownership',pixel()[3]==255,pixel());f.uniform('FarOrigin',8,0,8);f.constants()
    f.owners(fine=1,coarse=1);check('complete fine B atomically suppresses coarse parent',pixel()==(0,0,0,0),pixel())
    f.uniform('FarObjectLod',0);fine=pixel();check('fine stays visible through own B claim',fine==daytime,fine)
    f.owners(dh=1,fine=1,coarse=1);check('actual drawn DH owns the same region',pixel()==(0,0,0,0),pixel())
    f.uniform('FarDhOwnershipRadius',0);check('DH repository without draw proof cannot blank objects',pixel()==daytime,pixel())
    f.owners(vanilla=1);check('compiled vanilla owns the same region',pixel()==(0,0,0,0),pixel());f.owners()
    f.uniform('FarMode',1);f.uniform('FarDhOwnershipRadius',100);f.uniform('FarObjectShadowReady',1);atlas[:]=0;atlas[515,6]=(12,6,3,1);f.shadow(atlas)
    pack_shadow=pixel();f.uniform('FarObjectShadowReady',0);pack_open=pixel()
    check('after-pack path also uses independent projected occlusion',pack_shadow[0]<pack_open[0]*.8,(pack_shadow,pack_open))
    for mode in [0,1]:
        f.uniform('FarMode',mode);f.constants(light=0x0f);f.uniform('FarObjectShadowReady',1);dark_cast=pixel();f.uniform('FarObjectShadowReady',0);dark_open=pixel()
        check(f'zero-sky early-out preserves block-lit result in mode {mode}',dark_cast==dark_open,(dark_cast,dark_open))
    for name,value in tests:print('GL PASS',name,value)
    print(f'Production GLSL regression pixels: {len(tests)} passed; controlled lightmap / scene only')
if __name__=='__main__':
    import argparse
    from pathlib import Path
    p=argparse.ArgumentParser();p.add_argument('--shaders',type=Path);a=p.parse_args()
    if a.shaders:compile_module.SHADERS=a.shaders
    compile_module.main(probe)
