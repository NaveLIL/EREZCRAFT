"""Read-only Windows private-commit samples for one verified owned game process."""
from pathlib import Path
import argparse,ctypes,json,subprocess,time
p=argparse.ArgumentParser();p.add_argument('pid',type=int);p.add_argument('profile');a=p.parse_args()
profile=Path(a.profile).resolve();assert '.verification' in profile.parts and (profile/'.owned-ntm-native').is_file()
def process(pid):
    out=subprocess.check_output(['powershell.exe','-NoProfile','-Command',f'Get-CimInstance Win32_Process -Filter "ProcessId={int(pid)}" | Select-Object Name,ParentProcessId,CommandLine | ConvertTo-Json -Compress'],text=True)
    return json.loads(out) if out.strip() else None
owned=process(a.pid);assert owned and owned['Name'] in ['java.exe','javaw.exe']
parent=process(owned['ParentProcessId']);assert parent and parent['Name']=='ntm-native-check.exe' and str(profile).replace('\\','/') in parent['CommandLine'].replace('\\','/')
class ProcessMemory(ctypes.Structure):
    _fields_=[('cb',ctypes.c_ulong),('faults',ctypes.c_ulong)]+[(x,ctypes.c_size_t) for x in ['peak_working','working','peak_paged','paged','peak_nonpaged','nonpaged','pagefile','peak_pagefile','private']]
class Memory(ctypes.Structure):
    _fields_=[('length',ctypes.c_ulong),('load',ctypes.c_ulong)]+[(x,ctypes.c_ulonglong) for x in ['total_phys','avail_phys','total_page','avail_page','total_virtual','avail_virtual','extended']]
k=ctypes.WinDLL('kernel32',use_last_error=True);k.OpenProcess.restype=ctypes.c_void_p;k.OpenProcess.argtypes=[ctypes.c_ulong,ctypes.c_int,ctypes.c_ulong]
k.WaitForSingleObject.argtypes=[ctypes.c_void_p,ctypes.c_ulong];k.K32GetProcessMemoryInfo.argtypes=[ctypes.c_void_p,ctypes.POINTER(ProcessMemory),ctypes.c_ulong];k.CloseHandle.argtypes=[ctypes.c_void_p]
handle=k.OpenProcess(0x100000|0x1000,False,a.pid);assert handle
rows=[];at=time.monotonic();maximum=0;path=profile/'private-memory-samples.json'
try:
    while k.WaitForSingleObject(handle,0)==258:
        pm=ProcessMemory();pm.cb=ctypes.sizeof(pm);assert k.K32GetProcessMemoryInfo(handle,ctypes.byref(pm),pm.cb)
        m=Memory();m.length=ctypes.sizeof(m);assert k.GlobalMemoryStatusEx(ctypes.byref(m))
        try:d=json.loads((profile/'ntm-native-validation.json').read_text());stage=d.get('samples',[{}])[-1].get('stage','')
        except (OSError,ValueError,IndexError):stage=''
        maximum=max(maximum,pm.private);rows.append({'elapsed_seconds':time.monotonic()-at,'last_completed_stage':stage,'private_commit':pm.private,'working_set':pm.working,'available_commit':m.avail_page,'available_physical':m.avail_phys})
        path.write_text(json.dumps({'owned_pid':a.pid,'read_only':True,'peak_owned_private_commit':maximum,'samples':rows},indent=2)+'\n');time.sleep(2)
finally:k.CloseHandle(handle)
print(json.dumps({'samples':len(rows),'peak_owned_private_commit':maximum,'read_only':True}))
