"""Read only Minecraft guild/channel routing; no messages, roles or balances changed."""
from pathlib import Path
import json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
js="""(async()=>{const {PrismaClient}=require('@prisma/client');const db=new PrismaClient();try{const cfg=await db.minecraftConfig.findUnique({where:{guildId:process.env.MINECRAFT_GUILD_ID}});const get=async path=>{const r=await fetch('https://discord.com/api/v10/'+path,{headers:{Authorization:'Bot '+process.env.DISCORD_TOKEN},signal:AbortSignal.timeout(7000)});return {status:r.status,data:await r.json()};};const guilds=await get('users/@me/guilds'),channels=await get('guilds/'+cfg.guildId+'/channels'),me=await get('users/@me');const rows={configuredGuild:cfg.guildId,statusChannel:cfg.statusChannelId,chatChannel:cfg.chatChannelId,botId:me.data.id,guilds:guilds.status===200?guilds.data.map(g=>({id:g.id,name:g.name})):guilds.status,channelsStatus:channels.status};if(channels.status===200)rows.channels=channels.data.filter(c=>c.id===cfg.chatChannelId||c.id===cfg.statusChannelId||/minecraft|сервер|майн|чат|erez/i.test(c.name)).map(c=>({id:c.id,name:c.name,type:c.type,parent:c.parent_id,overwrites:c.permission_overwrites}));for(const [label,id] of [['chat',cfg.chatChannelId],['status',cfg.statusChannelId]]){const c=await get('channels/'+id);rows[label]={status:c.status,name:c.data.name,guild:c.data.guild_id,code:c.data.code};}console.log('EREZ_DIAGNOSTIC='+JSON.stringify(rows));}finally{await db.$disconnect();}})().catch(e=>{console.error(e.message);process.exit(1)});"""
text=remote('js='+repr(js)+'\n'+'''import subprocess,json
p=subprocess.run(['docker','exec','bublik-bot','node','-e',js],text=True,capture_output=True,timeout=35)
line=next((l for l in p.stdout.splitlines() if l.startswith('EREZ_DIAGNOSTIC=')),None);assert p.returncode==0 and line,(p.stdout+p.stderr)[-1000:]
print(line.split('=',1)[1])
''',timeout=50)
result=json.loads(text);(S/'discord-routing.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(result,ensure_ascii=True))
