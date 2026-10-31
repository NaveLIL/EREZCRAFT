"""Deploy the owned loopback-only shared radio service without restarting Minecraft."""
from pathlib import Path
import sys,json,subprocess,base64,hashlib
root=Path(__file__).resolve().parents[2];sys.path.insert(0,str(root/'tools/vehicle-audio'));from relay import remote,TRANSPORT
stage=root/'.verification/direct-radio-r1';info=json.loads((stage/'hub.json').read_text('utf8'));revision=info.get('revision',1);assert revision in [1,2]
for name,key in [('erez-radio-hub-r'+str(revision)+'.jar','jar'),('voicechat.jar','svc'),('jlayer.jar','jlayer')]:
 subprocess.run(['scp','-q',*TRANSPORT,info[key],'root@193.148.59.26:/tmp/erez-radio-'+name],check=True,timeout=30)
unit='''[Unit]
Description=EREZCRAFT shared live radio
After=network-online.target
Wants=network-online.target
[Service]
DynamicUser=yes
WorkingDirectory=/opt/erezcraft-radio/r1
ExecStart=/usr/bin/java -Xms32m -Xmx96m -XX:+UseZGC -cp /opt/erezcraft-radio/r1/erez-radio-hub-r1.jar:/opt/erezcraft-radio/r1/voicechat.jar:/opt/erezcraft-radio/r1/jlayer.jar pro.erez.interstice.vehicle.RadioHub
Restart=on-failure
RestartSec=3
PrivateTmp=yes
ProtectSystem=strict
ProtectHome=yes
NoNewPrivileges=yes
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
MemoryMax=192M
CPUQuota=50%
TasksMax=64
[Install]
WantedBy=multi-user.target
'''
routes='''location ^~ /radio/live/ {
    limit_except GET { deny all; }
    limit_conn erez_live_radio_total 24;
    proxy_pass http://127.0.0.1:8766;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_pass_request_body off;
    proxy_buffering off;
    proxy_cache off;
    proxy_max_temp_file_size 0;
    proxy_connect_timeout 3s;
    proxy_read_timeout 15s;
    send_timeout 10s;
    gzip off;
    add_header Cache-Control "no-store" always;
    add_header X-Content-Type-Options nosniff always;
}
'''
old_unit=unit
if revision==2:unit=unit.replace('/r1','/r2').replace('hub-r1.jar','hub-r2.jar')
code=r'''from pathlib import Path
import subprocess,json,hashlib,shutil,os
root=Path('/opt/erezcraft-radio');root.mkdir(exist_ok=True);dest=root/('r'+str(REVISION));dest.mkdir(exist_ok=True)
assert not root.is_symlink() and not dest.is_symlink();assert shutil.disk_usage(root).free>2*1024**3+6*1024**2
for name,key in [('erez-radio-hub-r'+str(REVISION)+'.jar','sha256'),('voicechat.jar','svc_sha256'),('jlayer.jar','jlayer_sha256')]:
 p=Path('/tmp/erez-radio-'+name);assert hashlib.sha256(p.read_bytes()).hexdigest()==INFO[key]
 target=dest/name
 if target.exists():assert target.read_bytes()==p.read_bytes(),'Immutable service changed'
 else:
  previous=root/'r1'/name
  if REVISION==2 and previous.exists() and hashlib.sha256(previous.read_bytes()).hexdigest()==INFO[key]:os.link(previous,target)
  else:shutil.copyfile(p,target)
  target.chmod(0o644)
 assert p.parent==Path('/tmp');p.unlink()
u=Path('/etc/systemd/system/erezcraft-radio.service');assert not u.exists() or u.read_text() in {UNIT,OLD_UNIT}
changed=not u.exists() or u.read_text()!=UNIT
u.write_text(UNIT);subprocess.run(['systemctl','daemon-reload'],check=True);subprocess.run(['systemctl','enable','--now','erezcraft-radio'],check=True,capture_output=True)
if changed:subprocess.run(['systemctl','restart','erezcraft-radio'],check=True)
site=Path('/etc/nginx/sites-available/erezcraft-files.conf');old=site.read_text();include='    include /etc/nginx/snippets/erezcraft-radio-live.conf;\n';anchor='    root /var/www/erezcraft/public;';assert old.count(anchor)==1
zone=Path('/etc/nginx/conf.d/erezcraft-radio-live.conf');route=Path('/etc/nginx/snippets/erezcraft-radio-live.conf')
previous={p:p.read_bytes() if p.exists() else None for p in [site,zone,route]}
try:
 zone.write_text('limit_conn_zone $server_name zone=erez_live_radio_total:64k;\n');route.write_text(ROUTES);site.write_text(old if include in old else old.replace(anchor,include+anchor))
 c=subprocess.run(['nginx','-t'],capture_output=True,text=True);assert c.returncode==0,c.stderr;subprocess.run(['systemctl','reload','nginx'],check=True)
except BaseException:
 for p,b in previous.items():
  if b is None:p.unlink(missing_ok=True)
  else:p.write_bytes(b)
 raise
print(json.dumps(dict(service_active=subprocess.check_output(['systemctl','is-active','erezcraft-radio'],text=True).strip(),loopback_port=8766,max_heap_mb=96,memory_limit_mb=192,source_limit=2,listener_limit=20,minecraft_restarted=False)))
'''.replace('INFO',repr(info)).replace('REVISION',repr(revision)).replace('OLD_UNIT',repr(old_unit)).replace('UNIT',repr(unit)).replace('ROUTES',repr(routes))
proof=json.loads(remote(code));(stage/'deployed.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print(json.dumps(proof))
