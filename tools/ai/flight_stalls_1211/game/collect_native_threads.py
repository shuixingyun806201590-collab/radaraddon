"""Read-only Windows native thread CPU counters; no JVM attach, stack walk or suspension."""
import argparse, csv, ctypes, json, os, time
from ctypes import wintypes as W
from pathlib import Path

class FILETIME(ctypes.Structure):
    _fields_=[('low',W.DWORD),('high',W.DWORD)]
    def value(self):return (self.high<<32)|self.low

class THREADENTRY32(ctypes.Structure):
    _fields_=[('size',W.DWORD),('usage',W.DWORD),('tid',W.DWORD),('pid',W.DWORD),
              ('basePriority',W.LONG),('deltaPriority',W.LONG),('flags',W.DWORD)]

class WindowsThreads:
    def __init__(self,pid):
        self.pid=pid;self.k=ctypes.WinDLL('kernel32',use_last_error=True)
        signatures={
            'OpenProcess':([W.DWORD,W.BOOL,W.DWORD],W.HANDLE),
            'OpenThread':([W.DWORD,W.BOOL,W.DWORD],W.HANDLE),
            'CloseHandle':([W.HANDLE],W.BOOL),
            'CreateToolhelp32Snapshot':([W.DWORD,W.DWORD],W.HANDLE),
            'Thread32First':([W.HANDLE,ctypes.POINTER(THREADENTRY32)],W.BOOL),
            'Thread32Next':([W.HANDLE,ctypes.POINTER(THREADENTRY32)],W.BOOL),
            'GetThreadTimes':([W.HANDLE,*([ctypes.POINTER(FILETIME)]*4)],W.BOOL),
            'GetProcessTimes':([W.HANDLE,*([ctypes.POINTER(FILETIME)]*4)],W.BOOL),
            'GetThreadDescription':([W.HANDLE,ctypes.POINTER(ctypes.c_wchar_p)],ctypes.c_long),
            'LocalFree':([W.HLOCAL],W.HLOCAL),
            'WaitForSingleObject':([W.HANDLE,W.DWORD],W.DWORD)}
        for name,(args,result) in signatures.items():
            fn=getattr(self.k,name);fn.argtypes=args;fn.restype=result
        self.process=self.k.OpenProcess(0x1000|0x100000,False,pid)
        if not self.process:raise ctypes.WinError(ctypes.get_last_error())
    def close(self):
        if self.process:self.k.CloseHandle(self.process);self.process=None
    def alive(self):
        code=self.k.WaitForSingleObject(self.process,0)
        if code not in (0,258):raise ctypes.WinError(ctypes.get_last_error())
        return code==258
    def times(self,handle,process=False):
        created,exited,kernel,user=(FILETIME() for _ in range(4))
        fn=self.k.GetProcessTimes if process else self.k.GetThreadTimes
        if not fn(handle,*map(ctypes.byref,(created,exited,kernel,user))):
            raise ctypes.WinError(ctypes.get_last_error())
        return created.value(),(kernel.value()+user.value())*100,kernel.value()*100,user.value()*100
    def ids(self):
        handle=self.k.CreateToolhelp32Snapshot(4,0)
        if handle==ctypes.c_void_p(-1).value:raise ctypes.WinError(ctypes.get_last_error())
        try:
            entry=THREADENTRY32();entry.size=ctypes.sizeof(entry);ids=[]
            ok=self.k.Thread32First(handle,ctypes.byref(entry))
            while ok:
                if entry.pid==self.pid:ids.append(entry.tid)
                entry.size=ctypes.sizeof(entry);ok=self.k.Thread32Next(handle,ctypes.byref(entry))
            error=ctypes.get_last_error()
            if error!=18:raise ctypes.WinError(error)
            return ids
        finally:self.k.CloseHandle(handle)
    def thread(self,tid):
        handle=self.k.OpenThread(0x0800,False,tid)
        if not handle:raise ctypes.WinError(ctypes.get_last_error())
        try:
            created,cpu,kernel,user=self.times(handle)
            description=ctypes.c_wchar_p();hr=self.k.GetThreadDescription(handle,ctypes.byref(description))
            try:name=(description.value or '') if hr>=0 else ''
            finally:
                if description:self.k.LocalFree(ctypes.cast(description,W.HLOCAL))
            return dict(tid=tid,created100ns=created,name=name,nameStatus=hr,cpuNs=cpu,kernelNs=kernel,userNs=user)
        finally:self.k.CloseHandle(handle)
    def sample(self):
        utc_start=time.time_ns();start=time.perf_counter_ns();own_start=time.process_time_ns()
        process_created,process_cpu,_,_=self.times(self.process,True)
        rows=[];failures=[];before_ids=time.perf_counter_ns();ids=self.ids();after_ids=time.perf_counter_ns()
        for tid in ids:
            try:rows.append(self.thread(tid))
            except OSError as e:failures.append(dict(tid=tid,error=e.winerror))
        return dict(utcStartNs=utc_start,utcEndNs=time.time_ns(),perfStartNs=start,perfEndNs=time.perf_counter_ns(),
                    processCreated100ns=process_created,processCpuNs=process_cpu,
                    collectorCpuNs=time.process_time_ns()-own_start,enumerationNs=after_ids-before_ids,enumerated=len(ids),failed=len(failures),
                    unnamed=sum(not r['name'] for r in rows),nameFailed=sum(r['nameStatus']<0 for r in rows),
                    failures=failures,threads=rows)

def collect(pid,out,seconds=None):
    out=Path(out);out.mkdir(parents=True,exist_ok=True)
    for name in ('native-system.csv','native-threads.csv','native-health.json'):
        if (out/name).exists():raise FileExistsError(out/name)
    reader=WindowsThreads(pid);samples=rows=failed=unnamed=name_failed=cpu=wall=0;maximum=0;error=None;reason='target_exited'
    started=time.monotonic();overall_cpu=time.process_time_ns()
    try:
        # Exclusive creation prevents accidental evidence overwrite.
        with (out/'native-system.csv').open('x',newline='',encoding='utf-8') as sf,(out/'native-threads.csv').open('x',newline='',encoding='utf-8') as tf:
            sw=csv.DictWriter(sf,fieldnames=['sample','utcStartNs','utcEndNs','perfStartNs','perfEndNs','processCreated100ns','processCpuNs','collectorCpuNs','enumerationNs','enumerated','failed','unnamed','nameFailed'])
            tw=csv.DictWriter(tf,fieldnames=['sample','tid','created100ns','name','nameStatus','cpuNs','kernelNs','userNs'])
            sw.writeheader();tw.writeheader()
            while reader.alive():
                if seconds is not None and time.monotonic()-started>=seconds:reason='duration_limit';break
                s=reader.sample()
                if not reader.alive():break  # Do not publish a snapshot spanning target exit / possible PID reuse.
                duration=s['perfEndNs']-s['perfStartNs'];maximum=max(maximum,duration);wall+=duration;cpu+=s['collectorCpuNs']
                sw.writerow(dict(sample=samples,**{k:s[k] for k in sw.fieldnames if k!='sample'}))
                for r in s['threads']:tw.writerow(dict(sample=samples,**r))
                samples+=1;rows+=len(s['threads']);failed+=s['failed'];unnamed+=s['unnamed'];name_failed+=s['nameFailed'];sf.flush();tf.flush()
                # At most one snapshot a second; avoid catch-up loops after a slow query.
                time.sleep(max(.05,1-(time.perf_counter_ns()-s['perfStartNs'])/1e9))
    except BaseException as e:
        error=repr(e);raise
    finally:
        reader.close()
        health=dict(pid=pid,samples=samples,rows=rows,threadReadFailures=failed,unnamedRows=unnamed,nameFailures=name_failed,
                    sampleWallNs=wall,sampleMaxWallNs=maximum,sampleCpuNs=cpu,collectorTotalCpuNs=time.process_time_ns()-overall_cpu,
                    elapsedS=time.monotonic()-started,reason=reason if error is None else 'error',error=error,
                    limitations='One-second snapshots of surviving native threads. Identity includes creation time. Short-lived/new/exited/unreadable threads and non-atomic sampling leave residual CPU. Names are observed Windows thread descriptions, not JVM Java thread IDs.')
        with (out/'native-health.json').open('x',encoding='utf-8') as stream:json.dump(health,stream,indent=2)
    return health

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--pid',type=int,required=True);parser.add_argument('--out',type=Path,required=True);parser.add_argument('--seconds',type=float)
    args=parser.parse_args();print(json.dumps(collect(args.pid,args.out,args.seconds),indent=2))
