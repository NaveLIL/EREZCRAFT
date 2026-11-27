"""Known owner-provided Tailscale host; strict pre-existing SSH host trust."""
import subprocess

SSH=['ssh.exe','-T','-i','C:/Users/Dimon/.ssh/erez_home_bots_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_home_portal_vps','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8','root@100.75.176.124']
def remote(code,timeout=55):
 r=subprocess.run([*SSH,'python3','-'],input=code,encoding='utf8',capture_output=True,timeout=timeout)
 if r.returncode:raise RuntimeError(r.stderr[-2200:])
 return r.stdout
