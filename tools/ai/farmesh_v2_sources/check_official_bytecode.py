#!/usr/bin/env python3
"""Inspect shipped MC/DH bytecode for the async gateway, FULL ticket level and absolute terrain-point Y contracts."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess


def javap(jar, name):
    return subprocess.check_output(['java','-m','jdk.jdeps/com.sun.tools.javap.Main','-private','-c','-classpath',str(jar),name],text=True)


def method(text, name):
    parts=re.split(r'\n(?=  (?:public|protected|private) )',text)
    matches=[s for s in parts if re.search(r'\b'+re.escape(name)+r'\(',s.split('\n',1)[0])]
    if not matches:raise AssertionError('Method not found: '+name)
    return '\n'.join(matches)


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--minecraft',type=Path,required=True)
    p.add_argument('--dh',type=Path,action='append',required=True);p.add_argument('--output',type=Path,required=True)
    a=p.parse_args();out=[]
    cache=method(javap(a.minecraft,'net.minecraft.server.level.ServerChunkCache'),'getChunkFuture')
    assert 'managedBlock' in cache and 'supplyAsync' in cache and 'thenCompose' in cache
    out+=['MC 1.20.1 public getChunkFuture: main-thread managedBlock; off-thread supplyAsync mailbox + thenCompose.',cache]
    ticket=method(javap(a.minecraft,'net.minecraft.server.level.DistanceManager'),'addRegionTicket')
    assert 'FullChunkStatus.FULL' in ticket and 'isub' in ticket
    out+=['radius 0 subtracts 0 from FULL level (33), not BLOCK_TICKING/ENTITY_TICKING.',ticket]
    scanner=method(javap(a.minecraft,'net.minecraft.world.level.chunk.storage.IOWorker'),'scanChunk')
    assert 'submitTask' in scanner and '.join:' not in scanner and '.get:' not in scanner
    out+=['Vanilla header scanner is asynchronous mailbox submission.',scanner]
    for jar in a.dh:
        repo=method(javap(jar,'com.seibel.distanthorizons.core.api.external.methods.data.DhApiTerrainDataRepo'),'getTerrainDataColumnArray')
        utility=method(javap(jar,'com.seibel.distanthorizons.core.util.DhApiTerrainDataPointUtil'),'createApiDatapoint')
        assert 'getMinHeight' in repo and 'createApiDatapoint' in repo
        assert 'getBottomY' in utility and 'iadd' in utility and 'DhApiTerrainDataPoint.create' in utility
        out += [f'{jar.name} sha256={hashlib.sha256(jar.read_bytes()).hexdigest()}',
            'API point Y is already absolute: repository passes level.getMinHeight(); utility adds it to stored bottom Y.',utility]
    a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_text('\n\n'.join(out)+'\n')
    print('OFFICIAL_BYTECODE_PASS minecraft=1.20.1 DH='+','.join(j.name for j in a.dh)+' output='+str(a.output))


if __name__=='__main__':main()
