"""Fault injection on copies of a real recording. No Minecraft or video exports."""
import argparse
import contextlib
import copy
import io
import json
import tempfile
from pathlib import Path
from preflight import verify, dump, lerp, HIT, SPAWN

def reject(root,original,label,edit,expected):
    data=copy.deepcopy(original)
    edit(data)
    test=root/'copy.json'
    dump(test,data)
    try:
        with contextlib.redirect_stdout(io.StringIO()):
            verify(root,test)
    except ValueError as failure:
        if str(failure)!='failed preflight':raise
    else:raise AssertionError('fault went undetected '+label)
    reasons=[row for row in (root/'gate.txt').read_text('utf8').splitlines() if row.startswith('FAIL')]
    if not any(expected in row for row in reasons):raise AssertionError((label,reasons))
    if (root/'go.txt').exists():raise AssertionError('gate released')
    print('blocked',label)

def run(take):
    data=json.loads(take.read_text('utf8'))
    assert lerp([[0,1,2],[1,2,4],[1,4,5],[3,6,7]],2)==[5,6]
    def short(d):d['fieldSurvey']['metrics']['span']=59
    def jam(d):d['fieldSurvey']['metrics']['s50Foot1Contacts']=0
    def decoy(d):d['fieldSurvey']['plane']['id']='ship_missing'
    def freeze(d):
        for path in d['fieldSurvey']['squads']['bravo'].values():path[-1][1:]=path[0][1:]
    def omit(d):
        key=next(iter(d['fieldSurvey']['squads']['alpha']))
        f=d['frames'][100]
        f['actors']=[a for a in f['actors'] if a['id']!='living_'+key]
    def halt(d):
        key=d['fieldSurvey']['ships']['n1000']
        points=[a for f in d['frames'] for a in f['actors'] if a['id']==key]
        points[-1]['pos']=points[0]['pos']
    def retreat(d):
        key=d['fieldSurvey']['ships']['s50']
        points=[a for f in d['frames'] for a in f['actors'] if a['id']==key]
        points[-1]['pos'][2]=points[0]['pos'][2]-34
    def silence(d):
        d['events']=[e for e in d['events'] if e.get('sourceModel')!='infantry' or e.get('serverTick',0)<270]
    with tempfile.TemporaryDirectory() as directory:
        root=Path(directory)
        with contextlib.redirect_stdout(io.StringIO()):
            verify(root,take)
        print("unchanged recording passed")
        for label,edit,text in [
                ('59-block trench',short,'trench'),('leg not stepping',jam,'S50 gait'),
                ('aircraft without a VS hull',decoy,'VS aircraft'),('idle section',freeze,'bravo'),
                ('missing rifleman',omit,'24 native'),('stationary giant',halt,'n1000 ship'),
                ('same direction',retreat,'s50 ship'),('no sustained infantry fire',silence,'infantry PROJECTILE')]:
            reject(root,data,label,edit,text)
        for source in ['n1000','n90m','s50','infantry']:
            for event in [SPAWN,HIT]:
                def remove(d):
                    d['events']=[e for e in d['events'] if e.get('sourceModel')!=source or e['type']!=event]
                reject(root,data,source+' without '+event,remove,source+' PROJECTILE')

if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('take',type=Path)
    run(p.parse_args().take)
