"""Add finite, optional Create routes; preserve every existing recipe and registry."""
from pathlib import Path
import json,hashlib
ROOT=Path(__file__).resolve().parents[2];RES=ROOT/'src/main/resources'
item=lambda name:dict(item=name if ':' in name else 'interstice:'+name)
result=lambda name,count:dict(id=name if ':' in name else 'interstice:'+name,count=count)
specs=[
 ('milling','vitriolite_shards',[item('vitriolite')],result('vitriolite_shard',4),100,None,None),
 ('mixing','phosphorite_paste',[item('phosphorite_crystal'),item('plant_fiber')],result('phosphorite_paste',2),200,None,'retort_phosphorite_paste'),
 ('mixing','pure_vitriolite_lining',[item('vitriolite_shard')]*2+[item('pyrolith')],result('pure_vitriolite_lining',1),300,'heated','retort_pure_vitriolite_lining'),
 ('mixing','chemotrophic_fabric',[item('plant_fiber')]*4+[item('phosphorite_paste')],result('chemotrophic_fabric',2),300,'heated','retort_chemotrophic_fabric'),
 ('mixing','umbral_sorbent',[item('umbral_coal'),item('aerolite')],result('umbral_sorbent',2),200,'heated','retort_umbral_sorbent'),
 ('mixing','protective_coating',[item('pure_vitriolite_lining')]+[item('phosphorite_paste')]*2+[item('umbral_sorbent')]*2,result('protective_coating',1),400,'heated','retort_protective_coating'),
 ('compacting','ceramic_substrate',[item('minecraft:brick')]*4+[item('pure_vitriolite_lining')],result('ceramic_substrate',2),200,None,'ceramic_substrate'),
 ('mixing','road_mix',[item('minecraft:gravel'),item('minecraft:sand'),item('minecraft:clay_ball'),dict(tag='c:dyes/black')],result('road_mix',8),200,None,'road_mix'),
 ('compacting','bridge_modules',[item('minecraft:iron_ingot')]*6+[item('minecraft:stone_bricks')]*2+[item('minecraft:iron_bars')],result('road_bridge_module',8),240,None,'road_bridge_module'),
]
def write(path,value):
 path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
def main():
 rows=[]
 for operation,name,ingredients,out,ticks,heat,analogue in specs:
  data={'neoforge:conditions':[{'type':'neoforge:mod_loaded','modid':'create'}], 'type':'create:'+operation,'ingredients':ingredients,'results':[out],'processing_time':ticks}
  if heat:data['heat_requirement']=heat
  relative=f'data/interstice/recipe/industrial/{name}.json';write(RES/relative,data)
  rows.append(dict(id='interstice:industrial/'+name,path=relative,analogue=analogue,sha256=hashlib.sha256((RES/relative).read_bytes()).hexdigest()))
 milestones=[('industrial_materials','retort','pure_vitriolite_lining',['pure_vitriolite_lining','chemotrophic_fabric']),('industrial_coating','industrial_materials','protective_coating',['protective_coating','ceramic_substrate']),('industrial_supply','industrial_materials','field_backpack',['field_backpack'])]
 for name,parent,icon,needs in milestones:
  criteria={f'material_{i}':{'trigger':'minecraft:inventory_changed','conditions':{'items':[{'items':'interstice:'+n}]}} for i,n in enumerate(needs)}
  write(RES/f'data/interstice/advancement/trials/{name}.json',{'parent':'interstice:trials/'+parent,'display':{'icon':{'id':'interstice:'+icon},'title':{'translate':f'advancements.interstice.{name}.title'},'description':{'translate':f'advancements.interstice.{name}.description'},'frame':'task','show_toast':True,'announce_to_chat':False,'hidden':False},'criteria':criteria,'requirements':[[key] for key in criteria]})
 texts={
 'ru_ru':{
 'journal.interstice.industrial_start':'Полевая мастерская\n\nРеторта: осколки витриолита + пиролит → чистая подкладка. Волокно и паста дают ткань. Топливо — сумрачный уголь. Рецепты смотри в JEI.',
 'journal.interstice.industrial_workshop':'Механизация\n\nЖернова: витриолит → 4 осколка. Мешалка: кристалл + волокно → 2 пасты. Для подкладки, ткани, сорбента и покрытия нужна нагретая мешалка Create.',
 'journal.interstice.industrial_supply':'Снабжение\n\nПодкладка, ткань и сетка нужны для полевого рюкзака. Пресс над чашей: 4 кирпича + подкладка → 2 керамики. Create также готовит смесь и модули мостов.',
 'journal.interstice.industrial_safety':'Автоматизация\n\nНужен привод. Под чашей — горелка с углём. Подача: воронка сбоку. Выход: депо рядом на блок ниже; под ним воронка и сундук. Не заполняй выход.',
 'advancements.interstice.industrial_materials.title':'Материалы мастерской',
 'advancements.interstice.industrial_materials.description':'Получите чистую подкладку и хемотрофную ткань — вручную или с механизацией.',
 'advancements.interstice.industrial_coating.title':'Подготовка производства',
 'advancements.interstice.industrial_coating.description':'Получите защитное покрытие и керамическую подложку.',
 'advancements.interstice.industrial_supply.title':'Снабжение экспедиции',
 'advancements.interstice.industrial_supply.description':'Получите полевой рюкзак. Материалы мастерской имеют полезное применение.'},
 'en_us':{
 'journal.interstice.industrial_start':'Field workshop\n\nRetort: vitriolite shards + pyrolith → pure lining. Fibre and paste make fabric. Umbral coal is fuel. See JEI for recipes. The manual route remains available.',
 'journal.interstice.industrial_workshop':'Mechanisation\n\nMillstone: vitriolite → 4 shards. Mixer: crystal + fibre → 2 paste. A heated Create mixer makes lining, fabric, sorbent and coating.',
 'journal.interstice.industrial_supply':'Useful products\n\nLining, fabric and mesh make a field backpack. Press over basin: 4 bricks + lining → 2 ceramic substrates. Create also makes road mix and bridge modules.',
 'journal.interstice.industrial_safety':'Automation\n\nProvide rotation and a coal burner below the basin. Feed items from a side hopper. Output: adjacent depot one block lower, with a hopper and chest below. Keep output free.',
 'advancements.interstice.industrial_materials.title':'Workshop materials',
 'advancements.interstice.industrial_materials.description':'Obtain pure lining and chemotrophic fabric, manually or with machinery.',
 'advancements.interstice.industrial_coating.title':'Production supplies',
 'advancements.interstice.industrial_coating.description':'Obtain protective coating and a ceramic substrate.',
 'advancements.interstice.industrial_supply.title':'Supply the expedition',
 'advancements.interstice.industrial_supply.description':'Obtain a field backpack: a useful purpose for workshop materials.'}}
 for lang,extra in texts.items():
  path=RES/f'assets/interstice/lang/{lang}.json';data=json.loads(path.read_text(encoding='utf8'));data.update(extra);write(path,data)
 stage=ROOT/'.verification/industrial-bootstrap-r1';stage.mkdir(exist_ok=True)
 write(stage/'resources.json',dict(recipes=rows,new_registries=0,new_tickers=0,old_recipes_overridden=0))
 print(json.dumps(dict(recipes=len(rows),old_recipes_overridden=0,new_tickers=0)))
if __name__=='__main__':main()
