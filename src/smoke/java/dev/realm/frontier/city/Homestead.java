package dev.realm.frontier.city;

import dev.realm.frontier.Panel;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Optional extension of Trail. Only travel and mining speed are assisted. No terrain preparation or item grants. */
public final class Homestead {
    private CompletableFuture<Boolean> task;
    private UUID player;
    private String world;
    private Item log,plank,slab;
    private BlockPos start,stand,table,centre;
    private int felled,phase;
    private long until;
    private static void need(boolean value,String message){
        if(!value)throw new IllegalStateException(message);
    }
    private static void note(String message){System.out.println("HOMESTEAD "+message);}
    public boolean step(Minecraft mc,String boards,boolean verify){
        if(task!=null){
            if(!task.isDone())return false;
            boolean done=task.join();task=null;
            if(done)return true;
        }
        var server=mc.getSingleplayerServer();
        need(server!=null&&mc.player!=null,"missing integrated server");
        var id=mc.player.getUUID();
        var saves=mc.gameDirectory.toPath().toAbsolutePath().normalize().resolve("saves");
        task=server.submit(()->{
            var name=server.getWorldData().getLevelName();
            need(Boolean.getBoolean("realm.smoke")&&Boolean.getBoolean("realm.homestead")
                &&server.isSingleplayer()&&!server.isPublished()&&server.getPlayerCount()==1
                &&name.startsWith("Proof-")&&name.equals("Proof-"+UUID.fromString(name.substring(6)))
                &&saves.endsWith(Path.of("smoke-game-dev4","saves"))
                &&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(saves.resolve(name)),
                "outside isolated Proof save");
            var p=server.getPlayerList().getPlayer(id);
            need(p!=null&&server.isSingleplayerOwner(p.getGameProfile())&&p.isAlive()&&!p.isFakePlayer()
                &&p.serverLevel()==server.overworld()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL
                &&p.mayBuild(),"requires live survival owner");
            if(player==null){player=id;world=name;}
            need(id.equals(player)&&world.equals(name),"changed player or world");
            return verify?confirm(p):prepare(p,boards);
        });
        return false;
    }
    private static Item item(String path){
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.withDefaultNamespace(path)).orElseThrow();
    }
    private static boolean ground(ServerLevel w,BlockPos b){
        // Short grass and one layer of snow are walkable, and replaceable by normal placement.
        return w.hasChunkAt(b)&&w.getWorldBorder().isWithinBounds(b)
            &&Works.clear(w.getBlockState(b))&&Works.clear(w.getBlockState(b.above()))
            &&w.getBlockState(b.below()).isFaceSturdy(w,b.below(),Direction.UP);
    }
    private static boolean vacant(ServerPlayer p,BlockPos pos){
        // Works.place refuses any live occupant, even a dropped item. The player moves to stand first.
        return p.serverLevel().getEntities(p,new AABB(pos),Entity::isAlive).isEmpty();
    }
    private static void move(ServerPlayer p,BlockPos feet,Direction face){
        need(ground(p.serverLevel(),feet),"unsafe assisted move "+feet);
        note("assisted movement "+p.blockPosition()+" -> "+feet+" facing "+face);
        p.teleportTo(p.serverLevel(),feet.getX()+.5,feet.getY(),feet.getZ()+.5,face.toYRot(),0);
    }
    private Direction access(ServerLevel w,BlockPos trunk){
        if(!w.hasChunkAt(trunk)||!w.getWorldBorder().isWithinBounds(trunk)
            ||w.getBlockState(trunk).getBlock().asItem()!=log||w.getBlockState(trunk.above()).getBlock().asItem()!=log
            ||!w.getBlockState(trunk.below()).isFaceSturdy(w,trunk.below(),Direction.UP))return null;
        for(var d:Direction.Plane.HORIZONTAL)if(ground(w,trunk.relative(d)))return d;
        return null;
    }
    private void harvest(ServerPlayer p){
        var w=p.serverLevel();
        var trunk=BlockPos.findClosestMatch(start,24,10,b->access(w,b)!=null).orElseThrow(
            ()->new IllegalStateException("no reachable pair of "+log+" near "+start)).immutable();
        var side=access(w,trunk);
        move(p,trunk.relative(side),side.getOpposite());
        for(var b:new BlockPos[]{trunk.above(),trunk}){
            need(w.mayInteract(p,b)&&p.canInteractWithBlock(b,0)&&p.gameMode.destroyBlock(b)
                &&w.isEmptyBlock(b),"survival harvest blocked "+b);
            felled++;
        }
        move(p,trunk,side.getOpposite());
        note("survival destroyBlock x2 "+log+" at "+trunk+"; waiting for normal pickup");
        until=w.getGameTime()+70;
    }
    private Direction site(ServerPlayer p,BlockPos b){
        var w=p.serverLevel();
        if(!ground(w,b))return null;
        for(var d:Direction.Plane.HORIZONTAL){
            var work=b.relative(d.getClockWise());
            var town=b.relative(d,2);
            if(ground(w,work)&&ground(w,b.relative(d))&&ground(w,town)
                &&Works.survey(w,town,0,2,p)==null&&vacant(p,work)&&vacant(p,town))return d;
        }
        return null;
    }
    private static Slot slot(ServerPlayer p,Item item){
        for(var s:p.containerMenu.slots)
            if(s.container==p.getInventory()&&s.getContainerSlot()<36&&s.getItem().is(item))return s;
        throw new IllegalStateException("no "+item+" in inventory "+p.getInventory().items);
    }
    // Pick up the actual ingredient stack, put one in a grid cell and return the remainder.
    // The vanilla result slot performs recipe matching, consumption, remainders and advancement awards.
    private static void put(ServerPlayer p,Item ingredient,int... cells){
        var menu=p.containerMenu;
        for(int cell:cells){
            var source=slot(p,ingredient);
            need(menu.getCarried().isEmpty()&&!menu.getSlot(cell).hasItem(),"occupied grid or cursor");
            menu.clicked(source.index,0,ClickType.PICKUP,p);
            menu.clicked(cell,1,ClickType.PICKUP,p);
            if(!menu.getCarried().isEmpty())menu.clicked(source.index,0,ClickType.PICKUP,p);
            need(menu.getCarried().isEmpty()&&menu.getSlot(cell).getItem().is(ingredient)
                &&menu.getSlot(cell).getItem().getCount()==1,"ingredient "+ingredient+" at "+cell);
        }
    }
    private static void craft(ServerPlayer p,Item expected,int amount){
        var menu=p.containerMenu;
        var result=menu.getSlot(0).getItem();
        need(result.is(expected)&&result.getCount()==amount,"expected "+expected+" x"+amount+", got "+result);
        int before=p.getInventory().countItem(expected);
        menu.clicked(0,0,ClickType.QUICK_MOVE,p);
        need(p.getInventory().countItem(expected)==before+amount&&menu.getCarried().isEmpty(),"craft "+expected);
        menu.broadcastChanges();
        note("vanilla crafted "+expected+" x"+amount);
    }
    private void workbench(ServerPlayer p){
        var w=p.serverLevel();var inv=p.getInventory();
        stand=BlockPos.findClosestMatch(start,22,10,b->site(p,b)!=null).orElseThrow(
            ()->new IllegalStateException("no loaded natural building site near "+start)).immutable();
        var face=site(p,stand);
        table=stand.relative(face.getClockWise());centre=stand.relative(face,2);
        move(p,stand,face);
        var work=slot(p,Items.CRAFTING_TABLE);
        int hotbar=inv.selected;
        boolean swap=work.getContainerSlot()!=hotbar;
        if(swap)p.inventoryMenu.clicked(work.index,hotbar,ClickType.SWAP,p);
        var hand=InteractionHand.MAIN_HAND;
        need(p.getMainHandItem().is(Items.CRAFTING_TABLE)&&p.canInteractWithBlock(table.below(),0),"table reach");
        p.gameMode.useItemOn(p,w,p.getMainHandItem(),hand,
            new BlockHitResult(Vec3.atBottomCenterOf(table),Direction.UP,table.below(),false));
        need(w.getBlockState(table).is(Blocks.CRAFTING_TABLE)&&p.getMainHandItem().isEmpty(),"place table "+table);
        if(swap)p.inventoryMenu.clicked(work.index,hotbar,ClickType.SWAP,p);
        p.inventoryMenu.broadcastChanges();
        note("placed table "+table+"; natural site "+centre);
    }
    private boolean prepare(ServerPlayer p,String boards){
        var w=p.serverLevel();var inv=p.getInventory();
        if(phase==0){
            if(p.containerMenu!=p.inventoryMenu)return false;
            need(boards.endsWith("_planks")&&City.home(p).isEmpty()&&inv.countItem(Items.BARREL)==0,"unexpected start");
            start=p.blockPosition();log=item(boards.replace("_planks","_log"));plank=item(boards);
            slab=item(boards.replace("_planks","_slab"));
            need(inv.countItem(log)==0&&inv.countItem(Items.CRAFTING_TABLE)==0,"unexpected starting timber or workbench");
            note("begin "+world+" player="+player+" at "+start+"; assisted movement and accelerated survival mining");
            phase=1;
        }
        if(phase==1){
            if(inv.countItem(log)<felled){
                need(w.getGameTime()<until,"pickup timeout "+inv.countItem(log)+"/"+felled+" at "+p.blockPosition());
                return false;
            }
            if(felled<4){harvest(p);return false;}
            need(inv.countItem(log)==4&&p.containerMenu==p.inventoryMenu,"expected four picked-up logs");
            note("picked up 4 "+log);
            for(int i=0;i<4;i++){put(p,log,1);craft(p,plank,4);}
            put(p,plank,1,2,3,4);craft(p,Items.CRAFTING_TABLE,1);
            workbench(p);
            phase=2;until=w.getGameTime()+5;return false;
        }
        if(w.getGameTime()<until)return false;
        need(p.blockPosition().equals(stand)&&stand.relative(p.getDirection(),2).equals(centre),"lost building position");
        var side=Direction.fromDelta(stand.getX()-table.getX(),0,stand.getZ()-table.getZ());
        p.gameMode.useItemOn(p,w,p.getMainHandItem(),InteractionHand.MAIN_HAND,
            new BlockHitResult(table.getCenter().relative(side,.5),side,table,false));
        need(p.containerMenu instanceof CraftingMenu,"open placed crafting table");
        put(p,plank,1,2,3);craft(p,slab,6);
        put(p,plank,1,3,4,6,7,9);put(p,slab,2,8);craft(p,Items.BARREL,1);
        p.closeContainer();
        need(inv.countItem(Items.BARREL)==1&&Works.survey(w,centre,0,2,p)==null&&vacant(p,centre),
            "barrel or site changed at "+centre);
        note("1 barrel in inventory, awaiting client folio > city > found at "+centre);
        return true;
    }
    private boolean confirm(ServerPlayer p){
        var w=p.serverLevel();var book=TownBook.get(p.server);
        need(p.containerMenu instanceof Panel,"client city menu closed");
        if(book.towns.isEmpty())return false;
        need(book.towns.size()==1&&City.home(p).filter(centre::equals).isPresent(),"registered town at wrong position");
        var town=book.towns.values().iterator().next();
        var summary=((Panel)p.containerMenu).icon(0);
        need(summary.is(Items.BARREL)&&summary.getHoverName().getString().startsWith(town.name+" · "),
            "city page did not refresh to the registered town");
        var depot=Works.depot(w,town);
        need(town.owner.equals(player)&&book.towns.get(town.seal)==town&&depot!=null&&depot.isEmpty()
            &&depot.getBlockPos().equals(centre)&&w.getBlockState(centre).is(Blocks.BARREL)
            &&p.getInventory().countItem(Items.BARREL)==0,"depot seal, stock or barrel debit");
        note("PASS survival timber x4 -> table -> slabs -> barrel 1->0 -> client charter; sealed empty depot "
            +centre+" in "+world+" (assisted movement, accelerated mining)");
        return true;
    }
}
