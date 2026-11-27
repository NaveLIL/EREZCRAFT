"""Seed our existing, owned H01 vehicle adapter for the six-wheel RD-01.

Run once. Existing RD01 files are retained so subsequent corrections are never
overwritten. The accepted H01 source and assets remain untouched.
"""
from pathlib import Path
import re
REPO=Path(__file__).resolve().parents[2]
JAVA=REPO/'src/main/java/pro/erez/interstice'
names=['Data','Assembly','Block','BlueprintItem','Clearance','Controller','Dynamics','Network','SeatedPose','SeatEntity','TerrainContact','Vehicles','WheelBlock','WheelEntity']
for folder,prefixes in [('vehicle',names),('client',['Client','Models']),('mixin',['CameraViewMixin','HumanoidPoseMixin','PassengerLoadMixin','SeatedEyeMixin','WheelContactMixin'])]:
    for suffix in prefixes:
        dest=JAVA/folder/f'Rd01{suffix}.java'
        if dest.exists():continue
        text=(JAVA/folder/f'Hummer{suffix}.java').read_text(encoding='utf-8')
        text=text.replace('Hummer','Rd01').replace('hummer','rd01').replace('H01','RD01').replace('h01','rd01')
        if suffix=='Data':
            text=text.replace('MOUNTS.size()!=4||SEATS.size()!=4','MOUNTS.size()!=6||SEATS.size()!=2')
            text=re.sub(r'List\.of\("DOOR_FL".*?"TAILGATE"\)', 'List.of("DOOR_LEFT","TOOLS","CRANE","SERVICE_LID")',text)
        if suffix=='WheelBlock':text=text.replace('create("slot",0,3)','create("slot",0,5)')
        if suffix=='SeatEntity':
            text=text.replace('index>=4','index>=2').replace('Math.min(3,','Math.min(1,')
            text=text.replace('rider instanceof net.minecraft.world.entity.player.Player p&&!VehicleAccess.require(p,c)','index==0&&rider instanceof net.minecraft.world.entity.player.Player p&&!VehicleAccess.require(p,c)')
            text=text.replace('s.x()<0?-1.55:1.55,s.x()<0?-2:2','-2.45,-3.1').replace('new double[]{1,.75,.5,.25,0,-.25,-.5,-1}','new double[]{1.8,1.4,1,.6,.2,0}')
        if suffix=='WheelEntity':text=text.replace('c==null?.8','c==null?1.15')
        if suffix=='Clearance':text=text.replace('slot<4','slot<6')
        if suffix=='Assembly':
            text=text.replace('expandTowards(0,3,0).inflate(1.7,0,2.8)','expandTowards(0,5.8,0).inflate(3.1,0,6.3)')
            text=text.replace('controller.fuelTicks=24000','controller.fuelTicks=24000')
        if suffix=='Client':text=text.replace('HummerEffects','Rd01Effects').replace('Rd01Effects.tick();','')
        if suffix=='Models':
            text=text.replace('mat.equals("headlamp")||mat.equals("red")||mat.equals("amber")','mat.endsWith("_lamp")||mat.equals("screen")')
            text=text.replace('transparent?36:255','255')
        dest.write_text(text,encoding='utf-8')
print('RD01 source scaffolding retained/created')
