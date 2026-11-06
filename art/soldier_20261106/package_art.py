"""Package source, editable art, runtime resource candidates and real previews."""
from pathlib import Path
import hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[2]
ASSET=ROOT/'docs/ai/assets/soldier_20261106'
TARGET=ROOT.parent/'soldier-deliverables/illager_soldier_20261106.zip'
TARGET.parent.mkdir(parents=True,exist_ok=True)
files=[p for p in ASSET.rglob('*') if p.is_file() and p.name!='checksums.json' and '__pycache__' not in p.parts]
files += [p for p in Path(__file__).parent.rglob('*') if p.is_file() and '__pycache__' not in p.parts]
files += [ROOT/'docs/ai/tasks/2026-11-06-soldier-art.md']
checksums={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(files)}
(ASSET/'checksums.json').write_text(json.dumps(checksums,ensure_ascii=False,indent=2)+'\n')
files.append(ASSET/'checksums.json')
with zipfile.ZipFile(TARGET,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
 for p in files:z.write(p,p.relative_to(ROOT))
 z.writestr('先看这里.txt','灾厄村民士兵 R4：AK-47、PKM、SVD 持枪动作与维尔巴发射筒、独立导弹、肩扛士兵。\n\n维尔巴实模：docs/ai/assets/soldier_20261106/verba.png\n肩扛姿态：同目录 verba_shoulder.png\n三枪/士兵：同目录 weapons.png、lineup.png\n全部动作视频：同目录 animations.mp4；维尔巴单独视频 verba_animations.mp4\n可旋转查看：python docs/ai/assets/soldier_20261106/start_preview.py\n可编辑工程：同目录 *.bbmodel；GLB 已带材质和动画。\n接入说明：同目录 README_CN.md、rig_contract.json、game_resources/。\n本包是美术和接入资源，尚未注册游戏实体或战斗逻辑。\n')
with zipfile.ZipFile(TARGET) as z:
 assert z.testzip() is None
 for name,sha in checksums.items():assert hashlib.sha256(z.read(name)).hexdigest()==sha
print(f'{TARGET}\n{TARGET.stat().st_size} bytes; {len(files)} files; all archived SHA256 verified')
