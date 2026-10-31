"""Install only two fixed, bounded live radio routes; no audio is cached or saved."""
from pathlib import Path
import argparse,hashlib,json,subprocess

ROOT=Path(__file__).resolve().parents[2]
STAGE=ROOT/'.verification/radio-continuity-r1'
TRANSPORT=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8']

def remote(code):
 r=subprocess.run(['ssh','-T',*TRANSPORT,'root@193.148.59.26','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=45)
 assert r.returncode==0,r.stderr[-2000:]
 return r.stdout

def install():
 zones='limit_conn_zone $server_name zone=erez_radio_total:64k;\nlimit_conn_zone $proxy_protocol_addr zone=erez_radio_peer:64k;\n'
 routes='# EREZCRAFT fixed live radio relay. Two shared server sources, never a URL proxy.\n'
 for name,source in [('galgalatz','glglz_mp3'),('galei-tzahal','glz_mp3')]:
  routes+='''location = /radio/NAME.mp3 {
    limit_except GET { deny all; }
    limit_conn erez_radio_total 8;
    limit_conn erez_radio_peer 4;
    resolver 127.0.0.53 valid=300s ipv6=off;
    resolver_timeout 3s;
    set $erez_radio_upstream glzwizzlv.bynetcdn.com;
    proxy_pass https://$erez_radio_upstream/SOURCE;
    proxy_http_version 1.1;
    proxy_pass_request_headers off;
    proxy_pass_request_body off;
    proxy_set_header Host glzwizzlv.bynetcdn.com;
    proxy_set_header Connection "";
    proxy_set_header User-Agent "EREZCRAFT/1.0";
    proxy_set_header Accept audio/mpeg;
    proxy_ssl_server_name on;
    proxy_ssl_name glzwizzlv.bynetcdn.com;
    proxy_ssl_verify on;
    proxy_ssl_trusted_certificate /etc/ssl/certs/ca-certificates.crt;
    proxy_connect_timeout 5s;
    proxy_read_timeout 20s;
    proxy_send_timeout 10s;
    proxy_buffering off;
    proxy_cache off;
    proxy_max_temp_file_size 0;
    proxy_redirect off;
    gzip off;
    add_header Cache-Control "no-store" always;
    add_header X-Content-Type-Options nosniff always;
}
'''.replace('NAME',name).replace('SOURCE',source)
 code=r'''from pathlib import Path
import subprocess,json,hashlib
site=Path('/etc/nginx/sites-available/erezcraft-files.conf')
assert 'nameserver 127.0.0.53' in Path('/etc/resolv.conf').read_text()
assert Path('/etc/nginx/sites-enabled/erezcraft-files.conf').resolve()==site
zone=Path('/etc/nginx/conf.d/erezcraft-radio-limits.conf');route=Path('/etc/nginx/snippets/erezcraft-radio.conf')
old=site.read_text();anchor='    root /var/www/erezcraft/public;'
assert old.count(anchor)==1
include='    include /etc/nginx/snippets/erezcraft-radio.conf;\n'
new=old if include in old else old.replace(anchor,include+anchor)
previous={p:p.read_bytes() if p.exists() else None for p in [site,zone,route]}
try:
 zone.write_text(ZONES);route.write_text(ROUTES);site.write_text(new)
 check=subprocess.run(['nginx','-t'],capture_output=True,text=True)
 assert check.returncode==0,check.stderr
 subprocess.run(['systemctl','reload','nginx'],check=True)
except BaseException:
 for p,b in previous.items():
  if b is None:p.unlink(missing_ok=True)
  else:p.write_bytes(b)
 raise
print(json.dumps(dict(passed=True,nginx_reloaded=True,existing_site_sha256=hashlib.sha256(old.encode()).hexdigest(),site_sha256=hashlib.sha256(new.encode()).hexdigest(),relay_sha256=hashlib.sha256(ROUTES.encode()).hexdigest(),fixed_routes=2,upstream_tls_verified=True,dns_refresh_seconds=300,audio_recorded=False,cache=False,connection_limit=8,game_server_changed=False)))
'''.replace('ZONES',repr(zones)).replace('ROUTES',repr(routes))
 STAGE.mkdir(exist_ok=True)
 proof=json.loads(remote(code));(STAGE/'relay.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print(json.dumps(proof))

if __name__=='__main__':install()
