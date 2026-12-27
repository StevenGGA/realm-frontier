package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import dev.realm.frontier.magic.Lineage;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * Run after the real Trail, in its disposable integrated world only. The spell must be the
 * player's own. Supplies, ground preparation and movement below are explicit smoke fixtures.
 */
public final class SchoolProof {
    private SchoolProof(){}
    private record Witness(String world,UUID town,UUID pupil,String spell,int tile,long start,
                           int cycle,WeakReference<Town> previous) {}
    private static Witness witness;
    private static void require(boolean yes,String reason){
        if(!yes)throw new AssertionError("SchoolProof: "+reason);
    }
    private static String isolated(ServerPlayer p){
        var server=p.server;
        require(server.isSameThread(),"call on server thread");
        String name=server.getWorldData().getLevelName();
        require(Boolean.getBoolean("realm.smoke")&&server.isSingleplayer()&&!server.isPublished()
            &&server.getPlayerCount()==1&&server.isSingleplayerOwner(p.getGameProfile())
            &&name.matches("Proof-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
            &&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .endsWith(Path.of("smoke-game-dev4","saves",name))
            &&p.serverLevel()==server.overworld()&&p.isAlive()&&!p.isSpectator()&&p.mayBuild(),"private smoke owner only");
        return name;
    }
    private static void stand(ServerPlayer p,BlockPos feet){
        p.teleportTo(p.serverLevel(),feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,0);
        p.fallDistance=0;
    }
    private static void levelCell(ServerLevel w,BlockPos feet,int height){
        require(w.hasChunkAt(feet)&&!w.isOutsideBuildHeight(feet.above(height))&&Works.free(w,feet),"unavailable fixture "+feet);
        for(int y=-1;y<height;y++)require(w.getBlockEntity(feet.above(y))==null,"fixture overlaps block entity");
        for(int y=height-1;y>=0;y--){
            BlockPos pos=feet.above(y);
            if(!w.isEmptyBlock(pos))w.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
        }
        w.setBlock(feet.below(),Blocks.COBBLESTONE.defaultBlockState(),2);
    }
    private static Town town(ServerPlayer p,TownBook ledger){
        var level=p.serverLevel();
        if(ledger.towns.isEmpty()){
            // Trail can run without Homestead. Use the same charter callback and barrel debit.
            BlockPos centre=p.blockPosition().above(7);
            levelCell(level,centre,3);
            levelCell(level,centre.west().south(),3);
            stand(p,centre.west().south());
            var inv=p.getInventory();
            int slot=inv.getFreeSlot(),before=Works.stock(inv,Items.BARREL);
            require(slot>=0&&slot<inv.items.size()&&inv.getItem(slot).isEmpty(),"barrel slot");
            inv.setItem(slot,new ItemStack(Items.BARREL));
            try{
                var found=City.class.getDeclaredMethod("found",ServerPlayer.class,BlockPos.class,Town.class);
                found.setAccessible(true);
                found.invoke(null,p,centre,null);
            }catch(ReflectiveOperationException ex){throw new AssertionError("SchoolProof: charter",ex);}
            require(Works.stock(inv,Items.BARREL)==before,"charter not paid");
        }
        require(ledger.towns.size()==1,"expected one fresh charter");
        Town t=ledger.towns.values().iterator().next();
        require(t.owner.equals(p.getUUID())&&t.stride==17&&t.people.isEmpty()&&t.plots.isEmpty()&&!t.camp
            &&City.local(p,t)&&level.isPositionEntityTicking(t.centre),"expected Trail or Homestead empty charter");
        return t;
    }

    private static Person student(ServerPlayer p,Town town,BarrelBlockEntity box){
        var w=p.serverLevel();
        BlockPos centre=town.centre,stand=centre.west().south();
        for(var pos:List.of(stand,centre.south(),centre.east(),Works.campHead(town)))levelCell(w,pos,3);
        stand(p,stand);
        box.setItem(0,new ItemStack(Items.WHITE_BED));
        box.setItem(1,new ItemStack(Items.BREAD,3));
        box.setChanged();
        String result=Works.shelter(p,town);
        require(Works.campReady(w,town)&&Works.stock(box,Items.BREAD)==3&&Works.stock(box,Items.WHITE_BED)==0,"shelter "+result);
        result=Residents.arrive(w,town,null);
        require(result==null&&town.people.size()==1&&box.isEmpty(),"settler "+result);
        var person=town.people.values().iterator().next();
        var pupil=Residents.present(w,town,person);
        require(pupil!=null&&p.distanceToSqr(pupil)<=36&&p.hasLineOfSight(pupil),"pupil not visible or not ticking");
        return person;
    }

    private static int shopSite(ServerPlayer p,Town t){
        var w=p.serverLevel();
        // Prefer the nearest clear, already ticking parcel. Only stage one needs a level pad.
        for(int tile:new int[]{7,11,13,17}){
            var at=t.origin(tile).above(6);
            if(!w.isPositionEntityTicking(at)||!w.hasChunksAt(at.offset(-8,0,-8),at.offset(8,0,8))
                ||w.isOutsideBuildHeight(at.above(15)))continue;
            AABB volume=AABB.encapsulatingFullBlocks(at.offset(-8,-1,-8),at.offset(8,14,8));
            if(!w.getEntities((Entity)null,volume,Entity::isAlive).isEmpty())continue;
            boolean clear=true;
            for(var pos:BlockPos.betweenClosed(at.offset(-8,-1,-8),at.offset(8,14,8))){
                if(w.getBlockEntity(pos)!=null){clear=false;break;}
            }
            if(!clear)continue;
            for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)levelCell(w,at.offset(x,0,z),15);
            return tile;
        }
        throw new AssertionError("SchoolProof: no free ticking parcel");
    }

    private static void supply(BarrelBlockEntity box,Map<Item,Integer> bill){
        int slot=0;
        for(var e:bill.entrySet()){
            for(int left=e.getValue();left>0;){
                int n=Math.min(left,e.getKey().getDefaultMaxStackSize());
                while(slot<box.getContainerSize()&&!box.getItem(slot).isEmpty())slot++;
                require(slot<box.getContainerSize(),"fixture overflow");
                box.setItem(slot++,new ItemStack(e.getKey(),n));left-=n;
            }
        }
        box.setChanged();
    }
    private static void ink(BarrelBlockEntity box,int count){
        require(Works.stock(box,Lineage.INK.get())==count&&Works.stock(box,Items.INK_SAC)==0
            &&Works.stock(box,Items.COPPER_INGOT)==0&&Works.stock(box,Items.LAPIS_LAZULI)==0,"wrong payment or ink yield; expected "+count);
    }

    public static void prepare(ServerPlayer p){
        String world=isolated(p);
        require(witness==null,"fixture already prepared");
        var pattern=Lineage.selected(p);
        require(pattern!=null&&Lineage.valid(pattern.code()),"Trail's selected spell required");
        var w=p.serverLevel();var ledger=TownBook.get(p.server);
        Town t=town(p,ledger);
        var box=Works.depot(w,t);
        require(box!=null&&box.isEmpty(),"expected untouched depot");
        Person student=student(p,t,box);
        require(Apprentices.schoolPower(p)==0&&Apprentices.stage(p,t,student).equals("尚未拜师"),"unexpected existing school");
        Apprentices.teach(p,t,student,null,pattern,null);
        String status=Apprentices.stage(p,t,student);
        require(status.equals(pattern.title()+" · 初习 1/12")&&Apprentices.schoolPower(p)==1,"lesson rejected: "+status);
        System.out.println("REALM_SCHOOL PASS lesson pupil="+student.id+" stage="+status+" schoolPower=1 (assisted settlement)");

        int tile=shopSite(p,t);
        Plot plot=Works.reserve(w,t,tile,Zone.MILL,p);
        require(plot!=null&&plot.rise==6,"mill reservation: "+Works.survey(w,t,tile,Zone.MILL,p));
        var front=Direction.from2DDataValue(plot.quarterTurns);
        stand(p,t.spot(tile).relative(front,6).relative(front.getClockWise(),2));
        supply(box,Works.plan(t,tile,Zone.MILL).cost());
        String message=Residents.operate(w,t,tile,Job.BUILD,p);
        require(message==null&&box.isEmpty()&&Works.intact(w,t,tile,Zone.MILL),"build "+message);
        supply(box,Map.of(Items.CAULDRON,1));
        var house=TownShops.House.ALCHEMY;
        message=TownShops.install(p,t,tile,plot,house);
        require(plot.house==house&&box.isEmpty()&&Works.intact(w,t,tile,Zone.MILL)
            &&w.getBlockState(TownShops.bench(t,tile,plot)).is(Blocks.CAULDRON),"install "+message);

        var recipe=TownShops.Recipe.INK;
        require(recipe.enabled(),"star ink not registered");
        supply(box,Map.of(Items.INK_SAC,1,Items.COPPER_INGOT,1,Items.LAPIS_LAZULI,1));
        message=TownShops.submit(p,t,tile,plot,recipe,1,null);
        ink(box,3);
        require(plot.nextUse>w.getGameTime()&&plot.order==null,"owner batch "+message);
        // Deliberately end only the manual workstation cooldown, not the commission clock.
        plot.nextUse=w.getGameTime();
        supply(box,Map.of(Items.INK_SAC,4,Items.COPPER_INGOT,4,Items.LAPIS_LAZULI,4));
        message=TownShops.submit(p,t,tile,plot,recipe,4,student);
        var order=plot.order;
        require(order!=null&&order.worker.equals(student.id)&&order.start<0&&order.done==0,"prepay "+message);
        ink(box,3);
        var pupil=Residents.present(w,t,student);
        require(pupil!=null,"pupil unloaded");
        BlockPos gate=t.spot(tile).relative(front,3).above();
        pupil.moveTo(gate.getX()+.5,gate.getY(),gate.getZ()+.5,0,0);
        long now=w.getGameTime();
        require(TownShops.work(w,t,student,pupil,now)&&order.start==now&&order.done==0,"resident arrival");
        ledger.setDirty();
        witness=new Witness(world,t.seal,student.id,pattern.title(),tile,now,order.cycle,new WeakReference<>(t));
        System.out.println("REALM_SCHOOL PASS paid alchemy counter, 3 star ink + 4 prepaid batches started (assisted terrain, supplies, movement, owner cooldown)");
    }

    public static void reload(ServerPlayer p){
        String world=isolated(p);
        var expected=witness;
        require(expected!=null&&world.equals(expected.world),"different run");
        Town t=TownBook.get(p.server).towns.get(expected.town);
        require(t!=null&&t!=expected.previous.get()&&t.owner.equals(p.getUUID()),"expected a reloaded own town");
        Person pupil=t.people.get(expected.pupil);
        require(pupil!=null&&Residents.present(p.serverLevel(),t,pupil)!=null,"same settler must be loaded");
        String status=Apprentices.stage(p,t,pupil);
        int power=Apprentices.schoolPower(p);
        require(status.startsWith(expected.spell+" · ")&&power>=1&&power<=3,"lesson lost "+status+" power="+power);
        Plot plot=t.plots.get(expected.tile);
        var box=Works.depot(p.serverLevel(),t);
        require(plot!=null&&plot.house==TownShops.House.ALCHEMY&&box!=null
            &&Works.intact(p.serverLevel(),t,expected.tile,Zone.MILL),"missing alchemy site or depot");
        var order=plot.order;
        long elapsed=p.serverLevel().getGameTime()-expected.start;
        require(elapsed>=0,"clock rewound");
        if(order!=null){
            require(!order.cancelled&&order.worker.equals(pupil.id)&&order.recipe==TownShops.Recipe.INK
                &&order.start==expected.start&&order.cycle==expected.cycle&&order.batches==4
                &&order.done<=elapsed/expected.cycle&&order.done>=Math.min(4,Math.max(0,elapsed-20)/expected.cycle)
                &&pupil.trades.getOrDefault(plot.house,0)==order.done,"commission mismatch");
            ink(box,3);
        }else{
            require(elapsed>=4L*expected.cycle&&pupil.trades.getOrDefault(plot.house,0)==4,"premature completion");
            ink(box,15);
        }
        System.out.println("REALM_SCHOOL PASS reload pupil="+pupil.id+" stage="+status+" schoolPower="+power+
            " starInk="+Works.stock(box,Lineage.INK.get())+" batches="+(order==null?4:order.done)+"/4");
    }
}
