package dev.realm.frontier;

import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Compiled only with -PrealmSmoke. Only ever touches its own fresh, random test world. */
@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class FreshWorldSmoke {
    private static final String journey=System.getProperty("realm.journey","");
    private static final Pioneer pioneer=journey.isBlank()?null:new Pioneer();
    private static final String NAME=!journey.isBlank()&&!journey.equals("new")?journey:"Proof-"+UUID.randomUUID();
    private static int state=0, ticks=0, tab=0, previous=-1, round=0;
    private static long start=System.nanoTime();
    private static final Trail trail=new Trail();
    private static final LineageProof lineage=Boolean.getBoolean("realm.lineage")?new LineageProof():null;
    private static boolean trailDone;
    @SubscribeEvent public static void cast(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event){
        if(lineage!=null)LineageProof.spawned(event);
    }
    private static final boolean LAB=Boolean.getBoolean("realm.lab");
    private static java.util.concurrent.CompletableFuture<Boolean> staffPending;
    private static final dev.realm.frontier.city.FoundryProof foundry=System.getProperty("realm.foundry")==null?null:new dev.realm.frontier.city.FoundryProof();
    private static final boolean VALLEY=Boolean.getBoolean("realm.valley");
    private static final boolean VISIT=Boolean.getBoolean("realm.visitcheck");
    private static final dev.realm.frontier.city.ValleyProof valley=VALLEY?new dev.realm.frontier.city.ValleyProof():null;
    private static final IntegrationProbe probe=new IntegrationProbe();
    private static final boolean PROVINCE=Boolean.getBoolean("realm.province");
    private static final boolean SHIP=Boolean.getBoolean("realm.ship");
    private static final boolean FLEET=System.getProperty("realm.fleet")!=null;
    private static final String DEEP=System.getProperty("realm.deep");
    private static final DeepProbe deep=DEEP==null?null:new DeepProbe(DEEP);
    private static final boolean PIER=Boolean.getBoolean("realm.pier");
    private static final dev.realm.frontier.city.PierProof pier=PIER?new dev.realm.frontier.city.PierProof():null;
    private static final FleetProbe fleet=new FleetProbe();
    private static final ShipProbe ship=new ShipProbe();
    private static final ProvinceProbe province=new ProvinceProbe();
    private static void go(int n) {state=n;ticks=0;start=System.nanoTime();}
    private static void log(String s){System.out.println("REALM_PROOF "+s);}
    private static void end(Minecraft mc){
        go(99);
        if(mc.level!=null){mc.level.disconnect();mc.disconnect();}
        mc.stop();
    }
    // Deep runs only. Reuse the surveyed coordinates as spawn in each fresh world
    // instead of generating an unrelated inland spawn region before loading the ocean.
    @SubscribeEvent public static void seaSpawn(net.neoforged.neoforge.event.level.LevelEvent.CreateSpawnPosition e){
        if((deep==null&&lineage==null&&!VALLEY)||!Boolean.getBoolean("realm.smoke")||!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel w)
            ||w.dimension()!=Level.OVERWORLD||!w.getServer().isSingleplayer()||w.getServer().isPublished()
            ||!NAME.equals(w.getServer().getWorldData().getLevelName())
            ||!w.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .toAbsolutePath().normalize().endsWith(java.nio.file.Path.of("smoke-game-dev4","saves",NAME)))return;
        if(VALLEY||lineage!=null&&deep==null){
            // Known forest floor for seed 710035. A random tree-top spawn can drop the scripted walker behind a trunk.
            e.getSettings().setSpawn(new net.minecraft.core.BlockPos(-37,67,-35),0f);
            e.setCanceled(true);log("fixed forest spawn -37 67 -35");return;
        }
        var shore=new net.minecraft.core.BlockPos(-376-("han_yue".equals(DEEP)?67:59),w.getSeaLevel(),584);
        e.getSettings().setSpawn(shore,0f);
        e.setCanceled(true);
        log("temporary ocean spawn "+shore);
    }
    @SubscribeEvent public static void step(ClientTickEvent.Post e){
        if(!Boolean.getBoolean("realm.smoke")||state==99)return;
        Minecraft mc=Minecraft.getInstance();
        if(!mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("smoke-game-dev4"))throw new IllegalStateException("Wrong game path");
        if(pioneer!=null){
            try {
                if(System.nanoTime()-start>2400_000_000_000L)throw new AssertionError("journey timeout");
                if(mc.getOverlay()!=null)return;
                mc.options.pauseOnLostFocus=false;
                if(!journey.equals("new")||state>0){
                    if(pioneer.tick(mc,NAME,journey.equals("new"))){log("JOURNEY SAVED "+NAME);end(mc);}
                    return;
                }
                if(!(mc.screen instanceof TitleScreen)||++ticks<25)return;
                var path=mc.gameDirectory.toPath().resolve("saves").resolve(NAME);
                if(Files.exists(path))throw new IllegalStateException("occupied test directory");
                log("JOURNEY NEW "+NAME);
                go(1);
                var settings=new LevelSettings(NAME,GameType.SURVIVAL,false,Difficulty.NORMAL,false,new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(NAME,settings,new WorldOptions(710035L,true,false),
                    WorldPresets::createNormalWorldDimensions,mc.screen);
            }catch(Throwable err){log("JOURNEY FAIL "+NAME+" "+err);err.printStackTrace();end(mc);}
            return;
        }
        if(VISIT){
            try{if(VisitProof.step(mc)){log("PASS exported visit");end(mc);}}
            catch(Throwable ex){log("FAIL exported visit "+ex);ex.printStackTrace();end(mc);}
            return;
        }
        if(System.nanoTime()-start>(VALLEY?680_000_000_000L:DEEP!=null&&state==5?(Boolean.getBoolean("realm.captain")?760_000_000_000L:505_000_000_000L):(PIER||FLEET||Boolean.getBoolean("realm.homestead")||System.getProperty("realm.freight")!=null)?330_000_000_000L:160_000_000_000L)){
            log("FAIL timeout at "+state+" screen="+mc.screen);
            end(mc);return;
        }
        if(mc.getOverlay()!=null)return;
        ++ticks;
        // Custom dimensions can show the vanilla backup prompt on first reload. Back up only our test save.
        if(round==1&&state==1&&mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen prompt){
            String backup=net.minecraft.network.chat.Component.translatable("selectWorld.backupJoinConfirmButton").getString();
            for(var widget:prompt.children())if(widget instanceof net.minecraft.client.gui.components.Button button
                    && button.active&&backup.equals(button.getMessage().getString())){
                log("BACKUP custom test world "+NAME);button.onPress();return;
            }
        }
        // Let the distant shore finish its generation tasks before unloading the private proof world.
        if(state==95){
            if(ticks==12)Screenshot.grab(mc.gameDirectory,"native-"+NAME+".png",mc.getMainRenderTarget(),s->{});
            if(ticks>=40)end(mc);
            return;
        }
        if(state==96){if(ticks>400)end(mc);return;}
        if(state==5){
            if(foundry!=null){
                try{if(foundry.step(mc,NAME)){log("PASS works "+NAME);end(mc);}}
                catch(Throwable ex){log("FAIL works "+ex);ex.printStackTrace();end(mc);}
                return;
            }
            if(VALLEY&&Boolean.getBoolean("realm.staffproof")){
                try{
                    if(mc.player==null||mc.getSingleplayerServer()==null)return;
                    if(staffPending!=null){
                        if(!staffPending.isDone())return;
                        if(staffPending.join()){log("PASS native staffing "+NAME);go(95);return;}
                        staffPending=null;
                    }
                    var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
                    staffPending=server.submit(()->{
                        var player=server.getPlayerList().getPlayer(id);
                        if(player==null||!NAME.equals(server.getWorldData().getLevelName()))throw new IllegalStateException("staff world");
                        return dev.realm.frontier.city.NativeStaffProof.step(player);
                    });
                }catch(Throwable ex){log("FAIL native staffing "+ex);ex.printStackTrace();end(mc);}
                return;
            }
            if(VALLEY){
                try{if(valley.step(mc,NAME,round==1))go(6);}
                catch(Throwable ex){log("FAIL valley "+ex);ex.printStackTrace();end(mc);}
                return;
            }
            if(deep!=null){
                if(ticks>12){
                    try{
                        if(deep.step(mc,NAME)){
                            log("PASS deep "+DEEP+(Boolean.getBoolean("realm.captain")?" crew return, both cargoes, off-ship owner":" resident construction, launch, helm, route, discharge"));
                            if(Boolean.getBoolean("realm.captain"))go(96);else end(mc);
                        }
                    }catch(Throwable ex){
                        log("FAIL deep "+DEEP+" "+ex);ex.printStackTrace();
                        dev.realm.frontier.fleet.HelmProof.release();if(Boolean.getBoolean("realm.captain"))go(96);else end(mc);
                    }
                }
            }else if(PIER){
                if(ticks>12&&ticks%3==0){
                    try{if(pier.step(mc,NAME,round==1))go(6);}
                    catch(Throwable ex){log("FAIL pier "+ex);ex.printStackTrace();end(mc);}
                }
            }else if(FLEET){
                if(ticks>12){
                    try{if(fleet.step(mc,NAME,round==1))go(6);}
                    catch(Throwable ex){
                        log("FAIL fleet "+ex);ex.printStackTrace();
                        dev.realm.frontier.fleet.HelmProof.release();end(mc);
                    }
                }
            }else if(SHIP){
                if(ticks>8&&ticks%4==0){
                    try{if(ship.step(mc,NAME,round==1))go(6);}
                    catch(Throwable ex){log("FAIL ship "+ex);ex.printStackTrace();end(mc);}
                }
            }else if(LAB||PROVINCE){
                if(ticks>30&&ticks%8==0){
                    try {
                        if(PROVINCE?province.step(mc,NAME,round==1):probe.step(mc,NAME,round==1))go(6);
                    } catch(Throwable ex){log("FAIL integrated play "+ex);ex.printStackTrace();end(mc);}
                }
            }else{
                try{
                    if(!trailDone){
                        if(!trail.step(mc))return;
                        if(lineage==null){go(6);return;}
                        if(trail.mark!=31)throw new AssertionError("survival path incomplete at "+trail.mark);
                        trailDone=true;
                    }else if(lineage.step(mc,NAME,round==1))go(6);
                }
                catch(Throwable ex){log("FAIL survival "+ex);ex.printStackTrace();end(mc);}
            }
            return;
        }
        if(state==0 && mc.screen instanceof TitleScreen && ticks>25){
            mc.options.pauseOnLostFocus=false;
            if(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(NAME)))throw new IllegalStateException();
            log("TITLE "+NAME);
            for(String id:java.util.List.of("create","sable","simulated","aeronautics","offroad","distanthorizons","tectonic","beyond_y","minecolonies"))
                log("MOD "+id+" "+net.neoforged.fml.ModList.get().getModContainerById(id).orElseThrow().getModInfo().getVersion());
            go(1);
            var settings=new LevelSettings(NAME,GameType.SURVIVAL,false,Difficulty.NORMAL,false,new GameRules(),WorldDataConfiguration.DEFAULT);
            if(VALLEY){
                settings=new LevelSettings(NAME,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT);
                settings.gameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
                settings.gameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                settings.gameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
            }
            if(lineage!=null)settings.gameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel(NAME,settings,new WorldOptions(710035L,true,false),
                foundry!=null&&!"district".equals(System.getProperty("realm.foundry"))?reg->dev.realm.frontier.city.CrownMap.sea(reg,reg.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()):WorldPresets::createNormalWorldDimensions,mc.screen);
            return;
        }
        if(state==1&&mc.player!=null&&mc.gameMode!=null&&mc.level!=null&&mc.screen==null&&mc.player.tickCount>30){
            if(VALLEY){go(5);return;}
            var inv=mc.player.getInventory();
            int total=0,slot=-1;
            for(int i=0;i<inv.getContainerSize();i++) if(inv.getItem(i).is(Frontier.FOLIO.get())){total++;slot=i;}
            if(total!=1||slot>=9){log("FAIL folio count="+total+" slot="+slot);end(mc);return;}
            for(String path:new String[]{"folio","memory_crystal","resonance_motor","magic/flow_wand",
                "brew/healing","brew/swiftness","brew/night_vision","brew/fire_resistance",
                "mixing/healing","mixing/swiftness","mixing/night_vision","mixing/fire_resistance"}){
                if(mc.level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(Frontier.ID,path)).isEmpty()){
                    log("FAIL missing recipe "+path);end(mc);return;
                }
            }
            if(mc.level.getMaxBuildHeight()!=1024){log("FAIL height");end(mc);return;}
            log("JOIN "+round+" default"+" survival, 12 recipes, 1 folio");
            if(deep!=null||(!PIER&&(SHIP||FLEET))){go(5);return;}
            inv.selected=slot;
            go(2);mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);
            return;
        }
        if(state==2&&ticks>16&&mc.screen instanceof LedgerScreen screen && mc.gameMode!=null){
            Panel panel=screen.getMenu();
            if(panel.size()<1||panel.containerId==previous)return;
            log("TAB "+tab+" "+screen.getTitle().getString()+" entries="+panel.size()+" first="+panel.icon(0).getHoverName().getString());
            if(round==0)Screenshot.grab(mc.gameDirectory,"frontier-"+tab+".png",mc.getMainRenderTarget(),s->{});
            previous=panel.containerId;
            if(round==0&&++tab<Frontier.TABS.length){
                ticks=0;mc.gameMode.handleInventoryButtonClick(panel.containerId,Panel.MAX+tab);return;
            }
            mc.player.closeContainer();
            go(round==0||LAB||PROVINCE||PIER||lineage!=null?5:3);return;
        }
        if(state==3 && ticks>25){
            if(VALLEY&&round==1){log("PASS valley save/reopen "+NAME);end(mc);return;}
            if(round==1){log(PIER?"PASS pier stages 1/2/3, obstruction, cargo, save/reopen, lu_ying assembly":FLEET?"PASS fleet "+System.getProperty("realm.fleet")+" including save/reopen":SHIP?"PASS schematics -> assembly -> save -> reopen -> propulsion":"PASS fresh survival -> folio -> 6 tabs -> save -> reopen -> folio");end(mc);return;}
            go(4);
            mc.level.disconnect();mc.disconnect();mc.setScreen(new TitleScreen());return;
        }
        if(state==6&&ticks>25)go(3);
        if(state==4 && ticks>25 && mc.screen instanceof TitleScreen){
            go(1);round=1;tab=0;previous=-1;log("REOPEN "+NAME);
            mc.createWorldOpenFlows().openWorld(NAME,()->{log("FAIL reopen");end(mc);});
        }
    }
}
