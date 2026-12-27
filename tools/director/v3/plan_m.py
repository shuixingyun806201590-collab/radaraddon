"""Camera decisions for the accepted native take. Local coordinates refer to the trench midpoint."""
import sys,json
from pathlib import Path
d=Path(sys.argv[1])
a=json.loads((d/'audit.json').read_text(encoding='utf8'))
assert a['ok'] and a['sha256']=='5e9034ede55d563b4733574303c09e80314627fe05f1a0ffcb497b1f81ff2f53'
cams=[]
cuts=[]
def cut(name,group,tick,n,frames,fov,eye1,eye2,subject=None,roll=0,speed=1,pull=False):
    def w(p):return [p[0]+22976,p[1],p[2]+6376]
    c=dict(camId=name,archetype='aftermath_pullback' if pull else 'lineup_flyby',fov=fov,rollDeg=roll,avoidOcclusion=False,smoothTauSec=.03)
    if isinstance(eye1,str):
        c.update(archetype='projectile_bridge',followEntity=eye1,localOffset=eye2,lookAtEntity=eye1)
    else:
        c.update(dollyStart=w(eye1),dollyEnd=w(eye2))
        if isinstance(subject,str):c['lookAtEntity']=subject
        else:c['lookAt']=w(subject)
    cams.append(c)
    cuts.append(dict(camId=name,startTick=tick,endTick=tick+n,frames=frames,speed=speed,**{'pass':group}))
cut('high',1,25,61,90,78,(-119,125,-73),(-72,80,-48),(8,72,4))
cut('trench',1,260,110,165,79,(-85,77,-50),(85,75,-51),(0,73,-14),-2)
cut('rush',1,182,75,112,70,(-34,72.52,128.1),(-31.8,72.45,112.9),(-24,72.3,79))
cut('shoulder',2,1840,56,83,62,(-51.8,69.75,-46.2),(-47.8,73.8,-43.9),(0,77,0))
cut('strafe',1,542,27,40,54,(60,161,307),(62,156,269),'ship_10')
cut('flight',1,569,16,24,49,(116,149,77),(115,147,52),'ship_10',-2)
cut('bomb',1,585,57,86,61,'proj_803a2a68-c4d2-4410-b882-d3a4572d69a1',[-3.6,2.2,-7.5])
cut('strike',1,642,10,15,65,(99,77,9),(94,79,4),(73,72,-4))
cut('duel',2,406,58,81,46,(-56,85,40),(-43,77,0),(-5,76,7))
cut('break',2,1924,46,69,47,(16,78,25),(28,81,15),(0,73,5))
cut('salvo',2,2579,26,48,51,(-42,79,7),(-33,76,-11),(-15,76,-2),speed=.82)
cut('bridge',1,2601,4,7,63,'proj_75448307-265e-4e40-8538-021102c79866',[2,1.6,-8],speed=.8)
cut('wreck',2,2605,53,80,61,(-38,76,-23),(-34,83,-45),(-18,76,-33))
cut('panorama',2,2658,40,60,52,(52,95,-62),(82,113,-34),(-8,74,-12))
cut('pair',2,632,30,45,48,(66,160,179),(63,170,111),'ship_10',-3)
cut('advance',2,225,20,30,48,(-46,75,38),(-30,73,30),(-14.5,74,58))
cut('pull',2,2808,66,99,60,(60,110,58),(144,175,108),(-4,72,-8),pull=True)
source=Path(a['take']).stem+('_wing' if (d.parents[2]/'play-v3m').exists() else '')
if (d.parents[2]/'column').exists():source+='_line'
(d/'director_plan.json').write_text(json.dumps(dict(takeId=source,timeline=cuts,cameras=cams,screenshots=[27,156,309,412,479,505,554,609,655,729,806,817,849,900,992,1075]),indent=2),encoding='utf8')
