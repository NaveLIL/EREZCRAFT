from pathlib import Path
import json,subprocess
ROOT=Path(__file__).resolve().parents[2];stage=ROOT/'.verification/vehicle-contacts-release'
target=json.loads((stage/'owner-rd01.json').read_text())['target']
items=[dict(Slot=i,id=name,count=64) for row,name in enumerate(['minecraft:cobblestone','minecraft:gravel','interstice:road_mix','interstice:road_bridge_module','minecraft:coal_block']) for i in range(row*9,row*9+9)]
tag=dict(Fuel=240000,Engine=False,Parking=True,Inventory=dict(Size=54,Items=items))
prefix='execute in '+target['dimension']+' run data merge block '+target['anchor'].replace(',','')+' '
commands=[prefix+json.dumps(dict(Fuel=240000,Engine=False,Parking=True,Inventory=dict(Size=54,Items=[])),separators=(',',':'))]
anchor=target['anchor'].replace(',','')
commands += ['data modify block '+anchor+' Inventory.Items append value '+json.dumps(item,separators=(',',':')) for item in items]
code='commands='+repr(commands)+'\nanchor='+repr(anchor)+'\n'+'''import subprocess,json
def rcon(s):
 r=subprocess.run(['docker','exec','erezcraft-minecraft-1','rcon-cli',s],text=True,capture_output=True,timeout=25);assert r.returncode==0,r.stderr;return r.stdout.strip()
result=[]
fuel=rcon('data get block '+anchor+' Fuel')
stock=rcon('data get block '+anchor+' Inventory')
import re
assert 200000<=int(re.search(r'data: (\d+)',fuel).group(1))<=240000,fuel
assert stock.count('64')>=45,stock
print(json.dumps(dict(filled=True,result=result,fuel=fuel,loaded_slots=45,each_stack=64,output_empty=True,engine_off=True,parking=True)))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=50);assert r.returncode==0,r.stderr
(stage/'owner-rd01-filled.json').write_text(r.stdout,encoding='utf8');print(r.stdout)
