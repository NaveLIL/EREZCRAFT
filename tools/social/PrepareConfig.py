"""Generate managed settings from the exact addons' own default configs; never edit a live profile."""
from pathlib import Path
import hashlib,json,re,tomllib
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';G=S/'generated-config/config';out=R/'integrations/social/config';out.mkdir(parents=True,exist_ok=True)
changes=[]
def patch(name,values):
 text=(G/name).read_text(encoding='utf8');section='';lines=[];seen=set()
 for line in text.splitlines():
  heading=re.match(r'\s*\[([^\]]+)\]',line)
  if heading:section=heading.group(1)
  match=re.match(r'(\s*)([A-Za-z0-9_]+)(\s*=\s*)(.*)',line)
  if match:
   key=section+'.'+match.group(2)
   if key in values:
    assert key not in seen;seen.add(key);value=values[key];encoded=json.dumps(value,ensure_ascii=False)
    changes.append({'file':name,'key':key,'before':match.group(4),'after':value});line=match.group(1)+match.group(2)+match.group(3)+encoded
  lines.append(line)
 assert seen==set(values),(name,set(values)-seen)
 result='\n'.join(lines)+'\n';tomllib.loads(result);(out/name).write_text(result,encoding='utf8')
patch('lightmanscurrency-common.txt',{
 'crafting.coin_mint.canCraftCoinMint':False,'crafting.coin_mint.canMint':False,'crafting.coin_mint.canMelt':False,
 **{'crafting.coin_mint.mint.'+coin:False for coin in ['copper','iron','gold','emerald','diamond','netherite']},
 'events.lootReplacements':False,'villagers.piglinsBarterCoins':False,'villagers.addCustomWanderingTrades':False,
 'villagers.addBanker':False,'villagers.addCashier':False,'loot.entities.enabled':False,'loot.chests.enabled':False,'structures.villageHouses':False,
})
patch('lightmanscurrency-server.txt',{'bank_accounts.interest':0.0,'bank_accounts.forceInterest':False})
patch('openpartiesandclaims-server.toml',{
 'serverConfig.defaultLanguage':'en_us','serverConfig.primaryPartySystem':'default','serverConfig.permissionSystem':'permission_api',
 'serverConfig.claims.maxPlayerClaimForceloads':0,'serverConfig.claims.forceloadBonusPerPartyMember':0,'serverConfig.claims.forceloadBonusForPartyOwner':0,
 'serverConfig.claims.maxPlayerClaimForceloadsPermission':'',
})
patch('couplesmod-common.toml',{})
coins=json.loads((G/'lightmanscurrency/MasterCoinList.json').read_text(encoding='utf8'))
main=next(x for x in coins['Chains'] if x['chain']=='main');before=json.loads(json.dumps(main));main.update(name={'translate':'erez_social.money.name'},displayType='lightmanscurrency:number',displayFormat={'translate':'erez_social.money.format'},displayFormatWordy={'translate':'erez_social.money.format'})
assert main['CoreChain']==before['CoreChain'],'No denomination rates may change'
(out/'lightmanscurrency').mkdir(exist_ok=True);(out/'lightmanscurrency/MasterCoinList.json').write_text(json.dumps(coins,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
# The bridge stays disabled until runtime, identity and transport acceptance are complete.
(out/'erez-social.json').write_text(json.dumps({'economyBridge':False,'chatBridge':False,'packVersion':'unpublished'},indent=2)+'\n',encoding='utf8')
for lang in ['ru_ru','en_us']:
 p=R/'integrations/social/src/main/resources/assets/erez_social/lang'/(lang+'.json');d=json.loads(p.read_text(encoding='utf8'));d.update({'erez_social.money.name':'Шекель' if lang=='ru_ru' else 'Israeli shekel','erez_social.money.format':'%s ₪'});p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
 p=R/'integrations/social/src/main/resources/assets/lightmanscurrency/lang'/(lang+'.json');p.parent.mkdir(parents=True,exist_ok=True)
 labels={};n=1
 for coin in ['copper','iron','gold','emerald','diamond','netherite']:
  labels['item.lightmanscurrency.coin_'+coin]=('Монета ' if lang=='ru_ru' else 'Coin ')+str(n)+' ₪';n*=10
 p.write_text(json.dumps(labels,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
proof={'prepared':True,'runtime_verified':False,'production_changed':False,'changes':changes,'files':{p.relative_to(out).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in out.rglob('*') if p.is_file()}}
(S/'managed-config.json').write_text(json.dumps(proof,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps({'prepared':True,'changes':len(changes),'files':len(proof['files']),'production_changed':False}))
