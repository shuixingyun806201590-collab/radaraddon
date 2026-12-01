"""Create a new 13/68, 2560x1600 bench without modifying prior frozen runs."""
from pathlib import Path
import os,subprocess,zipfile,hashlib
P=Path(__file__).resolve().parent;B=P.parent;OLD=B/'chunk-r1-1201'
run=(OLD/'run.py').read_text()
marker="    radius_config=game/'config/radaraddon-vsahead.toml'"
assert marker in run
run=run.replace(marker,"    dh=game/'config/DistantHorizons.toml'\n    text=dh.read_text(encoding='utf8')\n    text,count=re.subn(r'(?m)^(\\s*lodChunkRenderDistanceRadius\\s*=)\\s*\\d+\\s*$',r'\\g<1> 68',text)\n    assert count==1\n    dh.write_text(text,encoding='utf8')\n"+marker)
run=run.replace("'viewDistance':13,'distant':256","'viewDistance':13,'distant':68").replace('Classpath, 13/256','Classpath, 13/68')
(P/'run.py').write_text(run,encoding='utf8')
(P/'launch.py').write_text((OLD/'launch.py').read_text(),encoding='utf8')
analyze=(OLD/'analyze.py').read_text().replace("'view13far256':settings['viewDistance']==13 and settings['distant']==256","'view13far68':settings['viewDistance']==13 and settings['distant']==68").replace("'resolution1600x900':settings['renderWidth']==1600 and settings['renderHeight']==900","'resolution2560x1600':settings['renderWidth']==2560 and settings['renderHeight']==1600")
(P/'analyze.py').write_text(analyze,encoding='utf8')
source=(B/'render-gpu-1201/RenderWitness.java').read_text()
source=source.replace('static Field draws, applies, culled;','static Field draws, applies, culled, width, height, cloudWidth, cloudHeight;\n    static int actualWidth,actualHeight,historyWidth,historyHeight,changedSize;')
source=source.replace('ready=true;', '''long handle=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();
            org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(handle,org.lwjgl.glfw.GLFW.GLFW_DECORATED,org.lwjgl.glfw.GLFW.GLFW_FALSE);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(handle,2560,1600);
            org.lwjgl.glfw.GLFW.glfwSetWindowPos(handle,0,0);
            var cloud=Class.forName("com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer");
            width=cloud.getDeclaredField("width");width.setAccessible(true);
            height=cloud.getDeclaredField("height");height.setAccessible(true);
            cloudWidth=cloud.getDeclaredField("halfWidth");cloudWidth.setAccessible(true);
            cloudHeight=cloud.getDeclaredField("halfHeight");cloudHeight.setAccessible(true);
            ready=true;''')
source=source.replace('frames++;sumDraws', '''int w=width.getInt(null),h=height.getInt(null);
        if(frames==0){actualWidth=w;actualHeight=h;historyWidth=cloudWidth.getInt(null);historyHeight=cloudHeight.getInt(null);}
        else if(w!=actualWidth||h!=actualHeight)changedSize++;
        frames++;sumDraws''')
source=source.replace('"frames="+frames+', '"actualWidth="+actualWidth+"\\nactualHeight="+actualHeight+"\\nhistoryWidth="+historyWidth+"\\nhistoryHeight="+historyHeight+"\\nchangedSize="+changedSize+"\\nframes="+frames+')
(P/'RenderWitness.java').write_text(source)
context={'__file__':str(OLD/'build.py')}
exec((OLD/'build.py').read_text().split('cls=p/')[0],context)
base=B/'render-gpu-1201/render-probe.jar';cp=[base,*context['cp']]
classes=P/'probe-classes';classes.mkdir(exist_ok=True)
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),str(P/'RenderWitness.java')],check=True)
with zipfile.ZipFile(base) as src,zipfile.ZipFile(P/'render-probe.jar','w',compression=zipfile.ZIP_DEFLATED) as out:
 for item in src.infolist():
  if not (classes/item.filename).is_file():out.writestr(item,src.read(item.filename))
 for f in classes.rglob('*.class'):out.write(f,f.relative_to(classes).as_posix())
print('Prepared',hashlib.sha256((P/'render-probe.jar').read_bytes()).hexdigest())
