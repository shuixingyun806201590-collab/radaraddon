"""Validate companion selectors against actual frozen-jar instructions before packaging."""
import re,subprocess
from pathlib import Path

def validate(source,classpath):
    owner=re.search(r'@Mixin\(targets="([^"]+)"',source)[1]
    raw=subprocess.run(['javap','-p','-c','-s','-classpath',classpath,owner],capture_output=True,text=True,check=True).stdout
    lines=raw.splitlines();methods={};current=None
    for i,line in enumerate(lines):
        if '(' in line and line.rstrip().endswith(';') and i+1<len(lines) and 'descriptor:' in lines[i+1]:
            name=line.strip().split('(')[0].split()[-1];desc=lines[i+1].split('descriptor:',1)[1].strip()
            current=name+desc;methods[current]=[]
        elif current and re.search(r'\binvoke\w+\b',line):methods[current].append(line)
    checks=[]
    for line in source.splitlines():
        if '@WrapOperation(' not in line and '@Inject(' not in line:continue
        selector=re.search(r'method="([^"]+)"',line)[1]
        assert '(' in selector and selector in methods,'Missing exact method descriptor: '+owner+'.'+selector
        if '@WrapOperation(' in line:
            target=re.search(r'target="L([^;]+);([^(]+)(\([^"]+)"',line)
            assert target,'Missing invocation descriptor'
            callee,name,desc=target.groups();needle=callee+'.'+name+':'+desc
            # javap omits the owner for calls within the class itself.
            possible=[needle]+([name+':'+desc] if callee==owner.replace('.','/') else [])
            matches=[v for v in methods[selector] if any(re.search(r'// (?:InterfaceMethod|Method) '+re.escape(n)+r'\s*$',v) for n in possible)]
            ordinal=re.search(r'ordinal=(\d+)',line)
            assert len(matches)>(int(ordinal[1]) if ordinal else 0),'No selected invocation in '+selector+': '+needle
            if not ordinal:assert len(matches)==1,'Ambiguous invocation count: '+selector
            checks.append(dict(owner=owner,selector=selector,target=needle,matches=len(matches),ordinal=int(ordinal[1]) if ordinal else None))
        else:
            at=re.search(r'at=@At\("([^"]+)"\)',line)
            assert at,'Missing simple injection point in '+selector
            checks.append(dict(owner=owner,selector=selector,kind=at[1]))
    assert checks,'No selectors checked'
    return checks

if __name__=='__main__':
    import sys,json
    print(json.dumps(validate(Path(sys.argv[1]).read_text(),sys.argv[2]),indent=2))
