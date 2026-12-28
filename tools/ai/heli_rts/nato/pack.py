'''Build only a private TK-017 client, substituting the three affected renderer classes.'''
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile,ZIP_DEFLATED
import hashlib,runpy,shutil,sys

source=Path(sys.argv[1]).resolve()
expected=sys.argv[2].lower()
assert hashlib.sha256(source.read_bytes()).hexdigest()==expected
root=Path('build/heli-suite').resolve()
root.mkdir(parents=True,exist_ok=True)
dest=root/'check-heli-suite.jar'
assert dest.resolve()!=source
pkg='com/yourname/radaraddon/'
files=['campaign/client/HeliMap','client/worldmap/RadioMapChrome','client/worldmap/RadioNatoSymbology']
changed={pkg+name+'.class' for name in files}
added={pkg+'ai/tac/BadgeProbe.class',pkg+'ai/tac/BadgeUi.class','native-check-mode.txt'}
build=runpy.run_path('tools/director/nativecheck/pack.py')['build']
with TemporaryDirectory(dir=root) as t:
    tmp=Path(t)
    for p in [Path('src/main/java')/(pkg+name+'.java') for name in files]+list(Path(__file__).parent.glob('*.java')):
        shutil.copyfile(p,tmp/p.name)
    base=tmp/'empty.jar'
    with ZipFile(base,'w'):pass
    build.__globals__.update(HERE=tmp,PROBE=tmp)
    build(base,'heli-suite')
    with ZipFile(tmp/'check-heli-suite.jar') as patch, ZipFile(source) as original:
        assert set(patch.namelist())==changed|added
        assert changed<=set(original.namelist()) and not added.intersection(original.namelist())
        with ZipFile(dest,'w',ZIP_DEFLATED,compresslevel=3) as out:
            for item in original.infolist():
                if item.filename not in changed:out.writestr(item.filename,original.read(item))
            for name in patch.namelist():out.writestr(name,patch.read(name))
        with ZipFile(dest) as z:
            assert {i.filename for i in original.infolist() if i.CRC!=z.getinfo(i.filename).CRC}==changed
            print('Preserved',len(original.infolist())-len(changed),'replaced',sorted(changed),'added',sorted(added))
print(dest,hashlib.sha256(dest.read_bytes()).hexdigest())
