"""Stop only a verified owned fixture JVM if Windows is close to memory exhaustion."""
from pathlib import Path
import argparse,ctypes,json,subprocess,time
p=argparse.ArgumentParser();p.add_argument('pid',type=int);p.add_argument('profile');p.add_argument('--terminate',action='store_true');a=p.parse_args()
profile=Path(a.profile).resolve();assert '.verification' in profile.parts and (profile/'.owned-ntm-native').exists()
def process(pid):
    r=subprocess.check_output(['powershell.exe','-NoProfile','-Command',f'Get-CimInstance Win32_Process -Filter "ProcessId={int(pid)}" | Select-Object ProcessId,ParentProcessId,Name,CommandLine | ConvertTo-Json -Compress'],text=True)
    return json.loads(r) if r.strip() else None
owned=process(a.pid);assert owned and owned['Name'] in ['java.exe','javaw.exe']
parent=process(owned['ParentProcessId']);assert parent and parent['Name']=='ntm-native-check.exe'
assert str(profile).replace('\\','/') in parent['CommandLine'].replace('\\','/')
class Mem(ctypes.Structure):
    _fields_=[('length',ctypes.c_ulong),('load',ctypes.c_ulong)]+[(x,ctypes.c_ulonglong) for x in ['total_phys','avail_phys','total_page','avail_page','total_virtual','avail_virtual','extended']]
kernel=ctypes.WinDLL('kernel32',use_last_error=True)
kernel.OpenProcess.restype=ctypes.c_void_p;kernel.OpenProcess.argtypes=[ctypes.c_ulong,ctypes.c_int,ctypes.c_ulong]
kernel.WaitForSingleObject.argtypes=[ctypes.c_void_p,ctypes.c_ulong];kernel.TerminateProcess.argtypes=[ctypes.c_void_p,ctypes.c_uint];kernel.CloseHandle.argtypes=[ctypes.c_void_p]
handle=kernel.OpenProcess(0x100000|0x1|0x1000,False,a.pid);assert handle
minimum={'physical':2**64,'commit':2**64};killed=False
try:
    if a.terminate and kernel.WaitForSingleObject(handle,0)==258:
        assert kernel.TerminateProcess(handle,137);killed=True
    while not killed and kernel.WaitForSingleObject(handle,0)==258:
        m=Mem();m.length=ctypes.sizeof(m);assert kernel.GlobalMemoryStatusEx(ctypes.byref(m))
        minimum['physical']=min(minimum['physical'],m.avail_phys);minimum['commit']=min(minimum['commit'],m.avail_page)
        if m.avail_phys<500*1024**2 or m.avail_page<600*1024**2:
            assert kernel.TerminateProcess(handle,137);killed=True;break
        time.sleep(2)
finally:kernel.CloseHandle(handle)
r={'owned_pid':a.pid,'minimum_available_bytes':minimum if not a.terminate else None,'killed_owned_fixture':killed,'owner_applications_closed':False,'explicit_owned_fixture_stop':a.terminate}
(profile/('owned-explicit-stop.json' if a.terminate else 'owned-memory-guard.json')).write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r))
