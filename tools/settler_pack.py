"""Generate original survival-sized Structurize hut blueprints. No world edits."""
import json, struct, gzip, pathlib
root=pathlib.Path(__file__).resolve().parents[1]
def utf(x):
    b=x.encode('utf-8')
    return struct.pack('>H',len(b))+b
def string(s):return 8,utf(s)
def integer(x):return 3,struct.pack('>i',x)
def short(x):return 2,struct.pack('>h',x)
def byte(x):return 1,bytes([x])
def compound(**fields):
    return 10,b''.join(bytes([k])+utf(t)+v for t,(k,v) in fields.items())+b'\0'
def array(t,rows=()):
    rows=list(rows)
    assert all(k==t for k,b in rows)
    return 9,bytes([t])+struct.pack('>i',len(rows))+b''.join(v for k,v in rows)
def coord(x,y,z):return compound(x=integer(x),y=integer(y),z=integer(z))
PACK="Realm Settlers"
def create(name,level,wood):
    kind=name+str(level)
    path='fundamentals/'+kind+'.blueprint'
    palette=[]
    def state(block,**props):
        entry=compound(Name=string(block),**({'Properties':compound(**{k:string(v) for k,v in props.items()})} if props else {}))
        if entry not in palette:palette.append(entry)
        return palette.index(entry)
    skip=state('structurize:blocksubstitution')
    plank=state('minecraft:'+wood+'_planks')
    core=state('minecolonies:blockhut'+name,facing='south')
    pieces={(0,0,0):core}
    # Four posts, overhanging work awning, approach from the south. The hut itself is supplied by the owner.
    r=1 if name=='builder' else 2
    z0=-1
    for x in (-r,r):
        for z in (z0,1):
            for y in range(2):pieces[x,y,z]=plank
    for x in range(-r,r+1):
        for z in range(z0,2):pieces[x,2,z]=plank
    if level>=2:
        beam=state('minecraft:'+wood+'_log',axis='y')
        for x in (-r,r):
            for z in (z0,1):
                for y in range(3):pieces[x,y,z]=beam
        for x in range(-r-1,r+2):
            pieces[x,2,2]=plank
            pieces[x,2,-2]=plank
    if level>=3:
        for x in range(-r-1,r+2):
            for z in range(-1,2):pieces[x,3,z]=state('minecraft:stone_bricks')
    if level>=4:
        for x in (-r-1,r+1):
            for z in (-2,2):
                for y in range(2):pieces[x,y,z]=state('minecraft:stone_bricks')
                pieces[x,3,z]=state('minecraft:lantern',hanging='false',waterlogged='false')
    if level>=5:
        for x in range(-r-1,r+2):pieces[x,4,0]=state('minecraft:polished_deepslate')
        for x in (-r-1,r+1):pieces[x,5,0]=state('minecraft:gold_block')
    rx=max(abs(x) for x,y,z in pieces)
    rz=max(abs(z) for x,y,z in pieces)
    sx,sy,sz=rx*2+1,max(y for x,y,z in pieces)+1,rz*2+1
    indices=[pieces.get((x-rx,y,z-rz),skip) for y in range(sy) for z in range(sz) for x in range(sx)]
    if len(indices)%2:indices.append(skip)
    raw=struct.pack('>'+str(len(indices))+'H',*indices)
    offset=coord(rx,0,rz)
    data=compound(corner1=coord(-rx,0,-rz),corner2=coord(rx,sy-1,rz),pack=string(PACK),path=string(path),
                  schematicName=string(kind),posTagMap=array(0))
    tile=compound(id=string('minecolonies:colonybuilding'),type=string('minecolonies:'+name),mirror=byte(0),
                  pack=string(PACK),path=string(path),x=integer(rx),y=integer(0),z=integer(rz),blueprintDataProvider=data)
    tag=compound(version=byte(1),mcversion=integer(3955),name=string(kind+'.blueprint'),palette=array(10,palette),
        required_mods=array(8,[string('minecolonies'),string('structurize')]),entities=array(0),tile_entities=array(10,[tile]),
        size_x=short(sx),size_y=short(sy),size_z=short(sz),blocks=(11,struct.pack('>i',len(raw)//4)+raw),
        optional_data=compound(structurize=compound(primary_offset=offset)))
    return path,gzip.compress(b'\x0a\x00\x00'+tag[1],mtime=0)
def main(wood):
    for folder in ('game-lineage','smoke-game-dev4'):
        dest=root/folder/'blueprints'/'realmsettlers'
        (dest/'fundamentals').mkdir(exist_ok=True,parents=True)
        manifest=dict(name=PACK,icon='',authors=['Realm Frontier'],desc='开拓者 · 从木棚开始的原生工单',mods=['minecolonies','structurize'],version='1',**{'pack-format':'1'})
        (dest/'pack.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf8')
        for kind in ('townhall','builder'):
            for level in range(1,6):
                path,b=create(kind,level,wood)
                (dest/path).write_bytes(b)
if __name__=='__main__':
    import sys
    main(sys.argv[1] if len(sys.argv)>1 else 'oak')
