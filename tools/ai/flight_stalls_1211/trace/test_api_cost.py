"""Use the exact Java executable/hash recorded by the completed v2 flight."""
from pathlib import Path
import hashlib,json,subprocess,sys
ROOT=Path(__file__).resolve().parents[4]
RUN=Path('D:/CodexBuilds/flight-stalls-1211/runs/20261211-123401-candidate-33ca0')
def main():
    meta=json.loads((RUN/'settings.json').read_text(encoding='utf-8'));java=Path(meta['javaExe'])
    assert hashlib.sha256(java.read_bytes()).hexdigest()==meta['javaSha256']
    assert (RUN/'process-exit.json').exists()
    print('EXACT_JAVA',java,'SHA256',meta['javaSha256'],flush=True)
    out=ROOT/'build/trace-api-cost';out.mkdir(exist_ok=True)
    subprocess.run([str(java),'-Dfile.encoding=UTF-8','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-d',str(out),str(Path(__file__).with_name('TraceApiCost.java'))],check=True)
    subprocess.run([str(java),'-Dfile.encoding=UTF-8','-Xmx128m','-cp',str(out),'TraceApiCost',*sys.argv[1:]],check=True)
if __name__=='__main__':main()
