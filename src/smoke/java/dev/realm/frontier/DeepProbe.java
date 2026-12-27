package dev.realm.frontier;

import dev.realm.frontier.city.DeepBuild;
import dev.realm.frontier.fleet.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

/** A temporary dry working apron in an actual ocean. No production code, saves or ticket persistence. */
final class DeepProbe {
    private static final TicketType<ChunkPos> TYPE=TicketType.create("realm_deep_smoke",Comparator.comparingLong(ChunkPos::toLong));
    private final List<ChunkPos> loaded=new ArrayList<>();
    private final DeepBuild yard=new DeepBuild();
    private final DeepDrive drive=new DeepDrive();
    private final CaptainProof captain=Boolean.getBoolean("realm.captain")?new CaptainProof():null;
    private final DeepCargo cargo=new DeepCargo();
    private final String id;
    private final int radius,depth,north,south,beam;
    private BlockPos water,gate;
    private int previous=-1,tries,search,column,weed,dredged,lowest=999,full,elapsed;
    private volatile int phase;
    private volatile String shot;
    private int delay;
    private BlockPos camera;
    private boolean hiding,priorGui;
    private int oldFov;
    private CompletableFuture<Boolean> pending;
    private String failed;
    DeepProbe(String id) {
        this.id=id;
        if(!Set.of("lu_jiang","han_yue").contains(id))throw new IllegalArgumentException(id);
        boolean big=id.equals("han_yue");
        radius=big?64:45; depth=big?16:10; beam=big?23:15; north=captain!=null?(big?198:160):(big?164:123); south=captain!=null?(big?140:100):(big?118:76);
    }
    private void log(String msg){System.out.println("REALM_DEEP "+id+" "+msg);}
    boolean step(Minecraft mc,String name){
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)throw new IllegalStateException("lost test world");
        if(phase==5&&captain==null)drive.client(mc);
        if(captain!=null&&phase==8)captain.client(mc);
        if(phase==6){
            if(HelmProof.active())HelmProof.keys(HelmPackets.EXIT);
            else HelmProof.release();
        }
        if(shot!=null&&shot.equals("broadside")&&!hiding){
            oldFov=mc.options.fov().get();if(beam>15)mc.options.fov().set(84);
            priorGui=mc.options.hideGui;mc.options.hideGui=true;hiding=true;
        }
        if(shot!=null&&++delay>=6){
            Screenshot.grab(mc.gameDirectory,"deep-"+id+"-"+shot+".png",mc.getMainRenderTarget(),s->{});
            if(hiding){mc.options.fov().set(oldFov);mc.options.hideGui=priorGui;hiding=false;}
            delay=0;shot=null;
        }
        if(pending!=null){
            if(!pending.isDone())return false;
            if(pending.join())return true;
            pending=null;
        }
        var server=mc.getSingleplayerServer();
        UUID owner=mc.player.getUUID();
        pending=server.submit(()->{
            ServerPlayer p=server.getPlayerList().getPlayer(owner);
            if(!Boolean.getBoolean("realm.smoke")||!id.equals(System.getProperty("realm.deep"))
                ||!name.startsWith("Proof-")||!name.equals(server.getWorldData().getLevelName())
                ||!server.isSingleplayer()||server.isPublished()||server.getPlayerCount()!=1
                ||p==null||!server.isSingleplayerOwner(p.getGameProfile())||p.serverLevel()!=server.overworld()
                ||!server.isSameThread())throw new IllegalStateException("unsafe test context");
            if(previous==server.getTickCount())return false;
            previous=server.getTickCount();
            boolean done=true;
            try{
                done=run(p);
                return done;
            }finally{
                if(done){
                    for(var c:loaded)server.overworld().getChunkSource().removeRegionTicket(TYPE,c,2,c);
                    loaded.clear();
                }
            }
        });
        return false;
    }
    private boolean deep(ServerLevel w,int x,int z){
        var g=w.getChunkSource();
        var biome=g.getGenerator().getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x),
            QuartPos.fromBlock(w.getSeaLevel()-1),QuartPos.fromBlock(z),g.randomState().sampler());
        return biome.is(Biomes.DEEP_OCEAN)||biome.is(Biomes.DEEP_LUKEWARM_OCEAN)||biome.is(Biomes.DEEP_COLD_OCEAN);
    }
    private void locate(ServerLevel w){
        // Same sea for both trials. Sample the noise generator without materialising distant terrain.
        for(int i=0;i<160;i++){
            if(search>1024*64)throw new IllegalStateException("no open deep ocean");
            int a=search++,r=(int)Math.ceil((Math.sqrt(a+1)-1)*.5),n=Math.max(1,2*r),k=a-(n-1)*(n-1);
            int x=8+96*(k<n?r:k<2*n?3*r-k:k<3*n?-r:k-7*r);
            int z=8+96*(k<n?k-r:k<2*n?r:k<3*n?5*r-k:-r);
            if(!deep(w,x,z))continue;
            boolean open=true;
            outer:for(int dz=-180;dz<=140;dz+=40)for(int dx=-80;dx<=80;dx+=40)
                if(!deep(w,x+dx,z+dz)){open=false;break outer;}
            if(!open)continue;
            water=new BlockPos(x,w.getSeaLevel()-1,z);
            gate=water.west(14+beam).above();
            ChunkPos.rangeClosed(new ChunkPos(water.offset(-Math.max(radius,beam+52),0,-north)),
                new ChunkPos(water.offset(radius,0,south))).forEach(c->{
                    loaded.add(c);w.getChunkSource().addRegionTicket(TYPE,c,2,c);
                });
            log("ocean="+water.toShortString()+" search="+search+" test-only entity tickets="+loaded.size());
            phase=1;return;
        }
    }
    private void clearLane(ServerLevel w){
        int width=2*radius+1,total=width*(north+south+1);
        var cursor=new BlockPos.MutableBlockPos();
        long start=System.nanoTime();
        for(int k=0;k<900&&column<total&&System.nanoTime()-start<16_000_000L;k++,column++){
            int x=water.getX()+column%width-radius,z=water.getZ()+column/width-north;
            var chunk=w.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)throw new IllegalStateException("missing lane "+x+" "+z);
            int natural=0;
            for(int dy=0;dy<depth;dy++){
                cursor.set(x,water.getY()-dy,z);
                var b=chunk.getBlockState(cursor);
                if(!b.getFluidState().isEmpty()&&b.getFluidState().isSourceOfType(Fluids.WATER)){
                    if(dy==natural)natural++;
                    if(b.is(Blocks.WATER))continue;
                    weed++;
                }else if(++dredged>1600)throw new IllegalStateException("ocean too shallow at "+cursor);
                if(!w.setBlock(cursor,Blocks.WATER.defaultBlockState(),18))throw new IllegalStateException("clear "+cursor);
            }
            if(natural>=depth)full++;
            lowest=Math.min(lowest,natural);
        }
        if(column<total)return;
        log("natural depth>="+depth+" columns="+full+"/"+total+" min(capped)="+lowest+" plants="+weed+" dredged="+dredged);
        for(int x=-36;x<=8;x++)for(int z=-8;z<=8;z++)w.setBlock(gate.offset(x,-1,z),Blocks.STONE.defaultBlockState(),3);
        phase=2;
    }
    private void viewpoint(ServerPlayer p){
        // Outside the hull and travel corridor. Move only the player, never the rigid body.
        var w=p.serverLevel();
        int x=beam==15?74:92,z=beam==15?31:4,h=beam==15?36:48;
        camera=water.offset(-x,h,z);
        if(!w.hasChunkAt(camera)||!w.isEmptyBlock(camera)){camera=null;return;}
        if(!w.setBlockAndUpdate(camera,Blocks.GLASS.defaultBlockState())){camera=null;return;}
        p.teleportTo(w,camera.getX()+.5,camera.getY()+1.01,camera.getZ()+.5,
            -90f-(float)Math.toDegrees(Math.atan2(z,x)),19f);
    }
    private boolean run(ServerPlayer p){
        var w=p.serverLevel();
        switch(phase){
            case 0 -> {
                if(search==0){
                    var rules=w.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,p.server);
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,p.server);
                    w.setDayTime(4000L);
                    BlockPos start=w.getSharedSpawnPos();
                    if(start.getZ()==584 && start.getX()==-376-44-beam){
                        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
                            w.setBlockAndUpdate(start.offset(dx,-1,dz),Blocks.STONE.defaultBlockState());
                        p.teleportTo(start.getX()+.5,start.getY()+.05,start.getZ()+.5);
                        p.setAirSupply(p.getMaxAirSupply());
                    }
                }
                locate(w);
            }
            case 1 -> {
                int ready=0;
                for(var c:loaded)if(w.isPositionEntityTicking(c.getMiddleBlockPosition(water.getY())))ready++;
                if(++tries%100==0)log("loaded="+ready+"/"+loaded.size());
                if(tries>2000)throw new IllegalStateException("region loading timeout");
                if(ready==loaded.size())clearLane(w);
            }
            case 2 -> {
                p.teleportTo(gate.getX()+.5,gate.getY()+.05,gate.getZ()+.5);
                phase=3;
            }
            case 3 -> {
                if(yard.tick(p,water,id)){
                    log("assembled ship="+yard.ship()+" local="+yard.base().toShortString());
                    phase=4;shot="launch";
                }
            }
            case 4 -> {
                if(++elapsed==12)viewpoint(p);
                if(elapsed==116&&camera!=null)shot="broadside";
                if(elapsed<131)break;
                if(captain!=null){
                    if(elapsed<320)break;
                    if(captain.build(p,id,yard.ship(),yard.base(),water)){phase=5;elapsed=0;}
                }else if(cargo.load(p,id,yard.ship(),yard.base(),water)){
                    log("cargo on board");
                    phase=5;elapsed=0;
                }
            }
            case 5 -> {
                if(++elapsed==120)shot="helm";
                if(camera!=null&&p.distanceToSqr(camera.getCenter())>64){
                    if(w.getBlockState(camera).is(Blocks.GLASS))w.removeBlock(camera,false);
                    camera=null;
                }
                try{
                    if(drive.tick(p,id,yard.ship(),yard.base(),water)){
                        if(captain!=null){phase=8;elapsed=0;break;}
                        phase=6;elapsed=0;shot="mooring";
                    }
                }catch(IllegalStateException|AssertionError ex){
                    if(captain!=null)throw ex;
                    failed=ex.toString();log("DRIVE FAIL "+failed+"; separate cargo diagnostic");
                    ex.printStackTrace();phase=6;elapsed=0;
                }
            }
            case 6 -> {
                if(++elapsed<20)break;
                if(cargo.tick(p,id,yard.ship(),yard.base(),water)){
                    log("cargo complete");
                    phase=7;shot="cargo";elapsed=0;
                }
            }
            case 8 -> {
                if(captain.tick(p,()->{
                    for(var c:loaded)w.getChunkSource().removeRegionTicket(TYPE,c,2,c);
                    loaded.clear();
                }))return true;
            }
            case 7 -> {
                if(++elapsed>17){
                    if(failed!=null)throw new IllegalStateException(failed);
                    return true;
                }
            }
            default -> throw new IllegalStateException();
        }
        return false;
    }
}
