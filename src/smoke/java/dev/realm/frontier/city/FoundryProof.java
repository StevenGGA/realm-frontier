package dev.realm.frontier.city;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

/** Massing models and private single player capture; never compiled for players. */
public class FoundryProof {
    private CompletableFuture<Boolean> pending;
    private int stage,wait,photo;
    private long last=-1;
    private String tag;
    private float yaw,pitch;
    private static final BlockPos BASE=switch(System.getProperty("realm.foundry","")){
        case "tide","low","nativebuild"->new BlockPos(0,-41,0);
        case "crown"->new BlockPos(0,-40,0);
        case "district"->new BlockPos(-49,71,-49);
        case "dry","section"->new BlockPos(-49,-60,-49);
        default->new BlockPos(-32,65,-32);
    };
    private final NativeRoadProof nativeRoad=new NativeRoadProof();
    private final LowWorksProof low=new LowWorksProof();
    private final TideProof tide=new TideProof();
    private final CrownRun kingdom=new CrownRun();
    private int filmFrames,frameNo;
    private long captureTick;
    void clip(ServerPlayer p,String label,double x,double y,double z,double tx,double ty,double tz,int duration){
        view(p,label,x,y,z,tx,ty,tz,8);
        filmFrames=duration;captureTick=-1;log("CLIP "+label+" start="+frameNo+" count="+duration);
    }
    private String mode=System.getProperty("realm.foundry");
    public boolean step(Minecraft mc,String name){
        if(mc.player==null||mc.getSingleplayerServer()==null)return false;
        if(pending!=null){
            if(!pending.isDone())return false;
            boolean done=pending.join();pending=null;
            if(done){mc.options.hideGui=false;return true;}
        }
        if(mode.equals("tide")&&tide.menus(mc))return false;
        if(mode.equals("nativebuild")&&mc.screen!=null&&mc.screen.getClass().getName().equals("com.ldtteam.blockui.BOScreen")){
            log("CLOSE native construction window");mc.screen.onClose();return false;
        }
        if(mc.screen!=null)return false;
        mc.options.hideGui=true;
        if(tag!=null){
            mc.player.setYRot(yaw);mc.player.setXRot(pitch);
            if(--wait>0)return false;
            if(filmFrames>0){
                long n=mc.level.getGameTime();
                if(n<captureTick)return false;
                Screenshot.grab(mc.gameDirectory,String.format(java.util.Locale.ROOT,"nativebuild".equals(mode)?"native-film-%04d.png":"works-film-%04d.png",frameNo++),mc.getMainRenderTarget(),s->{});
                captureTick=n+2;filmFrames--;return false;
            }
            Screenshot.grab(mc.gameDirectory,"works-"+tag+".png",mc.getMainRenderTarget(),s->{});
            log("FRAME "+tag);tag=null;return false;
        }
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
        pending=server.submit(()->{
            var p=server.getPlayerList().getPlayer(id);
            if(p==null||!name.equals(BuildProof.isolated(p)))throw new IllegalStateException("Not private player");
            return run(p);
        });
        return false;
    }
    static void log(String key){System.out.println("REALM_WORKS "+key);}
    void view(ServerPlayer p,String label,double x,double y,double z,double tx,double ty,double tz,int pause){
        yaw=(float)Math.toDegrees(Math.atan2(x-tx,tz-z));pitch=(float)Math.toDegrees(Math.atan2(y+1.62-ty,Math.hypot(x-tx,z-tz)));
        p.getAbilities().flying=true;p.onUpdateAbilities();p.fallDistance=0;
        p.connection.teleport(BASE.getX()+x+.5,BASE.getY()+y,BASE.getZ()+z+.5,yaw,pitch);
        tag=label;wait=pause;
    }
    boolean run(ServerPlayer p){
        var w=p.serverLevel();long now=w.getGameTime();
        if(now==last)return false;
        last=now;
        if(mode.equals("nativebuild"))return nativeRoad.run(this,p,now);
        if(mode.equals("low"))return low.run(this,p,now);
        if(mode.equals("tide"))return tide.run(this,p,now);
        if(mode.equals("crown"))return kingdom.run(this,p,now);
        if(stage==0){
            p.getAbilities().flying=true;p.onUpdateAbilities();w.setDayTime(2280);
            p.teleportTo(BASE.getX()+.5,BASE.getY()+20,BASE.getZ()+14.5);
            stage=1;return false;
        }
        if(stage==1&&!w.hasChunksAt(BASE.offset(-53,0,-36),BASE.offset(67,0,67)))return false;
        if(!mode.equals("study"))stage=2;
        if(!mode.equals("study"))return plant(p,now);
        if(stage==1){
            for(int k=-1;k<=1;k++)new Study(w,BASE.offset(k*38,0,0)).build(k);
            stage=2;log("THREE models installed");return false;
        }
        int n=photo++;
        if(n>=6)return true;
        int k=n/2-1,c=38*k;
        String key="study-"+(char)('B'+k);
        if(n%2==0)view(p,key,c+11,15,20,c,5,0,n==0?50:22);
        else view(p,key+"-eye",c-6,2,16,c,5,-1,22);
        return false;
    }

    private final WorksTest tester=new WorksTest();
    private boolean plant(ServerPlayer p,long now){return tester.run(this,p,BASE,mode,now);}
    /** Three nonfunctional, colour-coded, one block grid layout studies. */
    static final class Study {
        private final ServerLevel w; private final BlockPos o;
        Study(ServerLevel w,BlockPos o){this.w=w;this.o=o;}
        static final Block frame=STRIPPED_DARK_OAK_WOOD, plinth=STONE_BRICKS, track=POLISHED_BLACKSTONE,
            feed=WAXED_CUT_COPPER, force=YELLOW_TERRACOTTA, wash=WAXED_OXIDIZED_CUT_COPPER,
            kiln=BRICKS, deck=SPRUCE_PLANKS, lintel=POLISHED_DEEPSLATE;
        void box(Block b,int x,int y,int z,int dx,int dy,int dz){
            for(int i=x;i<x+dx;i++)for(int h=y;h<y+dy;h++)for(int j=z;j<z+dz;j++)
                w.setBlock(o.offset(i,h,j),b.defaultBlockState(),18);
        }
        void table(int x,int y,int z,int m,int n,Block top){
            for(int u:new int[]{x,x+m-1})for(int v:new int[]{z,z+n-1}){
                box(plinth,u,1,v,1,Math.min(2,y-1),1);box(frame,u,3,v,1,y-3,1);
            }
            box(lintel,x,y-1,z,m,1,n);box(top,x,y,z,m,1,n);
        }
        void truss(int x,int y,int z,int span){
            for(int h=0;h<span;h++){
                int rise=Math.min(h,span-1-h)/2;
                box(frame,x,y+rise,z+h,1,1,1);
            }
            box(frame,x,y,z,1,1,span);
            for(int k:new int[]{z,z+span-1})box(frame,x,1,k,1,y,1);
        }
        void spindle(int x,int y,int z,int r){
            for(int a=-r;a<=r;a++)for(int b=-r;b<=r;b++){
                double d=Math.hypot(a,b);
                if(d<=r+.4&&(d>=r-.6||a*b==0))box(force,x+a,y+b,z,1,1,1);
            }
            box(lintel,x,y,z,1,1,2);
        }
        void build(int k){
            box(POLISHED_ANDESITE,-17,0,-9,34,1,19);
            box(SMOOTH_STONE,-16,0,-8,32,1,17);
            if(k<0){
                table(-9,9,-4,7,8,deck);table(-1,6,-4,7,8,deck);table(7,3,-4,7,8,deck);
                for(int x=-15;x<-8;x++)box(track,x,x+17,2,1,1,2);
                box(feed,-10,10,-1,5,3,4);box(track,-6,7,-1,7,1,2);box(wash,0,7,-1,4,2,3);
                box(track,3,4,0,6,1,2);box(kiln,8,4,-1,4,3,3);box(track,11,2,1,5,1,2);
                for(int i=0;i<3;i++)for(int p=0;p<2;p++)truss(-9+i*8+p*6,14-3*i,-5,11);
                box(force,-8,5,4,21,1,1);for(int x:new int[]{-7,1,10})box(force,x,4,4,1,x<0?8:4,1);spindle(-4,5,5,4);
            }else if(k==0){
                table(-13,8,-6,8,10,deck);table(5,5,-6,8,11,deck);
                for(int x:new int[]{-13,-5,5,13})truss(x,12,-7,12);
                table(-4,7,-6,9,3,deck);box(track,-6,8,-5,13,1,2);
                box(feed,-11,9,-3,5,3,4);box(wash,5,8,-5,4,2,3);box(kiln,7,6,0,4,3,3);
                for(int x=-6;x<=0;x++)box(track,x,3-x,2,1,1,2);
                box(track,6,3,4,2,1,5);box(force,-11,5,-2,22,1,1);
                box(force,-2,3,0,1,4,1);box(lintel,-3,1,-3,6,2,5);spindle(0,6,0,4);
                for(int x:new int[]{-10,9})box(force,x,1,4,1,11,1);
                box(frame,-13,12,-7,27,1,1);
            }else{
                table(-6,4,-6,13,12,deck);table(-6,9,-6,13,11,deck);table(-6,14,-6,13,11,deck);
                truss(-6,18,-6,12);truss(6,18,-6,12);
                box(feed,-3,15,-3,6,3,5);box(wash,0,10,-4,4,3,4);box(kiln,-4,5,0,4,3,4);
                box(track,-10,1,0,3,15,3);box(track,-8,15,0,7,1,2);box(track,2,10,1,2,6,2);
                box(track,-3,6,2,2,5,1);box(track,0,2,3,12,1,2);
                box(force,6,2,5,1,16,1);spindle(7,6,6,4);
                for(int y:new int[]{4,9,14})box(force,-5,y,5,11,1,1);
            }
        }
    }
}
