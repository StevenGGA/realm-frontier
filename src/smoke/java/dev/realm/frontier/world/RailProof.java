package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;

/** Fresh diagnostic platform only. Synthetic proximity for docks, real vanilla vehicles, blocks and tick handler. */
public final class RailProof {
    private RailProof(){}
    private static final UUID[] ids=new UUID[3];
    private static long started;
    private static void require(boolean pass,String message){
        if(!pass)throw new AssertionError("RailProof "+message);
    }
    private static Dock dock(ServerPlayer p,BlockPos pos,int mode,int town){
        ServerLevel l=p.serverLevel();
        BlockPos bin=pos.offset(0,0,mode==1?-3:4);
        l.setBlockAndUpdate(bin,Blocks.BARREL.defaultBlockState());
        var b=(BarrelBlockEntity)l.getBlockEntity(bin);
        Dock d=new Dock();d.operator=p.getUUID();d.seal=UUID.randomUUID();d.mode=mode;d.town=town;
        d.x=pos.getX();d.y=pos.getY();d.z=pos.getZ();d.bx=bin.getX();d.by=bin.getY();d.bz=bin.getZ();
        b.getPersistentData().putUUID(Port.OWNER,d.operator);
        b.getPersistentData().putUUID(Port.SEAL,d.seal);
        if(town==0)b.setItem(0,new ItemStack(Items.IRON_INGOT,7));
        else b.setItem(0,new ItemStack(Items.COAL,3));
        b.setChanged();
        var a=WorldLife.sim(p);
        require(a.docks.putIfAbsent(d.key(),d)==null,"occupied fixture station");
        return d;
    }
    public static void setup(ServerPlayer p,BlockPos base) {
        ServerLevel l=p.serverLevel();
        require(p.server.isSingleplayer()&&!p.server.isPublished()&&p.server.getWorldData().getLevelName().startsWith("Proof-"),
                "isolated world required");
        started=l.getGameTime();
        for(BlockPos k:BlockPos.betweenClosed(base.offset(-12,0,-13),base.offset(12,4,13))){
            if(k.getZ()-base.getZ()>-9&&k.getZ()-base.getZ()<7)continue;
            require(l.hasChunkAt(k)&&l.getBlockState(k).isAir(),"platform not clear "+k);
        }
        for(int i=-11;i<=11;i++)l.setBlockAndUpdate(base.offset(i,0,-10),
            Blocks.RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE,RailShape.EAST_WEST));
        // At Y226 the test canal can freeze even in a temperate biome. Shield every source
        // before filling it. Light level 15 at Y229 leaves level 12 at the water surface.
        for(BlockPos roof:BlockPos.betweenClosed(base.offset(-12,4,7),base.offset(12,4,11)))
            require(l.setBlockAndUpdate(roof.immutable(),Blocks.SEA_LANTERN.defaultBlockState()),"lit roof "+roof);
        for(int x=-12;x<=12;x++)for(int z=-2;z<=2;z++)for(int y=0;y<=1;y++)
            if(Math.abs(x)==12||Math.abs(z)==2)l.setBlockAndUpdate(base.offset(x,y,9+z),Blocks.STONE.defaultBlockState());
        for(int x=-11;x<=11;x++)for(int z=-1;z<=1;z++)for(int y=0;y<=1;y++)
            l.setBlockAndUpdate(base.offset(x,y,9+z),Blocks.WATER.defaultBlockState());
        var a=WorldLife.sim(p);
        for(int mode=1;mode<=2;mode++){
            var start=base.offset(-9,mode-1,mode==1?-10:9);
            var from=dock(p,start,mode,0);
            var to=dock(p,start.east(18),mode,1);
            Entity e=mode==1?EntityType.CHEST_MINECART.create(l):EntityType.CHEST_BOAT.create(l);
            require(e!=null,"create vehicle");
            e.moveTo(from.x+.5,from.y+(mode==1?.1:1),from.z+.5,0,0);
            e.getPersistentData().putUUID(Port.OWNER,p.getUUID());
            require(l.addFreshEntity(e),"insert vehicle");
            ids[mode]=e.getUUID();
            Line r=a.schedule(p.getUUID(),e.getUUID(),from,to,Goods.IRON);
            require(r!=null,"schedule "+mode);
            r.backhaul=Goods.COAL;
        }
        WorldLife.dirty(p);
        System.out.println("REALM_PROOF TRANSIT started physical cart and boat under continuous sea lantern canopy");
    }
    public static boolean done(ServerPlayer p,BlockPos base,boolean reload){
        var l=p.serverLevel();var a=WorldLife.sim(p);
        boolean ready=true;
        for(int mode=1;mode<=2;mode++){
            var r=a.lines.get(ids[mode]);
            require(r!=null&&p.getUUID().equals(r.operator)&&r.trips<=1,"missing or duplicate run "+mode);
            Entity e=l.getEntity(r.vehicle);
            if(e==null&&l.getGameTime()-started<400){ready=false;continue;}
            require(Port.myVehicle(e,p.getUUID(),mode),"vehicle identity "+mode);
            Dock from=a.dock(p.getUUID(),0,mode),to=a.dock(p.getUUID(),1,mode);
            var src=(BarrelBlockEntity)l.getBlockEntity(Port.bin(from));
            var dst=(BarrelBlockEntity)l.getBlockEntity(Port.bin(to));
            require(src!=null&&dst!=null,"station lost");
            var car=(Container)e;
            require(src.countItem(Items.IRON_INGOT)+car.countItem(Items.IRON_INGOT)+dst.countItem(Items.IRON_INGOT)==7,"iron conservation");
            require(src.countItem(Items.COAL)+car.countItem(Items.COAL)+dst.countItem(Items.COAL)==3,"coal conservation");
            boolean ok=reload
                ?r.trips==1&&!r.moving&&car.isEmpty()&&dst.countItem(Items.IRON_INGOT)==7
                    &&src.countItem(Items.COAL)==3&&Math.abs(e.getX()-from.x-.5)<.15
                :r.moving&&!r.returning&&car.countItem(Items.IRON_INGOT)==7&&e.getX()>from.x+2.5;
            if(!ok){
                require(l.getGameTime()-started<650,"timeout "+mode+" "+r.hold+" "+e.position()+" trips="+r.trips);
                ready=false;
            }
        }
        if(ready)System.out.println("REALM_PROOF TRANSIT "+(reload?"PASS delivered 7 iron + 3 return coal on both physical lines":"in flight, both loaded before save"));
        return ready;
    }
}
