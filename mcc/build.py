"""Build MCC release archives. Pass --jar to package the exact tested artifact."""
from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import argparse,json,hashlib,io,re
root=Path(__file__).resolve().parent
parser=argparse.ArgumentParser()
parser.add_argument('--jar',type=Path,default=root/'build/libs/mcc-1.0.0-dev.jar')
parser.add_argument('--out',type=Path,default=root/'dist')
parser.add_argument('--equipment',type=Path,help='Optional audited equipment workbook for the release')
parser.add_argument('--wonders',type=Path,required=True,help='Verified Structurize pack root containing pack.json and index/W01.tsv … W21.tsv')
parser.add_argument('--mods-dir',type=Path,required=True,help='Directory containing the two Whitekeep 2 city forks from this release')
args=parser.parse_args()
if not __debug__:raise RuntimeError('Release verification requires Python without -O')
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
   meta=ZipInfo(k,date_time=(2026,12,30,0,0,0))
   meta.create_system=3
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
assert len(files)==len(index['files'])==84
lss='mods/lod-server-support-neoforge-0.25.0+1.21.1.jar'
assert files[lss]['env']=={'client':'required','server':'required'}
assert files[lss]['downloads']==['https://cdn.modrinth.com/data/lKiXKLvv/versions/qLW43SHy/'+Path(lss).name.replace('+','%2B')]
for k,v in files.items():
 assert k.startswith(('mods/','shaderpacks/')) and '..' not in k and v['downloads'][0].startswith('https://') and len(v['hashes']['sha512'])==128
over=source('overrides')
if args.wonders:
 bp=args.wonders.resolve(strict=True)
 files_bp=source(bp)
 assert 'index/W01.stages.tsv' in files_bp and sum(k.endswith('.blueprint') for k in files_bp)==3994
 meta=json.loads(files_bp['pack.json'])
 if meta.get('name')!='mcc_wonders':raise ValueError('Wrong structure pack')
 keep={'pack.json'}
 for num in range(1,22):
  code=f'W{num:02}'
  table=f'index/{code}.tsv'
  sig=f'index/{code}.sha256'
  keep.update((table,sig))
  guide=f'index/{code}.rooms.tsv'
  if guide in files_bp:
   keep.add(guide)
   if any(len(row.split('\t'))!=9 for row in files_bp[guide].decode('utf-8').splitlines()):raise ValueError(guide)
  lines=files_bp[table].decode('ascii').splitlines()
  if not 1<=len(lines)<=4096:raise ValueError(table)
  hashed=hashlib.sha256(files_bp[table])
  for row in lines:
   path,x,y,z,amount=row.split('\t')
   if path in keep or not re.fullmatch(code.lower()+r'/y\d{3}_z\d{3}_x\d{3}\.blueprint',path) or not 0<int(amount)<=32768:raise ValueError(row)
   if not files_bp[path].startswith(b'\x1f\x8b'):raise ValueError(path)
   hashed.update(files_bp[path])
   keep.add(path)
  if hashed.hexdigest()!=files_bp[sig].decode('ascii').strip():raise ValueError(sig)
  if 'index/W01.stages.tsv' in files_bp:
   table=f'index/{code}.stages.tsv'
   sig=f'index/{code}.stages.sha256'
   keep.update((table,sig))
   hashed=hashlib.sha256(files_bp[table])
   rank=part=0
   for row in files_bp[table].decode('utf-8').splitlines():
    stage,name,path,x,y,z,amount,sx,sy,sz=row.split('\t')
    if int(stage)==rank+1:rank,part=int(stage),0
    if rank<1 or int(stage)!=rank or not name.strip() or path!=f'{code.lower()}/s{rank:02}_n{part:03}.blueprint':raise ValueError(row)
    if not (0<int(sx)<=208 and 0<int(sz)<=208 and 0<int(sy)<=256 and 0<int(amount)<=int(sx)*int(sy)*int(sz)<=2650000):raise ValueError(row)
    if path in keep or not files_bp[path].startswith(b'\x1f\x8b'):raise ValueError(path)
    hashed.update(files_bp[path])
    keep.add(path)
    part+=1
   if rank!=(5 if num%3==0 else 3) or hashed.hexdigest()!=files_bp[sig].decode('ascii').strip():raise ValueError(sig)
 if set(files_bp)!=keep:raise ValueError('Unexpected files in blueprint pack')
 over.update({'blueprints/mcc_wonders/'+k:v for k,v in files_bp.items()})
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
for name,sha in {
 'colonyautopilot-1.4.1.jar':'a69be5edec5b2db293593eb1004ba2a7ceb92d6e29bd53d7bae17c78bb57a086',
 'mccitybuilder-1.2.1.jar':'1cc6497b48cb714fed5d29955e0d6c65708c1d371459d76c437851d8100df4a9'
}.items():
 k='mods/'+name
 data=(args.mods_dir/name).read_bytes()
 assert k not in files and digest(data)==sha and sha.encode() in server['Setup.java'],k
 over[k]=server[k]=data
for k,data in source('licenses').items():
 server['licenses/'+k]=over['licenses/'+k]=data
manifest=dict((k,(v,url)) for k,v,url in (l.split('\t') for l in server['downloads.tsv'].decode().splitlines()))
server_only={'mods/Chunky-NeoForge-1.4.23.jar','mods/spark-1.10.124-neoforge.jar'}
assert len(manifest)==len(server['downloads.tsv'].decode().splitlines())==66
assert manifest[lss][0]=='17b3c2c27899f5857dab2d34c742f8fdccc3db42f9073e096022b7bc261f5d7e'
assert not server_only.intersection(files)
assert {k for k,v in files.items() if v['env']['server'] in ('required','optional')} | server_only == {k for k in manifest if k.startswith('mods/')}
for k,(hv,url) in manifest.items():
 assert re.fullmatch('[0-9a-f]{64}',hv)
 if k.startswith('mods/') and k not in server_only:assert url==files[k]['downloads'][0]
common={'config/'+key for key in ('ftbultimine-server.snbt','inventoryessentials-common.toml','beyond_y-common.toml','tectonic.json','immersive_portals.json','colonyautopilot-server.toml','colonyautopilot-growthplan.json','create-server.toml','create_power_loader-server.toml','lootr-common.toml','structurify.json','bettercombat/server.json5','combat_roll/server.json5','parcool-server.toml','heavier_weapons.properties')}
common.add('config/lss-server-config.yaml')
assert common<=over.keys()
assert 'config/lss-client-config.yaml' in over
server.update({k:b for k,b in over.items() if k in common or k.startswith(('config/ftbquests/quests/','config/paxi/datapacks/','blueprints/mcc_wonders/'))})
assert 'config/lss-client-config.yaml' not in server
assert sum('/chapters/' in k for k in server)==21 and sum('/weapon_attributes/' in k for k in server)==54
assert json.loads(server['config/structurify.json'])['general']['prevent_structure_overlap']
server[mod]=jar
if args.wonders:server['领地志.md']=over['领地志.md']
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
