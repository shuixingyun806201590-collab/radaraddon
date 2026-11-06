"""Third-person art poses with two-link arms; no combat or weapon operation."""
import math
import numpy as np
from scipy.spatial.transform import Rotation as R

SCALES={'rifle':.95,'lmg':.92,'svd':.94,'verba':1.0}
RIGHT_GRIP={'rifle':[0,-.8,0],'lmg':[0,-.85,0],'svd':[0,-.8,0],'verba':[0,0,0]}
SUPPORT={'rifle':[0,-.65,-6.0],'lmg':[0,4.0,-9.0],'svd':[0,-.65,-6.5],'verba':[0,0,-4.6]}
LMG_CARRY_SUPPORT=[0,-.65,-7.0]
# Third-person visual stances; positions are stylized model pixels.
STANCE={
 'rifle':{'low':[-3.2,19.8,-4],'high':[-4.7,22,-2.51],'body':[40,55],'yaw':[-25,0],'pitch':[-24,0]},
 'lmg':{'low':[-3.6,20,-3],'high':[-3.9,21.3,-2.435],'body':[45,70],'yaw':[-25,0],'pitch':[-28,0]},
 'svd':{'low':[-5,19.7,-3.8],'high':[-4.8,22.6,-3.465],'body':[55,62],'yaw':[-28,0],'pitch':[-24,0]},
 'verba':{'low':[-4.2,17.1,-2],'high':[-5.6,23.9,-1.3],'body':[25,60],'yaw':[-35,0],'pitch':[5,12]}}
SHOULDERS=[np.array([-5.,22,0]),np.array([5.,22,0])]
UPPER=[np.array([-1.,-4,0]),np.array([1.,-4,0])]
LOWER=np.array([0.,-5,0])
TORSO=np.array([0.,14,0])
LENGTHS={'hold':2.4,'aim':3.6,'reload':3.2,'walk':1.2}
def clips_for(kind):return {k:v for k,v in LENGTHS.items() if kind!='verba' or k!='reload'}
def smooth(t,a,b):
 v=np.clip((t-a)/(b-a),0,1);return v*v*(3-2*v)
def euler(r):return r.as_euler('ZYX',degrees=True)[::-1].tolist()
def rotation(a):return R.from_euler('ZYX',np.asarray(a)[::-1],degrees=True)
def align(a,b):
 a=a/np.linalg.norm(a);b=b/np.linalg.norm(b);q=np.r_[np.cross(a,b),1+np.dot(a,b)]
 if np.linalg.norm(q)<1e-8:return R.from_rotvec(np.array([math.pi,0,0]))
 return R.from_quat(q/np.linalg.norm(q))
def solve_arm(index,shoulder,target,body):
 delta=target-shoulder;distance=np.linalg.norm(delta);l1=np.linalg.norm(UPPER[index]);l2=np.linalg.norm(LOWER)
 assert abs(l1-l2)+.01<distance<l1+l2-.01,('unreachable hand',index,distance,target)
 axis=delta/distance;k=(l1*l1-l2*l2+distance*distance)/(2*distance)
 pole=np.array([-.85 if index==0 else .85,-1.,.2]);pole-=axis*np.dot(axis,pole);pole/=np.linalg.norm(pole)
 elbow=shoulder+k*axis+math.sqrt(l1*l1-k*k)*pole
 upper=align(UPPER[index],elbow-shoulder);lower=align(LOWER,target-elbow)
 return euler(body.inv()*upper),euler(upper.inv()*lower),elbow

def pose(clip,t,kind='rifle'):
 s=SCALES[kind];verba=kind=='verba'
 p=smooth(t,0,1.2)*(1-smooth(t,2.4,3.6)) if clip=='aim' else 0.
 side=smooth(p,0,.65);lift=smooth(p,.35,1)
 reload=smooth(t,0,.55)*(1-smooth(t,2.65,3.2)) if clip=='reload' else 0.
 cfg=STANCE[kind]
 body_yaw=cfg['body'][0]+(cfg['body'][1]-cfg['body'][0])*side
 yaw=cfg['yaw'][0]+(cfg['yaw'][1]-cfg['yaw'][0])*(side if verba else p)-5*reload
 pitch=cfg['pitch'][0]*(1-p)+cfg['pitch'][1]*p+{'rifle':19,'lmg':8,'svd':0,'verba':0}[kind]*reload
 low=np.array(cfg['low'],dtype=float);high=np.array(cfg['high'],dtype=float)
 grip=low+(high-low)*np.array([side,lift,side])
 grip+=np.array([-.2,{'rifle':.5,'lmg':.3,'svd':1.5,'verba':0}[kind],.8 if kind=='svd' else 0])*reload
 if kind=='svd':body_yaw+=20*reload
 if kind=='rifle':body_yaw+=15*reload
 if kind=='lmg':body_yaw+=20*reload
 leg=20*math.sin(2*math.pi*t/1.2) if clip=='walk' else 0.
 breath=.12*math.sin(2*math.pi*t/(1.2 if clip=='walk' else 2.4)) if clip in ['hold','walk'] else 0.
 grip[1]+=breath;pitch+=breath*.65
 body=rotation([0,body_yaw,0]);gun=rotation([pitch,yaw,0]);hand=np.array(SUPPORT[kind])*s
 if kind=='lmg':
  hand=(np.array(LMG_CARRY_SUPPORT)*(1-p)+np.array(SUPPORT[kind])*p)*s
  hand[0]+=3*s*math.sin(math.pi*p)
 mag=-3*s*smooth(t,.6,1.15)*(1-smooth(t,1.85,2.5)) if clip=='reload' else 0.
 hand=hand*(1-reload)+(np.array([0,-1.7,-1.9])*s+[0,mag,0])*reload
 right=grip+gun.apply(np.array(RIGHT_GRIP[kind])*s);left=grip+gun.apply(hand)
 states={n:{'rotation':[0,0,0],'position':[0,0,0]} for n in ['torso','head','right_arm','right_forearm','left_arm','left_forearm','right_leg','left_leg','weapon','magazine']}
 states['torso']['rotation']=[0,body_yaw,0]
 states['head']['rotation']=euler(body.inv()*rotation([-5*(1-p)+5*reload,yaw*p,0]))
 states['weapon']={'rotation':euler(gun),'position':grip.tolist()};states['magazine']['position']=[0,mag,0]
 elbows=[];shoulders=[]
 for i,(side,target) in enumerate(zip(['right','left'],[right,left])):
  sh=TORSO+body.apply(SHOULDERS[i]-TORSO);a,b,el=solve_arm(i,sh,target,body)
  states[side+'_arm']['rotation']=a;states[side+'_forearm']['rotation']=b;elbows.append(el.tolist());shoulders.append(sh.tolist())
 states['right_leg']['rotation']=[leg,0,0];states['left_leg']['rotation']=[-leg,0,0]
 return states,{'weapon_origin':grip.tolist(),'right_grip':right.tolist(),'left_grip':left.tolist(),'elbows':elbows,'shoulders':shoulders,'magazine_offset':mag,'held_scale':s}

if __name__=='__main__':
 for kind in SCALES:
  for clip,duration in clips_for(kind).items():
   for t in np.linspace(0,duration,181):pose(clip,t,kind)
 print('All targets reachable without stretching')
