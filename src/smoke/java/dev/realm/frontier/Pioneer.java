package dev.realm.frontier;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;

/** This driver only uses client controls for walking, breaking, pickup and crafting.
 * Only a marked, single-player survival proof can be resumed. No player-world fallback. */
final class Pioneer {
    private Minecraft mc;
    private net.minecraft.client.player.LocalPlayer p;
    private net.minecraft.client.multiplayer.ClientLevel w;
    private int time,age,failed,lastLogCount,stamp;
    private boolean started;
    private String world,stage="wood";
    private BlockPos goal,block,root,prev;
    private final Set<BlockPos> avoid=new HashSet<>();
    private int noMove;
    private void log(String msg){System.out.println("PIONEER t="+(w==null?0:w.getGameTime())+" "+msg);}
    private void photo(String tag){
        String file="pioneer-"+w.getGameTime()+"-"+tag+".png";
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),s->{});
        log("PHOTO "+file);
    }
    private void guard(boolean fresh) throws IOException {
        var srv=mc.getSingleplayerServer();
        var dir=srv.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var id=dir.resolve(".realm-survival-test");
        if(!world.matches("Proof-[0-9a-f-]{36}")||!dir.endsWith(Path.of("smoke-game-dev4","saves",world))||
            !dir.toRealPath().equals(mc.gameDirectory.toPath().toRealPath().resolve("saves").resolve(world))||
            !srv.isSingleplayer()||srv.isPublished()||srv.getPlayerCount()!=1||!srv.getWorldData().getLevelName().equals(world)
            ||srv.getWorldData().isAllowCommands()||p.isCreative()||p.isSpectator()||mc.gameMode.getPlayerMode()!=GameType.SURVIVAL
            ||srv.getWorldData().getDifficulty()!=net.minecraft.world.Difficulty.NORMAL)throw new AssertionError("wrong world or game mode");
        if(fresh&&!started)Files.writeString(id,world,StandardOpenOption.CREATE_NEW);
        if(!Files.isRegularFile(id,LinkOption.NOFOLLOW_LINKS)||!Files.readString(id).equals(world))throw new AssertionError("unmarked");
    }
    private void stop(){
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyAttack.setDown(false);mc.options.keyUse.setDown(false);
    }
    private void face(Vec3 at){
        Vec3 d=at.subtract(p.getEyePosition());
        p.setYRot((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
        p.setXRot((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
    }
    private boolean free(BlockPos at){
        var s=w.getBlockState(at);
        return s.getCollisionShape(w,at).isEmpty()&&s.getFluidState().isEmpty()&&!s.is(Blocks.SWEET_BERRY_BUSH)&&!s.is(Blocks.POWDER_SNOW);
    }
    private boolean walkable(BlockPos at){
        var s=w.getBlockState(at.below());
        return w.hasChunkAt(at)&&free(at)&&free(at.above())&&!s.is(Blocks.MAGMA_BLOCK)
            &&(s.isFaceSturdy(w,at.below(),Direction.UP)||s.is(BlockTags.LEAVES));
    }
    private boolean nearby(BlockPos b,double distance){return b.getCenter().distanceToSqr(p.getEyePosition())<distance*distance;}
    private boolean visible(BlockPos at,BlockPos from){
        var eye=from==null?p.getEyePosition():Vec3.atBottomCenterOf(from).add(0,1.62,0);
        var hit=w.clip(new ClipContext(eye,at.getCenter(),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(at);
    }
    private record Route(BlockPos step,BlockPos end){}
    private Route search(Predicate<BlockPos> ok,int limit){
        BlockPos here=p.blockPosition();
        if(ok.test(here))return new Route(here,here);
        Set<BlockPos> visited=new HashSet<>();visited.add(here);
        var queue=new ArrayDeque<Route>();queue.add(new Route(here,here));
        while(!queue.isEmpty()&&visited.size()<limit){
            var r=queue.remove();var pos=r.end;
            for(var d:Direction.Plane.HORIZONTAL){
                var b=pos.relative(d);
                for(int dy:new int[]{0,1,-1,-2}){
                    var next=b.above(dy);
                    if(visited.contains(next)||!walkable(next)||(dy>0&&!free(pos.above(2)))||
                        (dy<0&&(!free(b.above())||!free(b)||(dy< -1&&!free(b.below())))))continue;
                    if(!visited.add(next))continue;
                    var s=new Route(pos.equals(here)?next:r.step,next);
                    if(ok.test(next))return s;
                    queue.add(s);break;
                }
            }
        }
        return null;
    }
    private BlockPos nav;
    private boolean move(BlockPos end){
        if(end==null)return false;
        if(!p.blockPosition().equals(prev)){noMove=0;prev=p.blockPosition();}
        else if(++noMove>80){log("WALK stuck "+prev+" -> "+end);noMove=0;return false;}
        if(nav==null||p.blockPosition().equals(nav)||age%10==0||nav.distSqr(p.blockPosition())>4){
            var r=search(end::equals,4000);
            if(r==null)return false;
            nav=r.step;
        }
        face(Vec3.atBottomCenterOf(nav).add(0,1.4,0));
        mc.options.keyUp.setDown(true);
        mc.options.keyJump.setDown(nav.getY()>p.getY()+.3||p.horizontalCollision);
        return true;
    }
    private int count(Predicate<ItemStack> filter){
        int n=0;
        for(var s:p.getInventory().items)if(filter.test(s))n+=s.getCount();
        return n;
    }
    private int hot(Predicate<ItemStack> filter){
        for(int i=0;i<9;i++)if(filter.test(p.getInventory().getItem(i)))return i;
        return -1;
    }
    private int wood(){return count(s->s.is(ItemTags.LOGS));}
    private void state(String s){
        stop();age=0;noMove=0;nav=null;stage=s;goal=null;block=null;
        log("STEP "+s+" pos="+p.blockPosition()+" logs="+wood()+" hp="+p.getHealth()+" food="+p.getFoodData().getFoodLevel());
    }
    private boolean woodBlock(BlockPos b){
        return w.getBlockState(b).is(Blocks.SPRUCE_LOG)&&!avoid.contains(b);
    }
    private boolean tree(){
        if(root!=null){
            for(int i=0;i<=6;i++){
                var b=root.above(i);
                if(woodBlock(b)&&nearby(b,4.32)&&visible(b,null)){block=b;return true;}
            }
        }
        var r=search(at->{
            for(var d:Direction.Plane.HORIZONTAL){
                var b=at.relative(d);
                if(woodBlock(b)&&woodBlock(b.above())&&!w.getBlockState(b.below()).is(BlockTags.LOGS)){
                    root=b;block=b.above();return true;
                }
            }
            return false;
        },4600);
        if(r==null)return false;
        goal=r.end;
        log("TREE "+root+" stand="+goal+" kind="+w.getBlockState(block));return true;
    }
    private boolean dig(BlockPos target){
        if(age==80)log("HOLD pressed="+mc.options.keyAttack.isDown()+" focus="+mc.mouseHandler.isMouseGrabbed()+" hitting="+mc.gameMode.isDestroying()+" target="+target);
        if(w.getBlockState(target).isAir())return true;
        if(!nearby(target,4.45)||!visible(target,null))return false;
        face(target.getCenter());
        if(mc.hitResult instanceof BlockHitResult h&&h.getBlockPos().equals(target)&&h.getType()==HitResult.Type.BLOCK){
            mc.options.keyAttack.setDown(true);
            if(!mc.gameMode.isDestroying())mc.gameMode.startDestroyBlock(target,h.getDirection());
        }
        return false;
    }
    private boolean fell(){
        if(block==null){
            if(!tree())return finish("NO TREE IN WALKING RANGE");
            age=0;
        }
        if(!woodBlock(block)){
            log("FELLED "+block);
            goal=block;block=null;age=0;nav=null;stop();stage="collect";return false;
        }
        if(age>240){log("SKIP "+block);avoid.add(root);root=null;block=null;stop();nav=null;++failed;return false;}
        if(!visible(block,null)||!nearby(block,4.30)){
            if(goal==null||goal.equals(p.blockPosition())||!move(goal)){
                var r=search(at->at.distSqr(block)<11&&visible(block,at),2200);
                if(r==null){age=241;return false;}goal=r.end;nav=null;
            }
            return false;
        }
        if(p.position().subtract(block.getCenter()).horizontalDistance()>1.48&&goal!=null&&!goal.equals(p.blockPosition())&&move(goal))return false;
        int hand=hot(ItemStack::isEmpty);if(hand>=0)p.getInventory().selected=hand;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);dig(block);if(age==28||age==65||age==140)photo("chop");
        return false;
    }
    private boolean collect(){
        var drops=w.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(7),e->e.isAlive()&&e.getItem().is(ItemTags.LOGS));
        if(wood()>lastLogCount||age>90){
            if(wood()>lastLogCount){log("PICKUP "+wood()+" "+p.getInventory().items.stream().filter(s->s.is(ItemTags.LOGS)).toList());if(wood()==1)photo("first");}
            lastLogCount=wood();state("wood");return false;
        }
        if(!drops.isEmpty()){
            var drop=drops.getFirst();
            if(p.position().subtract(drop.position()).horizontalDistance()>.6){
                var target=drop.blockPosition();
                if(walkable(target))move(target);
                else{face(drop.position());mc.options.keyUp.setDown(true);mc.options.keyJump.setDown(p.horizontalCollision);}
            }else stop();
        }
        return false;
    }
    private BlockPos bench;
    private int wait;
    private Item expectation;
    private static Item item(String id){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));}
    private void click(int slot,int button,ClickType action){
        mc.gameMode.handleInventoryMouseClick(p.containerMenu.containerId,slot,button,action,p);
    }
    private void click(int slot){click(slot,0,ClickType.PICKUP);}
    private boolean choose(Item item){
        int i=hot(s->s.is(item));
        if(i>=0){p.getInventory().selected=i;return true;}
        var m=p.inventoryMenu;
        if(p.containerMenu==m)for(int j=9;j<36;j++)if(m.getSlot(j).getItem().is(item)){
            click(j,6,ClickType.SWAP);return false;
        }
        return false;
    }
    private int countItem(Item item){return p.getInventory().countItem(item);}
    private void make(Item output,String pattern,Item... ingredients){
        var m=p.containerMenu;
        int side=m==p.inventoryMenu?2:3;
        if(pattern.length()!=side*side)throw new IllegalArgumentException(pattern);
        log("RECIPE "+output+" "+pattern);
        for(int a=0;a<pattern.length();a++){
            int idx=pattern.charAt(a)-'1';if(idx<0)continue;
            Item in=ingredients[idx];
            int slot=-1;
            for(int j=side==2?9:10;j<(side==2?45:46);j++){
                if(m.getSlot(j).getItem().is(in)){slot=j;break;}
            }
            if(slot<0)throw new AssertionError("missing "+in+" for "+output);
            click(slot);click(a+1,1,ClickType.PICKUP);
            if(!m.getCarried().isEmpty())click(slot);
        }
        expectation=output;wait=0;
    }
    private boolean crafting(){
        if(expectation==null)return false;
        var m=p.containerMenu;
        if(++wait<5)return true;
        if(wait>65)throw new AssertionError("failed recipe "+expectation+" output "+m.getSlot(0).getItem());
        if(m.getSlot(0).getItem().is(expectation)){
            if(expectation==Items.CRAFTING_TABLE||expectation==Items.WOODEN_PICKAXE||expectation==hallItem||expectation==builderItem)photo("recipe-"+expectation.toString().split(":")[1]);
            log("CRAFT "+m.getSlot(0).getItem());
            click(0,0,ClickType.QUICK_MOVE);
            for(int j=1;j<=(m==p.inventoryMenu?4:9);j++)
                if(m.getSlot(j).hasItem())click(j,0,ClickType.QUICK_MOVE);
            expectation=null;age=0;
        }
        return true;
    }
    private final Item plank=Items.SPRUCE_PLANKS;
    private Item hallItem,builderItem,tool;
    private boolean benchOpen(){
        if(p.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu)return true;
        if(p.containerMenu!=p.inventoryMenu)return false;
        if(bench==null||!w.getBlockState(bench).is(Blocks.CRAFTING_TABLE)){
            if(bench==null||age%40==1)bench=BlockPos.findClosestMatch(p.blockPosition(),18,8,b->w.getBlockState(b).is(Blocks.CRAFTING_TABLE)).map(BlockPos::immutable).orElse(null);
            if(bench==null){
                if(countItem(Items.CRAFTING_TABLE)==0){
                    if(countItem(plank)<4)make(plank,"1000",Items.SPRUCE_LOG);
                    else make(Items.CRAFTING_TABLE,"1111",plank);
                    return false;
                }
                if(!choose(Items.CRAFTING_TABLE))return false;
                for(var d:Direction.Plane.HORIZONTAL){
                    var at=p.blockPosition().relative(d,2);
                    if(!walkable(at)||!w.getBlockState(at).isAir()||!visible(at.below(),null))continue;
                    var hit=w.clip(new ClipContext(p.getEyePosition(),at.below().getCenter(),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
                    if(hit.getDirection()!=Direction.UP)continue;
                    face(hit.getLocation());mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
                    log("PLACE bench "+at);bench=at;age=0;return false;
                }
                if(age%20==0)log("need space for bench");
                return false;
            }
            return false;
        }
        if(!nearby(bench,4)||!visible(bench,null)){
            if(goal==null||!walkable(goal)||goal.equals(p.blockPosition())){
                var r=search(at->at.distSqr(bench)<9&&visible(bench,at),5200);
                if(r==null)throw new AssertionError("cannot reach table at "+bench);
                nav=null;goal=r.end;
            }
            move(goal);return false;
        }
        stop();face(bench.getCenter());
        if(age%6==0){
            var hit=w.clip(new ClipContext(p.getEyePosition(),bench.getCenter(),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
            mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
        }
        return false;
    }
    private boolean goods(){
        if(crafting()||age<5)return false;
        if(age>560)return finish("workbench blocked");
        if(countItem(Items.SPRUCE_LOG)>0&&countItem(plank)<52&&p.containerMenu==p.inventoryMenu){
            make(plank,"1000",Items.SPRUCE_LOG);return false;
        }
        if(!benchOpen()||age<6)return false;
        if(countItem(Items.STICK)<8&&countItem(tool)==0)make(Items.STICK,"100100000",plank);
        else if(countItem(Items.WOODEN_PICKAXE)==0&&countItem(Items.COBBLESTONE)<8)make(Items.WOODEN_PICKAXE,"111020020",plank,Items.STICK);
        else if(countItem(Items.COBBLESTONE)<8&&countItem(tool)==0){
            p.closeContainer();state("quarry");
        }else if(countItem(tool)==0)make(tool,"001020200",Items.COBBLESTONE,Items.STICK);
        else if(countItem(hallItem)==0){
            if(countItem(tool)<2)make(tool,"001020200",Items.COBBLESTONE,Items.STICK);
            else make(hallItem,"121121111",plank,tool);
        }else if(countItem(builderItem)==0){
            if(countItem(Items.SPRUCE_DOOR)==0)make(Items.SPRUCE_DOOR,"110110110",plank);
            else make(builderItem,"121131111",plank,tool,Items.SPRUCE_DOOR);
        }else{p.closeContainer();state("found");}
        return false;
    }
    private int dropWait,rockCount;
    private boolean stone(){
        if(countItem(Items.COBBLESTONE)>=8){stop();state("craft");return false;}
        if(!choose(Items.WOODEN_PICKAXE))return age>50&&finish("pick unavailable");
        if(dropWait>0){
            stop();dropWait--;
            var drops=w.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(5),e->e.isAlive()&&e.getItem().is(Items.COBBLESTONE));
            if(countItem(Items.COBBLESTONE)>rockCount||dropWait==0){
                log("COBBLE "+countItem(Items.COBBLESTONE));block=null;goal=null;age=0;nav=null;dropWait=0;return false;
            }
            if(!drops.isEmpty()){
                var at=drops.getFirst().blockPosition();
                if(walkable(at)&&!p.blockPosition().equals(at))move(at);
            }
            return false;
        }
        if(block!=null&&free(block)){
            stop();photo("mined");dropWait=35;return false;
        }
        if(age>350){stop();return finish("quarry obstructed "+block);}
        if(block==null){
            var r=search(at->{
                for(var dir:Direction.Plane.HORIZONTAL)for(int i:new int[]{0,1,-1}){
                    var b=at.relative(dir).above(i);
                    if(w.getBlockState(b).is(Blocks.STONE)&&visible(b,at)&&(i>=0||walkable(b)&&!free(b.below(2)))){
                        block=b;return true;
                    }
                }
                return false;
            },3800);
            if(r==null)return finish("need mine");
            rockCount=countItem(Items.COBBLESTONE);goal=r.end;nav=null;
            log("STONE "+block+" from "+goal);
        }
        if(!nearby(block,3.25)||!visible(block,null)||p.blockPosition().distSqr(goal)>1){
            mc.options.keyAttack.setDown(false);
            if(!move(goal))return finish("quarry path");return false;
        }
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        dig(block);return false;
    }
    private boolean finish(String reason){
        stop();photo("stop");log("CHECKPOINT "+reason+" pos="+p.blockPosition()+" held="+p.getInventory().items.stream().filter(s->!s.isEmpty()).toList());return true;
    }
    boolean tick(Minecraft game,String name,boolean fresh) throws IOException{
        mc=game;p=mc.player;w=mc.level;world=name;
        if(!fresh&&mc.screen instanceof BackupConfirmScreen prompt){
            var label=Component.translatable("selectWorld.backupJoinConfirmButton").getString();
            for(var widget:prompt.children())if(widget instanceof Button b&&b.active&&b.getMessage().getString().equals(label)){b.onPress();break;}
            return false;
        }
        if(p==null||w==null||mc.gameMode==null||mc.getSingleplayerServer()==null||p.tickCount<65)return false;
        if(!started||++time%100==0)guard(fresh);
        if(!started){
            hallItem=item("minecolonies:blockhuttownhall");builderItem=item("minecolonies:blockhutbuilder");tool=item("structurize:sceptergold");
            started=true;lastLogCount=wood();photo("forest");log("WORLD "+world+" seed=710035 NORMAL SURVIVAL no-cheats fresh="+fresh+" pos="+p.blockPosition()+" held="+p.getInventory().items.stream().filter(s->!s.isEmpty()).toList());
        }
        if(!p.isAlive())return finish("DEAD");
        if(mc.screen!=null&&!(p.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu))return false;
        if(++age%180==0)log("STATE "+stage+" age="+age+" goal="+goal+" block="+block+" pos="+p.blockPosition());
        if(failed>2||time>9700)return finish("walk budget");
        if(stage.equals("collect"))return collect();
        if(stage.equals("craft"))return goods();
        if(stage.equals("quarry"))return stone();
        if(stage.equals("found"))return finish("READY TO FOUND");
        if(countItem(Items.SPRUCE_LOG)*4+countItem(plank)>=80||countItem(Items.WOODEN_PICKAXE)>0||countItem(hallItem)>0){state("craft");return false;}
        return fell();
    }
}
