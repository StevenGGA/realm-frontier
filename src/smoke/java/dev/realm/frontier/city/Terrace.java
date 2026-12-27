package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;

/** 云川 · 铜环泉与南埠。Only a private, already levelled smoke world. No actors or ticking machinery. */
public final class Terrace {
    private final Map<BlockPos,BlockState> design = new LinkedHashMap<>();
    private static final int[] BOTH = {-1,1};
    private Terrace() {}

    public static void dress(ServerLevel w, BlockPos c) {
        var server = w.getServer();
        String name = server.getWorldData().getLevelName();
        if (!Boolean.getBoolean("realm.smoke") || !server.isSameThread() || !server.isSingleplayer()
                || server.isPublished() || !name.startsWith("Proof-")
                || !name.equals("Proof-"+UUID.fromString(name.substring(6)))
                || !server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                    .endsWith(Path.of("smoke-game-dev4","saves",name))) {
            throw new IllegalStateException("Terrace requires a private Proof save");
        }
        Terrace plan = new Terrace();
        plan.border();
        plan.gardens();
        plan.quay();
        plan.fountain();
        plan.validate();
        // Set supports before their ornaments. All pools are walled and floored before adding sources.
        plan.design.entrySet().stream().sorted(Comparator.comparingInt(e ->
            e.getValue().is(WATER) ? 100 : e.getKey().getY())).forEach(e ->
                w.setBlock(c.offset(e.getKey()),e.getValue(),Block.UPDATE_CLIENTS));
        System.out.println("REALM_TERRACE Yunchuan planned=" + plan.design.size()
            + " pools=2 actors=0 bounds=perimeter+south");
    }

    private void put(int x,int y,int z,Block b) { put(x,y,z,b.defaultBlockState()); }
    private void put(int x,int y,int z,BlockState b) {
        if (Math.abs(x)>49 || Math.abs(z)>49 || (Math.abs(x)<=42 && z>=-42 && z<=25)
                || y < -2 || y > 10) throw new IllegalArgumentException("Terrace bounds "+x+","+y+","+z);
        design.put(new BlockPos(x,y,z),b);
    }

    private void validate() {
        if (design.size()>4600) throw new IllegalStateException("Terrace budget "+design.size());
        for (var entry : design.entrySet()) {
            if (!entry.getValue().is(WATER)) continue;
            BlockPos p=entry.getKey();
            for (Direction d : Direction.values()) {
                if (d == Direction.UP) continue;
                BlockState wall=design.get(p.relative(d));
                if (wall==null || (!wall.is(WATER) && !wall.isCollisionShapeFullBlock(
                        net.minecraft.world.level.EmptyBlockGetter.INSTANCE,p.relative(d)))) {
                    throw new IllegalStateException("Open terrace pool "+p+" to "+d);
                }
            }
        }
    }

    private static BlockState leaf(Block block) {
        return block.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
    }

    private void lantern(int x,int z) {
        put(x,0,z,POLISHED_TUFF);
        put(x,1,z,CHISELED_TUFF_BRICKS);
        put(x,2,z,DARK_OAK_FENCE);
        put(x,3,z,OCHRE_FROGLIGHT);
        put(x,4,z,WAXED_EXPOSED_CUT_COPPER_SLAB);
    }

    // Broad, asymmetric crowns on the canal side, narrow cypresses along the industrial yards.
    private void cypress(int x,int z) {
        for (int y=0;y<=5;y++) put(x,y,z,y<2?SPRUCE_LOG.defaultBlockState():leaf(SPRUCE_LEAVES));
        for (int y=2;y<=3;y++) for (int sign:BOTH) {
            put(x+sign,y,z,leaf(SPRUCE_LEAVES));
            put(x,y,z+sign,leaf(SPRUCE_LEAVES));
        }
    }

    private void blossom(int x,int z,int sign,boolean pink) {
        Block bark=pink?CHERRY_LOG:DARK_OAK_LOG;
        BlockState foliage=leaf(pink?CHERRY_LEAVES:FLOWERING_AZALEA_LEAVES);
        for (int h=0;h<=4;h++) put(x,h,z,bark);
        put(x+sign,3,z,bark.defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.X));
        for (int h=3;h<=5;h++) for (int i=-2;i<=2;i++) for (int j=-2;j<=2;j++) {
            int r=i*i+j*j;
            if (r>(h==4?5:h==5?3:4) || (h<=4 && i==0 && j==0) || (h==3 && i==sign && j==0)) continue;
            put(x+i+(h==5?sign:0),h,z+j,foliage);
        }
        put(x-sign,2,z+1,leaf(pink?CHERRY_LEAVES:AZALEA_LEAVES));
        put(x+sign,2,z-1,foliage);
    }

    private void border() {
        // Gaps in the parapet continue the five streets, with no outer boundary overhang.
        for (int i=-43;i<=43;i++) {
            int axis=Math.abs(Math.floorMod(i+8,17)-8);
            Block path=axis==0 ? WAXED_WEATHERED_CUT_COPPER : STONE_BRICKS;
            put(i,0,-44,path);
            for (int side:BOTH) put(side*44,0,i,path);
            if (axis>2) {
                put(i,0,-45,TUFF_BRICKS);
                put(i,1,-45,POLISHED_TUFF_SLAB);
                for (int side:BOTH) {
                    put(side*45,0,i,TUFF_BRICKS);
                    put(side*45,1,i,POLISHED_TUFF_SLAB);
                }
            } else {
                put(i,0,-45,ANDESITE);
                for (int side:BOTH) put(side*45,0,i,ANDESITE);
            }
        }
        for (int i : new int[]{-40,-25,-8,8,25,40}) {
            lantern(i,-45);
            cypress(i,-47);
            for (int sign:BOTH) {
                lantern(sign*45,i);
                cypress(sign*47,i);
            }
        }
        for (int sign:BOTH) {
            for (int x=43;x<=45;x++) for(int z=-45;z<=-43;z++) put(sign*x,0,z,STONE_BRICKS);
            pennant(sign*45,-45,-sign);
        }
    }

    private void pennant(int x,int z,int dir) {
        put(x,0,z,TUFF_BRICKS);
        put(x,1,z,CHISELED_TUFF_BRICKS);
        for (int h=2;h<=6;h++) put(x,h,z,DARK_OAK_FENCE);
        put(x,7,z,END_ROD);
        for (int i=1;i<=3;i++) {
            put(x+i*dir,6,z,i==2?YELLOW_WOOL:CYAN_WOOL);
            if (i<3) put(x+i*dir,5,z,i==1?CYAN_WOOL:WHITE_WOOL);
        }
    }

    private void gardens() {
        for (int x=-42;x<=42;x++) {
            put(x,0,26,STONE_BRICKS);
            put(x,0,27,Math.floorMod(x,5)==0?WAXED_EXPOSED_CUT_COPPER:POLISHED_ANDESITE);
            put(x,0,28,STONE_BRICKS);
        }
        for (int road : new int[]{-34,-17,0,17,34}) {
            for (int z=29;z<=41;z++) for (int dx=-1;dx<=1;dx++)
                put(road+dx,0,z,dx==0?POLISHED_ANDESITE:STONE_BRICKS);
        }
        for (int sign:BOTH) {
            for (int x : new int[]{8,25,40}) {
                int centre=sign*x;
                blossom(centre,32,sign,x!=25);
                if (x==25) blossom(centre+3*sign,38,-sign,true);
                for (int z=30;z<=35;z++) for (int dx:BOTH) put(centre+2*dx,0,z,leaf(AZALEA_LEAVES));
                for (int i=-2;i<=2;i++) {
                    put(centre+i,0,36,leaf(AZALEA_LEAVES));
                    put(centre+i,0,38,i%2==0?CORNFLOWER:WHITE_TULIP);
                }
            }
            for (int x : new int[]{13,21,30}) {
                int col=sign*x;
                lantern(col,29);
                for (int z=31;z<=38;z++) {
                    put(col,0,z,z==31||z==38?leaf(FLOWERING_AZALEA_LEAVES):leaf(OAK_LEAVES));
                    put(col-sign,0,z,(x+z)%3==0?ALLIUM:AZURE_BLUET);
                }
                for (int dx=-1;dx<=1;dx++) {
                    put(col+dx,0,40,STONE_BRICKS);
                    put(col+dx,1,40,SPRUCE_STAIRS.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
                }
            }
        }
    }

    private void quay() {
        // One-block-deep canal with continuous stone sill, even on a platform over air.
        for (int x=-46;x<=46;x++) {
            for (int z=44;z<=49;z++) {
                if (z==44 || z==49 || Math.abs(x)==46) put(x,-1,z,TUFF_BRICKS);
                else {
                    put(x,-2,z,z==47 && Math.floorMod(x,7)==0?SEA_LANTERN:DARK_PRISMARINE);
                    put(x,-1,z,WATER);
                }
            }
            for (int z=41;z<=43;z++) put(x,0,z,z==43?STRIPPED_SPRUCE_LOG:SPRUCE_PLANKS);
            if (Math.floorMod(x+8,17)==0) lantern(x,43);
        }
        for (int x : new int[]{-34,-17,0,17,34}) {
            for (int dx=-2;dx<=2;dx++) for (int z=43;z<=47;z++)
                put(x+dx,0,z,Math.abs(dx)==2 ? STRIPPED_DARK_OAK_LOG : SPRUCE_PLANKS);
            for (int sign:BOTH) {
                put(x+2*sign,1,47,STRIPPED_SPRUCE_LOG);
                put(x+2*sign,2,47,LANTERN);
                for (int z=44;z<=46;z++) put(x+2*sign,1,z,SPRUCE_FENCE);
            }
        }
        for (int sign:BOTH) {
            pennant(sign*5,42,sign);
            pennant(sign*39,42,sign);
        }
    }

    private void fountain() {
        // Solid copper and glass armillary crown over a fully contained illuminated basin.
        for (int x=-6;x<=6;x++) for (int dz=-6;dz<=6;dz++) {
            int r=x*x+dz*dz, z=34+dz;
            if (r>40) continue;
            put(x,0,z,r<=10 ? (r<4?SEA_LANTERN:DARK_PRISMARINE) : r<=20 ? POLISHED_TUFF : POLISHED_ANDESITE);
            if (r<=10) put(x,1,z,WATER);
            else if (r<=20) put(x,1,z,r%2==0?QUARTZ_BRICKS:SMOOTH_QUARTZ);
        }
        put(0,1,34,CHISELED_TUFF_BRICKS);
        put(0,2,34,WAXED_EXPOSED_CUT_COPPER);
        put(0,3,34,SEA_LANTERN);
        for (int sign:BOTH) {
            for (int d=-1;d<=1;d++) {
                put(2*sign,5+d,34,WAXED_WEATHERED_CUT_COPPER);
                put(d,5+2*sign,34,WAXED_EXPOSED_CUT_COPPER);
            }
            put(0,5,34+sign,LIGHT_BLUE_STAINED_GLASS);
            put(0,4,34+sign,WAXED_OXIDIZED_COPPER_GRATE);
            for (int s:BOTH) {
                put(2*sign,5+2*s,34,WAXED_OXIDIZED_COPPER_GRATE);
                lantern(4*sign,34+4*s);
            }
        }
        put(0,4,34,CYAN_STAINED_GLASS);
        put(0,5,34,PEARLESCENT_FROGLIGHT);
        put(0,6,34,CYAN_STAINED_GLASS);
        put(0,8,34,END_ROD);
    }
}
