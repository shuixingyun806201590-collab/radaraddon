"""User-authorized cleanup only after END, saved world, and exited Render/Server threads."""
import threading,time,json,subprocess,re
from pathlib import Path
import background_flight as bg
def start(child,run,java):
 def worker():
  try:
   while bg.wait(child.handle,0)==258:
    receipt=run/'session.txt'
    if not receipt.exists() or not receipt.read_text().startswith('result=END') or time.time()-receipt.stat().st_mtime<75:time.sleep(5);continue
    if not all((run/x).exists() and (run/x).stat().st_size>1024 for x in ['whole-frame.jfr','whole-frame.csv','ticks.csv']):return
    check=subprocess.run([str(Path(java).with_name('jcmd.exe')),str(child.pid),'Thread.print'],capture_output=True,text=True,timeout=15,encoding='utf8',errors='replace')
    (run/'exit-threads.txt').write_text(check.stdout,encoding='utf8')
    if check.returncode or re.search(r'^"(?:Render thread|Server thread)"',check.stdout,re.M) or not re.search(r'^"DestroyJavaVM"',check.stdout,re.M):time.sleep(15);continue
    assert re.fullmatch(r'[0-9]+-[0-9]+-(?:candidate|base)-[0-9a-f]+',run.name)
    cmd=f"$p=Get-CimInstance Win32_Process -Filter 'ProcessId={child.pid}'; if($null -eq $p -or $p.CommandLine -notlike '*{run.name}*'){{exit 2}}; Stop-Process -Id {child.pid} -ErrorAction Stop"
    rc=subprocess.run(['powershell.exe','-NoProfile','-Command',cmd],capture_output=True,creationflags=subprocess.CREATE_NO_WINDOW).returncode
    (run/'cleanup-receipt.json').write_text(json.dumps(dict(pid=child.pid,terminated=rc==0,cleanupExit=rc,reason='Explicit user permission; END and saved data, exited Render/Server threads, DestroyJavaVM only waits for mod background threads',time=time.time()),indent=2),encoding='utf8');return
  except Exception as e:(run/'cleanup-error.txt').write_text(repr(e),encoding='utf8')
 t=threading.Thread(target=worker,name='saved-test-residue-cleanup',daemon=True);t.start();return t
