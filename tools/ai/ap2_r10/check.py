from pathlib import Path
import re,subprocess,tempfile,hashlib
root=Path(__file__).resolve().parents[3]
src=root/'src/main/java/com/yourname/radaraddon/mixin/MixinDensityAddScratch.java'
s=src.read_text();s=re.sub(r'^import (?:net\.minecraft|org\.spongepowered).*;\n','',s,flags=re.M)
s=re.sub(r'@Mixin\([^\n]+\)\n','',s)
s=re.sub(r'    @Inject\(.*?(?=    private void)', '',s,flags=re.S)
s=s.replace('@Shadow','').replace('@Final','').replace('@Unique','')
java=Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp);(p/'MixinDensityAddScratch.java').write_text(s);(p/'ScratchCheck.java').write_bytes(Path(__file__).with_name('ScratchCheck.java').read_bytes())
 subprocess.run([str(java/'javac.exe'),'-d',tmp,str(p/'MixinDensityAddScratch.java'),str(p/'ScratchCheck.java')],check=True)
 subprocess.run([str(java/'java.exe'),'-Dradar.perf.ap2Reuse=true','-cp',tmp,'com.yourname.radaraddon.mixin.ScratchCheck'],check=True)
print('actual mixin algorithm SHA256',hashlib.sha256(src.read_bytes()).hexdigest(),'; annotation binding requires real-game validation')
