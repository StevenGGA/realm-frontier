"""Build both formats from this branch with Python 3.11+. No game installation required."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import json, hashlib, io, re
root=Path(__file__).resolve().parent
out=root/'dist'
out.mkdir(exist_ok=True)
def read(base):
    d={}
    for p in sorted((root/base).rglob('*')):
        assert not p.is_symlink(),p
        if not p.is_file(): continue
        k=p.relative_to(root/base).as_posix()
        assert not any(x in p.relative_to(root/base).parts for x in ['saves','mods','logs','crash-reports','.git','.gradle'])
        assert p.suffix.lower() not in {'.jar','.class','.log','.sqlite','.dat','.mca','.exe','.key','.pem'}
        b=p.read_bytes()
        assert not any(s in b for s in [b'Bearer ',b':\\\\Users\\',b':\\Users\\',b'ghp_',b'github_pat_',b'eula=true\nserver-ip=']),k
        d[k]=b
    return d
def archive(data):
    buf=io.BytesIO()
    with ZipFile(buf,'w') as z:
        for n,b in sorted(data.items()):
            assert '..' not in n.split('/') and not n.startswith('/') and '\\' not in n
            z.writestr(ZipInfo(n,(2026,12,27,0,0,0)),b,compress_type=ZIP_DEFLATED,compresslevel=6)
    with ZipFile(buf) as z:
        assert z.testzip() is None and len(z.namelist())==len(data)
    return buf.getvalue()
header=(root/'modrinth.index.json').read_bytes()
index=json.loads(header)
assert index['dependencies']=={'minecraft':'1.21.1','neoforge':'21.1.262'}
files={f['path']:f for f in index['files']}
assert len(files)==len(index['files'])
for n,f in files.items():
    assert n.startswith(('mods/','shaderpacks/')) and '..' not in n and 'realm' not in n.lower()
    assert f['downloads'][0].startswith('https://') and len(f['hashes']['sha512'])==128
pack=read('overrides')
pack['resourcepacks/HarborZh.zip']=archive(read('zh'))
server=read('server')
assert 'eula.txt' not in server
assert 'server.properties' not in server
manifest={n:(h,url) for n,h,url in (line.split('\t') for line in server['downloads.tsv'].decode().splitlines())}
assert {k for k,f in files.items() if f['env']['server']!='unsupported'}=={k for k in manifest if k.startswith('mods/')}
for n,(h,u) in manifest.items():
    assert re.fullmatch('[0-9a-f]{64}',h)
    if n.startswith('mods/'):assert u==files[n]['downloads'][0]
both={'config/'+k for k in ['tectonic.json','beyond_y-common.toml','colonyautopilot-server.toml','colonyautopilot-growthplan.json','create-server.toml','create_power_loader-server.toml','immersive_portals.json']}
server.update({k:v for k,v in pack.items() if k in both or k.startswith(('config/ftbquests/quests/','config/paxi/datapacks/'))})
assert both.issubset(server) and sum('/chapters/' in k for k in server)==14
assert json.loads(server['config/immersive_portals.json'])['portalWandUsableOnSurvivalMode']
assert 'config/paxi/datapacks/harbor_space/data/harbor_space/recipe/portal_wand.json' in server
assert sum(len(json.loads(v)['quests']) for k,v in server.items() if '/chapters/' in k)==157
client=archive({'modrinth.index.json':header,**{'overrides/'+k:v for k,v in pack.items()}})
targets={'Harbor-Lab-05-Client-PCL.zip':client,'Harbor-Lab-05-Client.mrpack':client,'Harbor-Lab-05-Server.zip':archive(server)}
sums=''
for n,b in targets.items():
    (out/n).write_bytes(b)
    sums+=hashlib.sha256(b).hexdigest()+'  '+n+'\n'
    print(n,len(b))
(out/'SHA256SUMS.txt').write_bytes(sums.encode('ascii'))
print('Verified',len(files),'downloads and',len(manifest)-1,'server mods')