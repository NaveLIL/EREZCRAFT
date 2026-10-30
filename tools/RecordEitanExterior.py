"""Record completed R9 native runs; failed drafts never count as acceptance."""
from pathlib import Path
import argparse,datetime,hashlib,json,shutil,subprocess
ROOT=Path(__file__).resolve().parents[1];MODEL=Path('D:/repos/Blender/creations/31_eitan_apc')
p=argparse.ArgumentParser();p.add_argument('--run-root',required=True,type=Path);p.add_argument('--chassis-root',required=True,type=Path);a=p.parse_args();profile=a.run_root.resolve()/'studioEitanWorkstation'
assert profile.parent.parent==ROOT/'.verification' and (profile/'eitan-workstation-automated-profile').is_file() and not (profile/'eitan-owner-profile').exists()
load=lambda p:json.loads(p.read_text(encoding='utf-8-sig'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
vehicle=load(MODEL/'exports/minecraft/eitan_vehicle.json');assert vehicle['revision']=='E01-R9'
paint=load(ROOT/'docs/verification/EITAN_R9_PAINT.json');assert paint['passed'] and paint['geometry_sha256']==vehicle['geometry_sha256'] and paint['runtime_sha256']==sha(MODEL/'exports/minecraft/eitan_vehicle.json')
runs={mode:load(profile/f'eitan-workstation-{mode}.json') for mode in ['create','shader']}
for mode,r in runs.items():
 assert r['passed'] and r['process_exit_code']==0 and not r['owner_profile_used'] and not r['source_changed_during_run']
 assert r['geometry_sha256']==vehicle['geometry_sha256'] and r['dh_loaded'] and r['offroad_loaded']
 assert r['all_three_screens_within_default_fov'] and r['player_fov']==70
 assert r['three_native_monitor_clicks'] and r['native_engine_lights_parking_buttons']
 assert r['complementary_enabled']==(mode=='shader') and r['saved_real_passenger']
 for name,digest in r['runtime_source_sha256'].items():assert sha(ROOT/name)==digest,name
numerical=load(ROOT/'docs/verification/EITAN_R9_NUMERICAL.json');assert numerical['passed'] and numerical['checks']==4323
for name,digest in numerical['source_sha256'].items():assert sha(ROOT/name)==digest,name
assert runs['create']['runtime_source_sha256']==runs['shader']['runtime_source_sha256']
c=runs['create'];assert c['r9_exterior_mechanisms_and_terrain_passed'] and c['ramp_and_four_lids_open'] and c['independent_ramp_door_open'] and c['r9_boarded_by_walking'] and c['r9_driver_mounted_by_native_click']
assert len(c['r9_physical_hubs'])==8 and c['r9_obstacle_distance_m']>29 and c['r9_obstacle_max_tilt_rad']<.7
assert runs['shader']['cold_body_and_passenger_restored'] and c['body_uuid']==runs['shader']['body_uuid']
chassis_profile=a.chassis_root.resolve()/'studioEitanDrive'
assert chassis_profile.parent.parent==ROOT/'.verification' and (chassis_profile/'eitan-automated-profile').is_file() and not (chassis_profile/'eitan-owner-profile').exists()
chassis=load(chassis_profile/'eitan-drive-chassis.json')
assert chassis['passed'] and chassis['process_exit_code']==0 and not chassis['source_changed_during_run'] and not chassis['owner_profile_used']
assert chassis['geometry_sha256']==vehicle['geometry_sha256'] and chassis['dh_loaded'] and chassis['offroad_loaded']
assert chassis['turn_degrees']>8 and chassis['reverse_distance_m']>2 and chassis['simultaneous_passenger_actors']==12 and chassis['physical_hubs_checked']==8
for name,digest in chassis['runtime_source_sha256'].items():assert sha(ROOT/name)==digest,name
checks={name:load(MODEL/f'reports/{name}.json') for name in ['MODEL_CHECK','ROOF_FIT','HATCH_SEAL','EXTERIOR_R9','FOOTWELL','COCKPIT_R8']}
assert all(r['passed'] and r['geometry_sha256']==vehicle['geometry_sha256'] and r['assembly_sha256']==vehicle['assembly_sha256'] for r in checks.values())
baseline='a5f47c0'
old=json.loads(subprocess.run(['git','show',baseline+':art/sources/erez-studio/31_eitan_apc/exports/minecraft/eitan_vehicle.json'],cwd=ROOT,capture_output=True,check=True).stdout)
old_ids={tuple(c['pos']):c['id'] for c in old['cells']};new_ids={tuple(c['pos']):c['id'] for c in vehicle['cells']}
slots=lambda d:[{k:m[k] for k in ['slot','bone','pos','axle','side']} for m in d['mounts']]
comparison=dict(baseline_commit=baseline,baseline_revision=old['revision'],baseline_triangles=old['render_triangles_all_models'],triangles=vehicle['render_triangles_all_models'],triangle_change_percent=100*(vehicle['render_triangles_all_models']/old['render_triangles_all_models']-1),old_cell_ids_preserved=all(new_ids.get(pos)==ident for pos,ident in old_ids.items()),wheel_storage_slots_preserved=slots(old)==slots(vehicle),seat_metadata_unchanged=old['seats']==vehicle['seats'],added_cells=len(new_ids)-len(old_ids),cells=len(new_ids),bones=len(vehicle['bones']))
assert comparison['old_cell_ids_preserved'] and comparison['wheel_storage_slots_preserved'] and comparison['seat_metadata_unchanged']
out=ROOT/'docs/verification/eitan-r9';out.mkdir(parents=True,exist_ok=True);images={}
for path in sorted((profile/'screenshots').glob('workstation-*.png')):
 if 'failure' in path.name:continue
 mode='shader' if path.name.startswith('workstation-shader-') else 'create'
 assert path.stat().st_mtime>=datetime.datetime.fromisoformat(runs[mode]['started_utc'].replace('Z','+00:00')).timestamp()
 shutil.copyfile(path,out/path.name);images[path.name]=sha(path)
for mode in runs:
 for filename in [f'workstation-{mode}-sensor.png',f'eitan-workstation-{mode}.json']:
  path=profile/filename;shutil.copyfile(path,out/filename)
  if path.suffix=='.png':images[path.name]=sha(path)
shutil.copyfile(chassis_profile/'eitan-drive-chassis.json',out/'eitan-drive-chassis.json')
for path in (chassis_profile/'screenshots').glob('eitan-drive-chassis-*.png'):
 if 'failure' not in path.name:shutil.copyfile(path,out/path.name);images[path.name]=sha(path)
for name in checks:shutil.copyfile(MODEL/f'reports/{name}.json',out/f'{name}.json')
report=dict(passed=True,date='2026-10-30',source=dict(revision=vehicle['revision'],geometry_sha256=vehicle['geometry_sha256'],assembly_sha256=vehicle['assembly_sha256'],runtime_sha256=sha(MODEL/'exports/minecraft/eitan_vehicle.json')),production_updated=False,chassis={k:chassis[k] for k in ['forward_distance_m','turn_degrees','reverse_distance_m','physical_hubs_checked','simultaneous_passenger_actors','max_tilt_rad','peak_speed_m_s']},comparison=comparison,numerical_contracts=4323,paint_asset_report='docs/verification/EITAN_R9_PAINT.json',dimensions_m_xyz=checks['MODEL_CHECK']['dimensions_m_xyz'],native={mode:{k:v for k,v in r.items() if k not in ['loaded_mod_ids','runtime_source_sha256','native_projected_corners']} for mode,r in runs.items()},images_sha256=images,limits=['Local isolated candidate with one real player/vehicle and DH; no new real-server multiplayer capacity claim.','Existing R7/R8 vehicles need a separate migration check for four additional cells before production delivery.','Camera A/B uses a 60 FPS cap and a bounded scene; triangle reduction alone does not prove a frame-time improvement.','Finite visibility rays and sampled panel intersections are not continuous mechanical certification.','User GLB is a local visual reference only; none of its meshes are shipped.','Pre-paint draft07 had one missing cold camera marker. The final candidate repeats create/cold with actual client block/ray diagnostics; all three markers are present. No camera production code was changed for that draft failure.'])
(ROOT/'docs/verification/EITAN_EXTERIOR_R9.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
manifest_path=ROOT/'src/main/resources/assets/interstice/provenance/eitan_vehicle.json';m=load(manifest_path);assert m['geometry_sha256']==vehicle['geometry_sha256'];m.update(native_drive_accepted=True,native_acceptance_report='docs/verification/EITAN_EXTERIOR_R9.json',native_acceptance_scope='R9 local full pack with DH: mechanisms, walking boarding, physical hubs, 0.5/1m stepped course, cameras/buttons, cold Complementary; production migration not tested');manifest_path.write_text(json.dumps(m,indent=2)+'\n',encoding='utf-8')
print('EITAN_EXTERIOR_R9_RECORD_PASS',len(images),'images')

# Portable gallery links retain the untouched original Minecraft PNG files.
chosen=[('workstation-create-r9-side.png','Боковой вид: единый контур арок'),('workstation-create-r9-closed-rear.png','Закрытая корма без горбов'),('workstation-create-r9-open-ramp-hatches.png','Аппарель и четыре крышки открыты'),('workstation-create-r9-independent-door.png','Отдельная дверь внутри аппарели'),('workstation-create-footwell.png','Закрытый пол кабины'),('workstation-shader-driver.png','Рабочие камеры с Complementary'),('workstation-shader-exterior-night-lights.png','Освещение ночью без ночного зрения')]
gallery=['# Эйтан R9 — настоящие кадры Minecraft','', 'Оригинальные PNG из двух полных клиентов с DH, 1920×1080. Без дорисовки, интерфейса и эффекта ночного зрения. Это отдельная тестовая сцена; серверная миграция прежних машин ещё не проходила.','']
for name,title in chosen:
 assert (out/name).is_file(),name
 gallery.extend(['## '+title,'','[Полный размер]('+name+')','','!['+title+']('+name+')',''])
(out/'README.md').write_text('\n'.join(gallery),encoding='utf-8')
md=['# Эйтан E01-R9','', 'Локальная игровая ревизия корпуса и взаимодействия. Модель немного больше R8; двенадцать мест, рабочая кабина и механизмы сохранены. Продакшен не обновлялся.','', 'Убран двойной контур арок и выступающие старые щитки. Верх кормы ровный; аппарель совпадает с задней осью, за ней идут подрезанные снизу продолжения бортов. Пол и подкрылки замыкаются внутри наклонного носа. Вдоль арок добавлен внутренний отгиб, а тёмные стенки закрывают просматривавшуюся облицовку салона. Фары и боковая решётка адаптированы по референсам. Выбор кресла учитывает подушку, спинку, подголовник и 1/16 блока округления коллизии.','', f"Габарит без гибких антенн: {report['dimensions_m_xyz'][1]:.3f} × {report['dimensions_m_xyz'][0]:.3f} × {report['dimensions_m_xyz'][2]:.3f} м. {comparison['triangles']:,} треугольников вместо {comparison['baseline_triangles']:,} у R8 ({comparison['triangle_change_percent']:.1f}%). 128 ячеек сборки, 36 движущихся костей. Это игровые значения, не заводской чертёж.",'','[Полный протокол](verification/EITAN_EXTERIOR_R9.json), [численные проверки](verification/EITAN_R9_NUMERICAL.json), [оригинальные кадры](verification/eitan-r9/README.md).','','Снаружи — оригинальный пятнистый песочно-оливковый камуфляж 512×512 с общей координатной сеткой; внутри — однотонные материалы 16×16. Прежний повторяющийся клетчатый steel pattern больше не используется. Текстура общая для всех машин и не добавляет видеопроходов. Это авторская окраска, не копия War Thunder и не утверждение об официальной схеме ЦАХАЛ. [Ресурсы и хеши](verification/EITAN_R9_PAINT.json), [происхождение и промпт](../src/main/resources/assets/interstice/provenance/eitan-paint-generation-r9.json).','','Проверено: все три монитора и физические кнопки; отсутствие просвета у ног; восемь физических креплений; открывание/закрывание аппарели, отдельной двери и четырёх крышек; настоящий пеший подъём и посадка кликом; ступени 0,5/1 м и торможение; холодное восстановление той же машины с настоящим пассажиром, Complementary и DH.','',f"Пеший подъём: {c['r9_boarding_ticks']} тиков. Ходовой участок: {c['r9_obstacle_distance_m']:.2f} м за {c['r9_obstacle_ticks']} тиков, максимальный наклон {c['r9_obstacle_max_tilt_rad']*180/3.141592653589793:.1f}°. Это подготовленная сцена, не Survival и не серверная нагрузка.",'','| Режим | Медиана камеры OFF → ON, мс | p95 OFF → ON, мс | CPU видеопрохода, мс |','|---|---:|---:|---:|']
for mode,r in runs.items():
 b=r['camera_off_on_off'];md.append(f"| {mode} | {b['off_median_ms']:.2f} → {b['on_median_ms']:.2f} | {b['off_p95_ms']:.2f} → {b['on_p95_ms']:.2f} | {b['capture_cpu_mean_ms']:.2f} |")
md.extend(['',f"Отдельный ходовой процесс с DH: поворот {chassis['turn_degrees']:.1f}°, задний ход {chassis['reverse_distance_m']:.2f} м, одновременно заняты все 12 мест (один игрок и 11 тестовых акторов). Складное кресло с пассажиром не складывается. Это не 12 сетевых игроков.",'','Замер ограничен 60 FPS и этой сценой. Геометрия стала легче; гарантированный прирост FPS на всех ПК не заявляется. Дополнительных tick-обработчиков или видеопроходов не добавлено.','','Перед доставкой на сервер нужна отдельная миграционная проверка четырёх новых секций ранее созданных машин. Нагрузка нескольких машин/игроков и неподготовленная местность в Survival не закрыты этой проверкой.','','Основная геометрия — наша параметрическая сборка. Пользовательский GLB остался локальным референсом и не включён в мод. [Первичный источник с фотографией серийной кормы](https://mod.gov.il/en/press-releases/press-room/delivery-of-first-eitan-armored-personnel-carriers-apc-to-the-israel-defense-forces-nahal-infantry-brigade).'])
(ROOT/'docs/EITAN_EXTERIOR_R9.md').write_text('\n'.join(md)+'\n',encoding='utf-8')
