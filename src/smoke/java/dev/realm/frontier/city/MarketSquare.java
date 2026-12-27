package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;

import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/** 云川 · 花市。No new inventories, workstations or entities. */
public final class MarketSquare {
    private final ServerLevel world;
    private final BlockPos origin;
    private int made;
    private static final int[] SIGNS = {-1,1};

    private MarketSquare(ServerLevel w, BlockPos c) {
        world=w;
        origin=c;
    }

    public static void dress(ServerLevel w,BlockPos c) {
        var server=w.getServer();
        String name=server.getWorldData().getLevelName();
        if (!Boolean.getBoolean("realm.smoke") || !server.isSameThread() || !server.isSingleplayer()
            || server.isPublished() || server.getPlayerCount()!=1 || server.overworld()!=w
            || !name.matches("Proof-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
            || !server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .endsWith(Path.of("smoke-game-dev4","saves",name))
            || !w.getBlockState(c).is(BARREL)) throw new IllegalStateException("isolated market only");
        int total=0;
        for(int tile:new int[]{12,0,11,17}) {
            var lot=new MarketSquare(w,c.offset((tile%5-2)*17,0,(tile/5-2)*17));
            if(tile==12) lot.bazaar();
            else lot.garden(tile);
            total+=lot.made;
        }
        System.out.println("REALM_MARKET Yunchuan stalls and courtyards placed="+total);
    }

    // Keep a full three-wide cross and an extra circulation strip along the lot boundary.
    private boolean open(int x,int z,int height) {
        if (Math.abs(x)<2 || Math.abs(z)<2 || Math.abs(x)>7 || Math.abs(z)>7) return false;
        var b=origin.offset(x,0,z);
        if(!world.hasChunkAt(b))return false;
        var ground=world.getBlockState(b.below());
        if(!ground.is(GRASS_BLOCK) && !ground.is(STONE_BRICKS))return false;
        for(int h=0;h<height;h++) if(!world.isEmptyBlock(b.above(h)))return false;
        return world.getEntitiesOfClass(LivingEntity.class,new AABB(b).expandTowards(0,height-1,0).inflate(.08)).isEmpty();
    }

    private void put(int x,int y,int z,Block b) { put(x,y,z,b.defaultBlockState()); }
    private void put(int x,int y,int z,BlockState state) {
        var pos=origin.offset(x,y,z);
        if(Math.abs(x)<2 || Math.abs(z)<2 || Math.abs(x)>7 || Math.abs(z)>7 || !world.isEmptyBlock(pos))return;
        if(world.setBlock(pos,state,Block.UPDATE_CLIENTS))made++;
    }

    private void bazaar() {
        for(int side:SIGNS) {
            // Each 3×2 shop spans only plain flagstones. Staggered alternatives avoid a passing worker.
            if(!stall(side*4,-3,-1,side<0?0:1))stall(side*6,-6,-1,side<0?0:1);
            if(!stall(side*6,6,1,side<0?2:3))stall(side*4,3,1,side<0?2:3);
            lamp(side*2,-6);
            lamp(side*2,6);
            for(int i=3;i<=6;i++) {
                planter(side*i,7,i);
                planter(side*7,-i,i+1);
            }
        }
    }

    private boolean stall(int x,int z,int out,int type) {
        for(int dx=-1;dx<=1;dx++)for(int row=0;row<2;row++)
            if(!open(x+dx,z+row*out,6))return false;
        Block silk=switch(type){case 0->RED_WOOL;case 1->CYAN_WOOL;case 2->ORANGE_WOOL;default->GREEN_WOOL;};
        Block ware=switch(type){case 0->MELON;case 1->BOOKSHELF;case 2->HAY_BLOCK;default->MOSS_BLOCK;};
        Block display=switch(type){case 0->PUMPKIN;case 1->POTTED_BAMBOO;case 2->POTTED_AZURE_BLUET;default->POTTED_FLOWERING_AZALEA;};
        for(int dx=-1;dx<=1;dx++) {
            int u=x+dx;
            put(u,0,z,dx==0?CHISELED_TUFF_BRICKS:STRIPPED_SPRUCE_LOG);
            put(u,1,z,dx==0?display:dx<0?LANTERN:POTTED_RED_TULIP);
            put(u,3,z,dx==0?WHITE_WOOL:silk);
            put(u,4,z,dx==0?DEEPSLATE_TILE_SLAB:POLISHED_BLACKSTONE_BRICK_SLAB);
            if(dx==0) {
                put(u,0,z+out,ware);
                put(u,1,z+out,ware);
                put(u,2,z+out,RED_WOOL);
            } else {
                for(int h=0;h<=2;h++)put(u,h,z+out,STRIPPED_MANGROVE_LOG);
            }
            put(u,3,z+out,STRIPPED_DARK_OAK_LOG.defaultBlockState()
                .setValue(BlockStateProperties.AXIS,Direction.Axis.X));
            put(u,4,z+out,DEEPSLATE_TILES);
            put(u,5,z+out,dx==0?DEEPSLATE_TILE_SLAB:WAXED_EXPOSED_CUT_COPPER_SLAB);
        }
        return true;
    }

    private void lamp(int x,int z) {
        if(!open(x,z,5))return;
        put(x,0,z,CHISELED_STONE_BRICKS);
        put(x,1,z,DARK_OAK_FENCE);
        put(x,2,z,STRIPPED_MANGROVE_LOG);
        put(x,3,z,OCHRE_FROGLIGHT);
        put(x,4,z,DEEPSLATE_TILE_SLAB);
    }

    private void planter(int x,int z,int n) {
        if(!open(x,z,2))return;
        put(x,0,z,n%3==0?FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true)
            :AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true));
        if(n%3==0)put(x,1,z,MOSS_CARPET);
    }

    private void garden(int tile) {
        int flip=tile==11?1:-1;
        for(int side:SIGNS) {
            int x=5*side,z=5*side*flip;
            if(!tree(x,z,tile==17||side<0))lamp(x,z);
            for(int off=-1;off<=1;off++) {
                planter(x+off,z-2*side*flip,tile+off);
                int seatX=x+off,seatZ=-z;
                if(open(seatX,seatZ,2)) {
                    put(seatX,0,seatZ,SPRUCE_STAIRS.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING,seatZ<0?Direction.NORTH:Direction.SOUTH));
                }
                int flowerZ=seatZ-Integer.signum(seatZ);
                if(open(seatX,flowerZ,1)&&world.getBlockState(origin.offset(seatX,-1,flowerZ)).is(GRASS_BLOCK))
                    put(seatX,0,flowerZ,off==0?ALLIUM:WHITE_TULIP);
            }
            lamp(3*side,-z);
            for(int i=4;i<=6;i++)planter(i*side,-z-side*flip,i+tile);
        }
    }

    private boolean tree(int x,int z,boolean blossom) {
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(!open(x+i,z+j,6))return false;
        BlockState leaves=(blossom?CHERRY_LEAVES:FLOWERING_AZALEA_LEAVES).defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT,true);
        for(int h=0;h<=2;h++)put(x,h,z,blossom?CHERRY_LOG:DARK_OAK_LOG);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++) {
            put(x+i,3,z+j,leaves);
            if(i*j==0)put(x+i,4,z+j,leaves);
            if(Math.abs(i)+Math.abs(j)==1&&i+j<0)put(x+i,2,z+j,leaves);
        }
        return true;
    }
}
