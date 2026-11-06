"""Preservation gates for the original surface split into articulated arms."""
import json
from pathlib import Path
import numpy as np
from PIL import Image

def check_uniform(d,image,out):
 baseline=json.loads((out/'soldier_unarmed.bbmodel').read_text());old=Image.open(out/'soldier_unarmed.png');actual={e['name']:e for e in d['elements']};articulated='uniform_right_forearm' in actual;count=0
 for e in baseline['elements']:
  original=actual[e['name']]
  if articulated and e['name'] in ['uniform_right_arm','uniform_left_arm']:
   upper=original;lower=actual[e['name'].replace('_arm','_forearm')]
   assert upper['from']==[e['from'][0],18,e['from'][2]] and upper['to']==e['to']
   assert lower['from']==e['from'] and lower['to']==[e['to'][0],18,e['to'][2]]
   for face,q in e['faces'].items():
    expected=np.array(old.crop(q['uv']))
    if face in ['up','down']:value=np.array(image.crop((upper if face=='up' else lower)['faces'][face]['uv']))
    else:value=np.concatenate([np.array(image.crop(p['faces'][face]['uv'])) for p in [upper,lower]],axis=0)
    assert np.array_equal(expected,value),('split sleeve texture changed',e['name'],face)
    count+=1
  else:
   for key in ['from','to','faces']:assert original[key]==e[key],('original body surface changed',e['name'],key)
   for face,q in e['faces'].items():
    assert np.array_equal(np.array(old.crop(q['uv'])),np.array(image.crop(original['faces'][face]['uv']))),('uniform changed',e['name'],face)
    count+=1
 return count
