"""Build MCC release archives. Pass --jar to package the exact tested artifact."""
from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import argparse,json,hashlib,io,re
root=Path(__file__).resolve().parent
parser=argparse.ArgumentParser()
parser.add_argument('--jar',type=Path,default=root/'build/libs/mcc-1.0.0-dev.jar')
parser.add_argument('--out',type=Path,default=root/'dist')
parser.add_argument('--equipment',type=Path,help='Optional audited equipment workbook for the release')
args=parser.parse_args()
def digest(b):return hashlib.sha256(b).hexdigest()
def source(name):
 base=root/name
 output={}
 for p in sorted(base.rglob('*')):
  if not p.is_file():continue
  key=p.relative_to(base).as_posix()
  if p.is_symlink() or p.resolve()!=p or set(key.split('/'))&{'mods','saves','logs','backups','libraries','crash-reports','downloads','.git'}:raise ValueError(key)
  if p.name in ('eula.txt','server.properties','servers.dat','usercache.json','optionsof.txt') or p.suffix in {'.jar','.class','.key','.log','.mca','.sqlite','.dat','.exe','.pem'}:raise ValueError(key)
  data=p.read_bytes()
  if re.search(rb'github_pat_|ghp_[\w]{20}|[A-Za-z]:[\\/]+(?:Users|mod)[\\/]|Bearer [\w-]{12}',data):raise ValueError(key)
  output[key]=data
 return output
def archive(d):
 buf=io.BytesIO()
 with ZipFile(buf,'w') as z:
  for k,b in sorted(d.items()):
   assert '..' not in k.split('/') and not k.startswith('/') and '\\' not in k
   meta=ZipInfo(k,date_time=(2026,12,29,0,0,0))
   meta.external_attr=(0o100755 if k.endswith('.sh') else 0o100644)<<16
   z.writestr(meta,b,compress_type=ZIP_DEFLATED,compresslevel=6)
 with ZipFile(buf) as z:assert z.testzip() is None and sorted(z.namelist())==sorted(d)
 return buf.getvalue()
h=(root/'modrinth.index.json').read_bytes()
index=json.loads(h)
assert re.fullmatch(r'[0-9][0-9A-Za-z.-]+',index['versionId'])
prefix='MCC-'+index['versionId']
assert index['dependencies']=={'minecraft':'1.21.1','neoforge':'21.1.262'}
files={x['path']:x for x in index['files']}
assert len(files)==len(index['files'])==65
for k,v in files.items():
 assert k.startswith(('mods/','shaderpacks/')) and '..' not in k and v['downloads'][0].startswith('https://') and len(v['hashes']['sha512'])==128
over=source('overrides')
over['resourcepacks/HarborZh.zip']=archive(source('zh'))
jar=args.jar.read_bytes()
with ZipFile(io.BytesIO(jar)) as z:
 assert z.testzip() is None and 'mcc/live/Expedition.class' in z.namelist() and 'mcc/live/Gear.class' in z.namelist() and 'mcc/live/Reselection.class' in z.namelist()
 assert not any('FeelPractice' in f or 'MeleeProbe' in f for f in z.namelist())
 for p in (root/'src/main/resources').rglob('*'):
  if p.is_file():assert z.read(p.relative_to(root/'src/main/resources').as_posix())==p.read_bytes(),p
mod='mods/mcc-1.0.0-dev.jar'
over[mod]=jar
server=source('server')
manifest=dict((k,(v,url)) for k,v,url in (l.split('\t') for l in server['downloads.tsv'].decode().splitlines()))
server_only={'mods/Chunky-NeoForge-1.4.23.jar'}
assert len(manifest)==len(server['downloads.tsv'].decode().splitlines())==56
assert not server_only.intersection(files)
assert {k for k,v in files.items() if v['env']['server'] in ('required','optional')} | server_only == {k for k in manifest if k.startswith('mods/')}
for k,(hv,url) in manifest.items():
 assert re.fullmatch('[0-9a-f]{64}',hv)
 if k.startswith('mods/') and k not in server_only:assert url==files[k]['downloads'][0]
common={'config/'+key for key in ('beyond_y-common.toml','tectonic.json','immersive_portals.json','colonyautopilot-server.toml','colonyautopilot-growthplan.json','create-server.toml','create_power_loader-server.toml','lootr-common.toml','structurify.json','bettercombat/server.json5','combat_roll/server.json5','parcool-server.toml','heavier_weapons.properties')}
assert common<=over.keys()
server.update({k:b for k,b in over.items() if k in common or k.startswith(('config/ftbquests/quests/','config/paxi/datapacks/'))})
assert sum('/chapters/' in k for k in server)==21 and sum('/weapon_attributes/' in k for k in server)==54
assert json.loads(server['config/structurify.json'])['general']['prevent_structure_overlap']
server[mod]=jar
server['mcc.sha256']=(digest(jar)+'\n').encode()
client=archive({'modrinth.index.json':h,**{'overrides/'+k:v for k,v in over.items()}})
products={prefix+'-Client-PCL.zip':client,prefix+'-Client.mrpack':client,prefix+'-Server.zip':archive(server)}
if args.equipment:
 with ZipFile(args.equipment) as z:
  assert z.testzip() is None and 'xl/workbook.xml' in z.namelist()
 products[prefix+'-Equipment.xlsx']=args.equipment.read_bytes()
checks=''
args.out.mkdir(parents=True,exist_ok=True)
for k,b in products.items():
 (args.out/k).write_bytes(b)
 checks+=digest(b)+'  '+k+'\n'
(args.out/'SHA256SUMS.txt').write_text(checks,'utf8')
print(checks)
