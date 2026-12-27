package dev.realm.frontier;

import dev.realm.frontier.world.RailProof;
import dev.realm.frontier.world.SiteProof;
import dev.realm.frontier.world.WarProof;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/** Diagnostic-only controller. All world reads and writes execute on the integrated server. */
final class ProvinceProbe {
    private enum Stage { START, SITE, PHOTO, TRACK, LAUNCH, OUTBOUND, REOPEN, RETURN, TOWN, DONE }
    private Stage phase=Stage.START;
    private BlockPos centre,rail,camera;
    private String testName;
    private UUID owner;
    private long since;
    private int frames;
    private boolean previousHud;
    private CompletableFuture<Boolean> last;

    private static void require(boolean condition,String reason){
        if(!condition)throw new AssertionError("ProvinceProbe: "+reason);
    }
    private static void log(String text){System.out.println("REALM_PROOF PROVINCE "+text);}
    boolean step(Minecraft mc,String name,boolean reload){
        if(last!=null){
            if(!last.isDone())return false;
            boolean done=last.join();last=null;
            if(done)return true;
        }
        require(Boolean.getBoolean("realm.smoke")&&Boolean.getBoolean("realm.province")&&name.startsWith("Proof-")
            &&mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("smoke-game-dev4"),"dedicated smoke fixture only");
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return false;
        var server=mc.getSingleplayerServer();
        UUID uuid=mc.player.getUUID();
        if(testName==null){require(!reload,"missing original run");testName=name;owner=uuid;}
        require(testName.equals(name)&&owner.equals(uuid)&&!server.isPublished(),"wrong world, owner or LAN");
        if(phase==Stage.PHOTO){
            if(mc.screen!=null||mc.player.distanceToSqr(camera.getCenter())>2)return false;
            mc.player.setYRot(180);mc.player.setXRot(18);
            if(++frames<5)return false;
            if(frames==5){
                previousHud=mc.options.hideGui;
                mc.options.hideGui=true;
                return false;
            }
            try{Screenshot.grab(mc.gameDirectory,"province.png",mc.getMainRenderTarget(),s->log("picture "+s.getString()));}
            finally{mc.options.hideGui=previousHud;}
            phase=Stage.TRACK;
        }
        last=server.submit(()->{
            require(server.isSingleplayer()&&!server.isPublished()&&server.getPlayerCount()==1
                &&name.equals(server.getWorldData().getLevelName()),"not isolated");
            ServerPlayer p=server.getPlayerList().getPlayer(uuid);
            require(p!=null&&p.isAlive()&&!p.isFakePlayer()&&server.isSingleplayerOwner(p.getGameProfile())
                &&p.serverLevel()==server.overworld(),"missing local owner");
            return inspect(p,reload);
        });
        return false;
    }

    private static boolean ready(ServerLevel level,BlockPos feet,int width){
        for(int x:new int[]{-width,width})for(int z:new int[]{-width,width})
            if(!level.isPositionEntityTicking(feet.offset(x,0,z)))return false;
        return level.isPositionEntityTicking(feet);
    }
    private static void pad(ServerLevel level,BlockPos feet,int radius,int height){
        BlockPos a=feet.offset(-radius,-1,-radius),b=feet.offset(radius,-1,radius);
        require(!level.isOutsideBuildHeight(a)&&!level.isOutsideBuildHeight(b.above(height))&&
            level.getWorldBorder().isWithinBounds(a)&&level.getWorldBorder().isWithinBounds(b),"invalid pad bounds");
        // Only this fixture's small footprint. Never force a ticket or keep either platform loaded.
        for(int x=a.getX()>>4;x<=(b.getX()>>4);x++)
            for(int z=a.getZ()>>4;z<=(b.getZ()>>4);z++)level.getChunk(x,z);
        for(BlockPos pos:BlockPos.betweenClosed(a,b.above(height)))
            require(level.hasChunkAt(pos)&&level.getBlockState(pos).isAir()&&level.getBlockEntity(pos)==null,"occupied site "+pos);
        for(BlockPos pos:BlockPos.betweenClosed(a,b))
            require(level.setBlockAndUpdate(pos.immutable(),Blocks.STONE.defaultBlockState()),"platform at "+pos);
    }
    private static void stand(ServerPlayer p,BlockPos feet){
        p.teleportTo(feet.getX()+.5,feet.getY(),feet.getZ()+.5);
        p.setYRot(180);p.setXRot(18);
    }
    private boolean inspect(ServerPlayer p,boolean reload){
        ServerLevel level=p.serverLevel();
        long now=level.getGameTime();
        require(reload==(phase.ordinal()>=Stage.REOPEN.ordinal()),"unexpected reload transition "+phase);
        switch(phase){
            case START -> {
                centre=new BlockPos(p.getBlockX(),225,p.getBlockZ());
                rail=centre.east(48);camera=centre.south(30).above(9);
                pad(level,centre,20,14);
                pad(level,camera,1,4);
                stand(p,centre.south(18));
                phase=Stage.SITE;since=now;
                log("empty stone test site "+centre.toShortString());
            }
            case SITE -> {
                require(now-since<400,"town chunks not ticking");
                if(now-since<30||!ready(level,centre,15))return false;
                require(p.blockPosition().equals(centre.south(18)),"town setup position");
                WarProof.check(p,centre,false);
                SiteProof.setup(p,centre);
                SiteProof.check(p,centre,false);
                stand(p,camera);phase=Stage.PHOTO;
                log("PASS detached diplomacy and physical town, preparing view");
            }
            case TRACK -> {
                pad(level,rail,14,5);
                stand(p,rail);
                since=now;phase=Stage.LAUNCH;
            }
            case LAUNCH -> {
                require(now-since<400,"rail chunks not ticking");
                if(now-since<20||!ready(level,rail,14))return false;
                require(p.blockPosition().equals(rail),"transport setup position");
                RailProof.setup(p,rail);
                phase=Stage.OUTBOUND;
            }
            case OUTBOUND -> {
                if(!RailProof.done(p,rail,false))return false;
                phase=Stage.REOPEN;
                log("save both lines in transit");
                return true;
            }
            case REOPEN,RETURN -> {
                if(phase==Stage.REOPEN){phase=Stage.RETURN;since=now;}
                require(now-since<650,"return trip timeout");
                if(!ready(level,rail,14)||!RailProof.done(p,rail,true))return false;
                stand(p,centre.south(18));phase=Stage.TOWN;since=now;
            }
            case TOWN -> {
                require(now-since<400,"town reload timeout");
                if(now-since<60||!ready(level,centre,15))return false;
                SiteProof.check(p,centre,true);
                WarProof.check(p,centre,true);
                phase=Stage.DONE;
                log("PASS transit after reopen, town persistence and detached authority checks");
                return true;
            }
            default -> throw new AssertionError("Unexpected province step "+phase);
        }
        return false;
    }
}
