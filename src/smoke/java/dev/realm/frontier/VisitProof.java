package dev.realm.frontier;

import dev.realm.frontier.city.TideReload;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.storage.LevelResource;

/** Quick Play only. The exporter supplies a marked, disposable copy in smoke-game-dev4.
 * This proof does not create the marker, unzip, import, provision or repair a world. */
final class VisitProof {
    private static final boolean VILLAGE=Boolean.getBoolean("realm.villagecheck");
    private static final boolean ISLAND=Boolean.getBoolean("realm.buildercheck");
    private static final String FOLDER=ISLAND?"BuilderIsland-1.6.0":VILLAGE?"MillVillage-1.6.0":"Tidegate-1.6.0";
    private static final TideReload probe=new TideReload();
    private static final long start=System.nanoTime();
    private static CompletableFuture<Boolean> pending;
    private static boolean entered,positioned,originalPause,originalHud,configured;
    private static int view,frames,menu,elapsed,clipFrame,sequence;
    private static long captureTick;
    private static String lastScreen="";
    private static final String[] route={"文明 · 画路建镇","领地规划 · 30×30","领主营造","返回地图","返回自由镇"};
    private record View(String label,int x,int y,int z,int tx,int ty,int tz,int settle){
        float yaw(){return (float)Math.toDegrees(Math.atan2(x-tx,tz-z));}
        float pitch(){return (float)Math.toDegrees(Math.atan2(y+1.62-ty,Math.hypot(x-tx,z-tz)));}
    }
    private static final View[] tour={
        new View("overview",-31,94,92,-69,7,-17,170),
        new View("union",-47,52,102,-103,12,29,125),
        new View("factory",-94,29,78,-94,12,22,110),
        new View("floors",-93,23,55,-93,11,23,95),
        new View("bay",-125,19,57,-90,9,26,90),
        new View("raw",-107,17,28,-109,14,22,34),
        new View("grinding",-72,17,25,-73,11,18,34),
        new View("wash",-72,13,42,-73,8,33,34),
        new View("ingot",-115,10,26,-114,4,31,34),
        new View("plate",-109,8,43,-110,5,35,34),
        new View("exit",-78,5,63,-80,2,56,34),
        new View("wheels",-66,15,24,-68,11,17,36),
        new View("east",69,26,67,32,9,28,115),
        new View("fromsea",62,82,4,-94,13,-30,134),
        new View("court",-51,39,-75,-96,12,-143,125),
        new View("north",-77,62,-19,-100,11,-133,105),
        new View("council",-16,32,18,0,0,0,42)
    };

    private static Path isolated(Minecraft mc){
        Path dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path path=dir.resolve("saves").resolve(FOLDER);
        if(!Boolean.getBoolean("realm.smoke")||!Boolean.getBoolean("realm.visitcheck")
            ||!path.endsWith(Path.of("smoke-game-dev4","saves",FOLDER))
            ||!Files.isRegularFile(path.resolve("level.dat"),LinkOption.NOFOLLOW_LINKS)
            ||!Files.isRegularFile(path.resolve(".isolated-export-check"),LinkOption.NOFOLLOW_LINKS))
            throw new IllegalStateException("isolated Tidegate export required");
        if(!configured){
            try{
                if(!path.toRealPath().equals(dir.toRealPath().resolve("saves").resolve(FOLDER)))
                    throw new IllegalStateException("redirected smoke save");
            }catch(IOException ex){throw new IllegalStateException("cannot verify private export",ex);}
            originalPause=mc.options.pauseOnLostFocus;
            originalHud=mc.options.hideGui;
            configured=true;
        }
        return path;
    }
    private static void guard(MinecraftServer server,Path expected){
        if(server==null||!server.isSingleplayer()||server.isPublished()||server.getPlayerCount()!=1
            ||!server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(expected))
            throw new IllegalStateException("not private Tidegate export");
    }
    private static void restore(Minecraft mc){
        if(configured){mc.options.pauseOnLostFocus=originalPause;mc.options.hideGui=originalHud;}
    }
    static boolean step(Minecraft mc){
        try{
            if(!advance(mc))return false;
            restore(mc);return true;
        }catch(RuntimeException|Error ex){restore(mc);throw ex;}
    }
    private static boolean advance(Minecraft mc){
        var path=isolated(mc);
        if(System.nanoTime()-start>TimeUnit.MINUTES.toNanos(18))
            throw new AssertionError("Tidegate timeout loaded="+entered+" view="+view+" menu="+menu+" screen="+lastScreen);
        mc.options.pauseOnLostFocus=false;
        if(mc.getOverlay()!=null)return false;
        lastScreen=mc.screen==null?"world":mc.screen.getClass().getSimpleName();
        if(mc.screen instanceof BackupConfirmScreen prompt){
            String label=Component.translatable("selectWorld.backupJoinConfirmButton").getString();
            for(var widget:prompt.children())if(widget instanceof Button b&&b.active&&b.getMessage().getString().equals(label)){
                b.onPress();break;
            }
            return false;
        }
        if(mc.player==null||mc.player.tickCount<75||mc.gameMode==null||mc.level==null)return false;
        var server=mc.getSingleplayerServer();
        guard(server,path);
        if(pending!=null){
            if(!pending.isDone())return false;
            boolean ok=pending.join();pending=null;
            if(!entered)entered=ok;
            else positioned=ok;
        }
        if(ISLAND&&entered&&Boolean.getBoolean("realm.fencecheck"))return pastureMenu(mc,path);
        if((ISLAND||VILLAGE)&&entered)return true;
        if(view==tour.length)return menu(mc);
        if(mc.screen!=null)return false;
        var id=mc.player.getUUID();
        if(!entered){
            pending=server.submit(()->{
                guard(server,path);
                var player=server.getPlayerList().getPlayer(id);
                return ISLAND?probe.island(player):VILLAGE?probe.village(player):probe.tick(player);
            });
            return false;
        }
        View v=tour[view];
        boolean council=view==tour.length-1;
        mc.options.hideGui=!council;
        if(!positioned){
            pending=server.submit(()->{
                guard(server,path);
                probe.visit(server.getPlayerList().getPlayer(id),v.x,v.y,v.z,v.yaw(),v.pitch(),council);
                return true;
            });
            return false;
        }
        mc.player.setYRot(v.yaw());mc.player.setXRot(v.pitch());
        if(mc.player.distanceToSqr(v.x+.5,v.y-41,v.z+.5)>1||!mc.level.hasChunkAt(mc.player.blockPosition())
            ||mc.player.isInWall()||++frames<v.settle)return false;
        int count=switch(v.label){
            case "raw","grinding","wash","exit"->54;
            case "ingot","plate"->87;
            default->0;
        };
        if(clipFrame<count){
            long now=mc.level.getGameTime();
            if(now<captureTick)return false;
            if(clipFrame==0)System.out.println("REALM_TIDE VISIT CLIP "+v.label+" start="+sequence+" frames="+count);
            Screenshot.grab(mc.gameDirectory,String.format(java.util.Locale.ROOT,"visit-film-%04d.png",sequence++),
                mc.getMainRenderTarget(),message->{});
            captureTick=now+2;clipFrame++;return false;
        }
        clipFrame=0;
        if(!council)photo(mc,v.label);
        positioned=false;frames=0;view++;
        return false;
    }
    private static final dev.realm.frontier.city.FenceProof pasture=new dev.realm.frontier.city.FenceProof();
    private static final String[] penSteps={"原生内政 · MineColonies","圈地 · 树场","查看材料并派工","确认 · 原生建筑工"};
    private static CompletableFuture<Integer> watching;
    private static int doneDelay;
    private static boolean middle;
    private static boolean pastureMenu(Minecraft mc,Path path){
        if(++elapsed>3800)throw new AssertionError("field menu timeout step="+menu+" "+lastScreen);
        if(watching!=null){
            if(!watching.isDone())return false;
            int n=watching.join();watching=null;
            if(n==-1)return false;
            if(n==-2&&menu>0&&elapsed>=45){
                mc.options.hideGui=false;
                mc.player.connection.sendCommand("frontier");menu=1;elapsed=0;return false;
            }
            if(menu==0){
                if(elapsed<16)return false;
                mc.options.hideGui=false;
                for(int i=0;i<9;i++)if(mc.player.getInventory().getItem(i).is(Frontier.FOLIO.get())){
                    mc.player.getInventory().selected=i;
                    mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);
                    System.out.println("REALM_FIELDS FOLIO slot="+i);menu++;elapsed=0;return false;
                }
                mc.player.connection.sendCommand("frontier");
                System.out.println("REALM_FIELDS FOLIO command");menu++;elapsed=0;return false;
            }
            if(n>=9&&n<22&&!middle){photo(mc,"pen-work");middle=true;}
            if(n==25){photo(mc,"pen-complete");doneDelay=18;return false;}
        }
        if(doneDelay>0)return --doneDelay==0;
        if(menu==0||menu>penSteps.length+1){
            var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
            watching=server.submit(()->{guard(server,path);return pasture.step(server.getPlayerList().getPlayer(id));});
            return false;
        }
        if(elapsed>300)throw new AssertionError("field choice "+menu+" "+lastScreen);
        if(elapsed<18||!(mc.screen instanceof LedgerScreen screen))return false;
        if(menu==penSteps.length+1){
            mc.player.closeContainer();mc.options.hideGui=true;menu++;elapsed=0;return false;
        }
        String choice=penSteps[menu-1];
        var panel=screen.getMenu();
        for(int i=0;i<panel.size();i++){
            String name=panel.icon(i).getHoverName().getString();
            if(name.contains(choice)){
                if(menu==3)photo(mc,"pen-menu");
                if(menu==4)photo(mc,"pen-confirm");
                System.out.println("REALM_FIELDS CLICK "+name);
                mc.gameMode.handleInventoryButtonClick(panel.containerId,i);
                menu++;elapsed=0;return false;
            }
            if(elapsed==62)System.out.println("REALM_FIELDS OPTION "+name);
        }
        return false;
    }
    private static void photo(Minecraft mc,String label){
        Screenshot.grab(mc.gameDirectory,"visit-tide-"+label+".png",mc.getMainRenderTarget(),
            msg->System.out.println("REALM_TIDE VISIT PHOTO "+label+" "+msg.getString()));
    }

    // Use the player's actual folio and networked menu. Never click a supply or toggle action.
    private static boolean menu(Minecraft mc){
        if(++elapsed>450)throw new AssertionError("municipal menu step="+menu+" screen="+lastScreen);
        if(menu==0){
            if(mc.screen!=null)return false;
            for(int slot=0;slot<9;slot++)if(mc.player.getInventory().getItem(slot).is(Frontier.FOLIO.get())){
                mc.player.getInventory().selected=slot;
                mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);
                menu=1;elapsed=0;return false;
            }
            throw new AssertionError("Tidegate folio missing from hotbar");
        }
        if(menu==route.length+2)return elapsed>=25&&mc.screen==null;
        if(elapsed<20||!(mc.screen instanceof LedgerScreen screen))return false;
        var panel=screen.getMenu();
        String key=menu<=route.length?route[menu-1]:"领地规划 · 30×30";
        boolean people=false,orders=false;
        int hit=-1;
        for(int i=0;i<panel.size();i++){
            String text=panel.icon(i).getHoverName().getString();
            if(text.contains(key))hit=i;
            people|=text.contains("家系与轮班");orders|=text.contains("工单与生产");
        }
        if(hit<0||menu==route.length+1&&(!people||!orders)){
            if(elapsed==100)for(int i=0;i<panel.size();i++)
                System.out.println("REALM_TIDE VISIT OPTION "+panel.icon(i).getHoverName().getString());
            return false;
        }
        if(menu<=route.length){
            System.out.println("REALM_TIDE VISIT CLICK "+key+" slot="+hit);
            mc.gameMode.handleInventoryButtonClick(panel.containerId,hit);
        }else{
            photo(mc,"town");
            mc.player.closeContainer();
            System.out.println("REALM_TIDE VISIT MENU PASS");
        }
        menu++;elapsed=0;
        return false;
    }
}
