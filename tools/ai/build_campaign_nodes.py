#!/usr/bin/env python3
"""Original vanilla-block campaign architecture. JSON resources are also the preview's geometry source."""
import json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'src/main/resources/data/radaraddon/campaign_structures'
ART=ROOT/'art/campaign_nodes'
class House:
 def __init__(self,name,w,d,title):self.name=name;self.w=w;self.d=d;self.title=title;self.b={};self.entrance=[w//2,0,0]
 def put(self,x,y,z,state):self.b[(x,y,z)]='minecraft:'+state if ':' not in state else state
 def box(self,a,b,s):
  for x in range(a[0],b[0]+1):
   for y in range(a[1],b[1]+1):
    for z in range(a[2],b[2]+1):self.put(x,y,z,s)
 def shell(self,wall='white_terracotta',wood='spruce',roof='spruce',height=4):
  w,d=self.w,self.d
  self.box((1,0,2),(w-2,0,d-2),'stone_bricks');self.box((w//2-1,0,0),(w//2+1,0,1),'stone_bricks')
  self.box((2,1,3),(w-3,height,d-3),'air')
  for y in range(1,height+1):
   for x in range(1,w-1):
    for z in [2,d-2]:self.put(x,y,z,wall)
   for z in range(2,d-1):
    for x in [1,w-2]:self.put(x,y,z,wall)
  for x in [1,w-2]:
   for z in [2,d-2]:self.box((x,1,z),(x,height,z),wood+'_log[axis=y]')
  for x in range(1,w-1):
   for z in [2,d-2]:self.put(x,height,z,wood+'_log[axis=x]')
  for z in range(3,d-2):
   for x in [1,w-2]:self.put(x,height,z,wood+'_log[axis=z]')
  for x in [3,w-4]:
   for z in [2,d-2]:
    self.box((x,2,z),(x,3,z),'glass');self.put(x,1,z,wood+'_planks')
  for z in [4,d-4]:
   for x in [1,w-2]:self.box((x,2,z),(x,3,z),'glass')
  mid=w//2
  self.put(mid,1,2,wood+'_door[facing=north,half=lower,hinge=left,open=false,powered=false]');self.put(mid,2,2,wood+'_door[facing=north,half=upper,hinge=left,open=false,powered=false]')
  for x in range(w):
   rise=min(x,w-1-x);y=height+1+rise
   for z in range(1,d):
    self.put(x,y,z,roof+'_slab[type=bottom,waterlogged=false]' if x==mid else roof+'_stairs[facing='+('east' if x<mid else 'west')+',half=bottom,shape=straight,waterlogged=false]')
   for z in [2,d-2]:
    for yy in range(height+1,y):self.put(x,yy,z,wood+'_planks')
  self.box((mid-1,4,1),(mid+1,4,1),wood+'_log[axis=x]')
  self.put(mid,3,1,'lantern[hanging=true,waterlogged=false]')
  return self
 def table(self,x,z):self.put(x,1,z,'oak_fence');self.put(x,2,z,'oak_pressure_plate[powered=false]')
 def bunk(self,x,z,color='green'):
  self.box((x,1,z),(x,1,z+1),'spruce_slab[type=bottom,waterlogged=false]');self.put(x,2,z,color+'_carpet');self.put(x,2,z+1,'white_carpet')
 def crate(self,x,y,z):self.put(x,y,z,'stripped_spruce_log[axis=y]')
 def save(self):
  self.b={p:s for p,s in self.b.items() if 0<=p[0]<self.w and 0<=p[2]<self.d}
  palette=sorted(set(self.b.values()));index={s:i for i,s in enumerate(palette)}
  size=[self.w,max(y for x,y,z in self.b)+1,self.d]
  doc={'schema':1,'title':self.title,'size':size,'entrance':self.entrance,'palette':palette,'blocks':[[*p,index[s]] for p,s in sorted(self.b.items(),key=lambda r:(r[0][1],r[0][2],r[0][0]))]}
  (OUT/(self.name+'.json')).write_text(json.dumps(doc,ensure_ascii=False,separators=(',',':'))+'\n')
  return {'id':self.name,'title':self.title,'size':size,'blocks':len(self.b),'entrance':self.entrance}

def build():
 OUT.mkdir(parents=True,exist_ok=True);catalog=[]
 h=House('command_house',11,11,'指挥所 · 石木议事屋').shell('white_terracotta','spruce','dark_oak')
 h.box((3,0,4),(7,0,7),'spruce_planks');h.table(4,6);h.table(5,6);h.table(6,6)
 for x in [3,7]:h.put(x,1,6,'spruce_stairs[facing='+('east' if x==3 else 'west')+',half=bottom,shape=straight]')
 h.box((3,2,8),(7,3,8),'green_wool');h.put(5,3,8,'lime_wool');h.put(2,1,7,'cartography_table');h.put(8,1,4,'bookshelf');h.put(8,2,4,'bookshelf')
 catalog.append(h.save())
 h=House('barracks',9,13,'营房 · 长屋').shell('oak_planks','spruce','spruce')
 for x in [2,6]:
  for z in [4,8]:h.bunk(x,z)
 for z in range(3,11):h.put(4,1,z,'brown_carpet')
 h.crate(6,1,10);h.put(2,1,10,'crafting_table');catalog.append(h.save())
 h=House('workshop',13,11,'维修站 · 双开间车棚').shell('stone_bricks','dark_oak','dark_oak')
 # Wide drive-through opening (five blocks, four high) with a contrasting lintel.
 h.box((4,1,2),(8,4,2),'air');h.box((4,4,2),(8,4,2),'stripped_oak_log[axis=x]');h.box((4,0,0),(8,0,3),'polished_andesite')
 h.box((3,0,4),(9,0,8),'smooth_stone');h.box((5,0,4),(7,0,8),'polished_andesite')
 h.box((2,1,4),(2,1,8),'spruce_planks');h.put(2,2,5,'stonecutter[facing=east]');h.put(2,2,7,'anvil[facing=east]');h.put(10,1,5,'crafting_table');h.put(10,1,7,'smithing_table')
 h.box((9,5,7),(9,8,7),'stone_bricks');h.put(9,9,7,'stone_brick_wall');h.crate(10,1,8);h.put(10,2,8,'lantern[hanging=false]')
 catalog.append(h.save())
 h=House('supply_shed',9,9,'补给棚 · 开放货台')
 h.box((1,0,1),(7,0,7),'stone_bricks');h.box((3,0,0),(5,0,0),'stone_bricks')
 for x in [1,7]:
  for z in [1,7]:h.box((x,1,z),(x,4,z),'spruce_log[axis=y]')
 for x in range(9):
  for z in range(9):h.put(x,5+(1 if x>3 and x<6 else 0),z,'spruce_slab[type=bottom]')
 for x in range(2,7):h.put(x,3,7,'spruce_planks')
 for x,z in [(2,5),(3,5),(2,6),(5,5),(6,5),(6,6)]:h.crate(x,1,z)
 h.crate(2,2,5);h.crate(6,2,6);h.put(4,5,2,'chain[axis=y]');h.put(4,4,2,'lantern[hanging=true]');catalog.append(h.save())
 h=House('watchtower',7,7,'瞭望塔 · 木制岗楼')
 h.box((1,0,1),(5,0,5),'cobblestone');h.box((2,0,0),(4,0,0),'cobblestone')
 for x in [1,5]:
  for z in [1,5]:h.box((x,1,z),(x,8,z),'spruce_log[axis=y]')
 h.box((1,6,1),(5,6,5),'spruce_planks')
 for x in range(1,6):
  for z in [1,5]:h.put(x,7,z,'spruce_fence[east=true,west=true]')
 for z in range(2,5):
  for x in [1,5]:h.put(x,7,z,'spruce_fence[north=true,south=true]')
 h.put(3,6,1,'air');h.put(3,7,1,'air')
 for y in range(1,7):h.put(3,y,2,'ladder[facing=north]');h.put(3,y,3,'spruce_planks')
 for x in range(7):
  for z in range(7):h.put(x,9+min(x,6-x)//2,z,'dark_oak_slab[type=bottom]')
 h.put(3,9,0,'chain[axis=y]');h.put(3,8,0,'lantern[hanging=true]');catalog.append(h.save())
 h=House('aid_station',9,9,'救护屋 · 白墙青檐').shell('white_terracotta','oak','prismarine_brick')
 for x in [2,6]:h.bunk(x,4,'white')
 h.table(4,6);h.put(2,1,6,'crafting_table');h.put(4,5,2,'red_wool');h.put(4,6,2,'white_wool');catalog.append(h.save())
 h=House('checkpoint',9,7,'路口岗亭 · 石拱门')
 h.box((0,0,0),(8,0,6),'cobblestone')
 h.box((0,1,1),(2,3,5),'stone_bricks');h.box((1,1,2),(1,2,4),'air');h.put(1,2,1,'glass');h.put(2,1,3,'air');h.put(2,2,3,'air')
 for x in range(9):h.put(x,5,1,'dark_oak_slab[type=bottom]')
 h.box((8,1,1),(8,4,1),'dark_oak_log[axis=y]');h.box((0,4,1),(8,4,1),'dark_oak_log[axis=x]')
 h.put(4,3,1,'lantern[hanging=true]');h.box((3,0,0),(7,0,6),'gravel');catalog.append(h.save())
 h=House('radar_hut',9,9,'通信站 · 砖房与天线').shell('bricks','dark_oak','stone_brick',3)
 h.box((2,1,5),(6,1,6),'polished_andesite');h.box((2,2,6),(6,2,6),'black_wool');h.put(3,2,6,'lime_wool');h.put(5,2,6,'cyan_wool')
 h.box((6,5,5),(6,10,5),'iron_bars');h.box((4,9,5),(7,9,5),'iron_bars[east=true,west=true]');h.put(6,11,5,'redstone_lamp[lit=true]');catalog.append(h.save())
 h=House('mess_hall',11,13,'炊事房 · 石烟囱长屋').shell('yellow_terracotta','oak','spruce')
 for x in [3,7]:
  for z in [5,7,9]:h.table(x,z);h.put(x-1,1,z,'oak_stairs[facing=east,half=bottom,shape=straight]')
 h.box((7,1,10),(8,3,10),'bricks');h.box((8,4,10),(8,9,10),'bricks');h.put(8,10,10,'brick_wall');h.put(3,1,10,'crafting_table');catalog.append(h.save())
 ART.mkdir(exist_ok=True);(ART/'catalog.json').write_text(json.dumps({'schema':1,'entries':catalog},ensure_ascii=False,indent=2)+'\n')
 print(json.dumps(catalog,ensure_ascii=False,indent=2))
if __name__=='__main__':build()
