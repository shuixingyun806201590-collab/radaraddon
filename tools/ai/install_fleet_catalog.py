"""Promote six reviewed missile models and modular mine rail art; preserve registered legacy IDs."""
from pathlib import Path
import json, re, shutil
import install_naval_assets as naval
ROOT=Path(__file__).resolve().parents[2]
MODELS={
 'ld10':('arm_set/ld10','ModelLd10','ld10'),
 'kh58':('arm_set/kh58','ModelKh58','kh58'),
 'kh31p':('arm_set/kh31p','ModelKh31p','kh31p'),
 'aim54':('aam_mine_set/aim54c','ModelAim54c','aim54c'),
 'aim260':('aam_mine_set/aim260a','ModelAim260a','aim260a'),
 'r37m':('aam_mine_set/r37m','ModelR37m','r37m'),
 'mine_rail_rear':('aam_mine_set/mine_rail_rear','ModelMineRailRear','mine_rail_rear'),
 'mine_rail_extension':('aam_mine_set/mine_rail_extension','ModelMineRailExtension','mine_rail_extension'),
 'mine_rail_release':('aam_mine_set/mine_rail_release','ModelMineRailRelease','mine_rail_release'),
 'mine_cart':('aam_mine_set/mine_cart_loaded','ModelMineCartLoaded','mine_cart_loaded'),
}
NAMES={
 'rgm84_harpoon':'中型反舰导弹','spike_nlos':'轻型光学制导飞弹','p800_oniks':'重型反舰导弹',
 'p15_termit':'重型反舰飞弹','rim162_essm':'中型舰空导弹','sm6_standard':'重型舰空导弹',
 'kh38mt':'KH38MT','ld10':'轻型反辐射导弹','kh58':'重型反辐射导弹','kh31p':'重型高速反辐射导弹',
 'aim54c':'重型远距离空空导弹','aim260a':'中型远距离空空导弹','r37m':'重型远距离空空导弹2型',
 'ww2_contact_mine':'触发式水雷','mk62_quickstrike':'空投水雷'}
EN=['Medium Anti-Ship Missile','Light Optical-Guided Missile','Heavy Anti-Ship Missile','Heavy Anti-Ship Rocket',
 'Medium Ship-to-Air Missile','Heavy Ship-to-Air Missile','KH38MT','Light Anti-Radiation Missile',
 'Heavy Anti-Radiation Missile','Heavy High-Speed Anti-Radiation Missile','Heavy Long-Range Air-to-Air Missile',
 'Medium Long-Range Air-to-Air Missile','Heavy Long-Range Air-to-Air Missile Type 2','Contact Mine','Air-Dropped Mine']
def write(path,data):
 path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
def main():
 naval.SETS=MODELS;naval.install()
 res=ROOT/'src/main/resources/assets/radaraddon';data=ROOT/'src/main/resources/data/radaraddon'
 p=ROOT/'src/main/java/com/yourname/radaraddon/fleet/client/FleetVisual.java';s=p.read_text(encoding='utf8')
 for visual,(_,cls,_) in MODELS.items():
  if not re.search(r'\b'+visual.upper()+r'\(',s):
   s=s.replace('public enum FleetVisual {','public enum FleetVisual {\n '+f'{visual.upper()}({cls}.LAYER_LOCATION,{cls}::createBodyLayer,{cls}::new),')
 p.write_text(s,encoding='utf8')
 for visual,(_,cls,stem) in list(MODELS.items())[:6]:
  for name in [stem,stem+'_rack']:write(res/'models/item'/f'{name}.json',json.loads((res/'models/item/kh38mt.json').read_text()))
  write(res/'blockstates'/f'{stem}_rack.json',{'variants':{'':{'model':f'radaraddon:block/{stem}_rack'}}})
  write(res/'models/block'/f'{stem}_rack.json',json.loads((res/'models/block/kh38mt_rack.json').read_text()))
  loot=(data/'loot_tables/blocks/kh38mt_rack.json').read_text().replace('kh38mt',stem)
  (data/'loot_tables/blocks'/f'{stem}_rack.json').write_text(loot)
  heavy=stem in ('kh58','kh31p','aim54c','r37m')
  ingredients=[{'item':'minecraft:iron_ingot'}]*(4 if heavy else 2)+[{'item':'minecraft:redstone'},{'item':'minecraft:gunpowder'},{'item':'minecraft:quartz'}]
  write(data/'recipes'/f'{stem}.json',{'type':'minecraft:crafting_shapeless','ingredients':ingredients,'result':{'item':'radaraddon:'+stem}})
 entity={'rgm84_harpoon':'rgm84_cruisemissile','spike_nlos':'spike_tvguided','p800_oniks':'p800_cruisemissile','p15_termit':'p15_cruisemissile',
  'rim162_essm':'rim162_missile','sm6_standard':'sm6_missile','ww2_contact_mine':'ww2_contact_mine_entity','mk62_quickstrike':'mk62_mine_entity'}
 for lang in ['zh_cn','en_us']:
  p=res/'lang'/f'{lang}.json';d=json.loads(p.read_text(encoding='utf8'));names=NAMES if lang=='zh_cn' else dict(zip(NAMES,EN))
  for stem,name in names.items():
   d['item.radaraddon.'+stem]=name;d['entity.radaraddon.'+entity.get(stem,stem+'_missile')]=name
  racks={'rgm84_rack':'rgm84_harpoon','kh38mt_rack':'kh38mt','mk62_rack':'mk62_quickstrike'}
  racks.update({v[2]+'_rack':v[2] for v in list(MODELS.values())[:6]})
  for rack,stem in racks.items():d['block.radaraddon.'+rack]=('通用挂架（'+names[stem]+'）') if lang=='zh_cn' else 'Universal Rack ('+names[stem]+')'
  if lang=='zh_cn':
   d.update({'block.radaraddon.spike_nlos_box':'轻型光学飞弹发射箱','block.radaraddon.spike_nlos_twin':'轻型光学飞弹双联架',
    'block.radaraddon.p800_canister':'重型反舰导弹发射筒','block.radaraddon.p800_twin_launcher':'重型反舰导弹双联发射器',
    'block.radaraddon.p15_rack':'重型反舰飞弹轨架','block.radaraddon.p15_launcher':'重型反舰飞弹箱式发射器',
    'block.radaraddon.mk41_essm_cell':'中型舰空导弹单元','block.radaraddon.mk41_essm_vls':'中型舰空导弹八单元垂发',
    'block.radaraddon.mk41_sm6_cell':'重型舰空导弹单元','block.radaraddon.mk41_sm6_vls':'重型舰空导弹八单元垂发','block.radaraddon.sm6_canister':'重型舰空导弹发射筒',
    'fleet.radaraddon.arm_help':'普通挂架装填；追踪正在工作的雷达辐射源，普通目标锁定只提供寻源优先方向。',
    'fleet.radaraddon.aam_help':'普通挂架装填；远距离雷达制导，适合拦截空中目标。',
    'fleet.radaraddon.rail_help':'同向拼接尾端—延长段—投放端；每段可装一雷，红石上升沿投放一雷，空手查看状态。',
    'fleet.radaraddon.rail_status':'载雷 %s；状态：%s',
    'block.radaraddon.mine_rail_rear':'水雷投放轨道尾端','block.radaraddon.mine_rail_extension':'水雷投放轨道延长段','block.radaraddon.mine_rail_release':'水雷投放端'})
  else:
   d.update({'fleet.radaraddon.arm_help':'Load a universal rack. Homes on active radar emissions; a normal track only prioritizes an emitter search.',
    'fleet.radaraddon.aam_help':'Universal rack; long-range radar guidance for airborne targets.',
    'fleet.radaraddon.rail_help':'Join rear, extensions and release in arrow direction. One mine per segment; rising redstone deploys one mine.',
    'fleet.radaraddon.rail_status':'Mines %s; status: %s',
    'block.radaraddon.mine_rail_rear':'Mine Rail Rear','block.radaraddon.mine_rail_extension':'Mine Rail Extension','block.radaraddon.mine_rail_release':'Mine Rail Release'})
  write(p,d)
 print('Catalog names and six universal rack resource paths installed.')
if __name__=='__main__':main()
