package dev.realm.frontier.world;

import com.minecolonies.api.colony.IColonyManager;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** No placement during inspection. Records a complete, deterministic set of permitted writes. */
final class SiteSurvey {
    static final class Refused extends RuntimeException {
        Refused(String reason) { super(reason); }
    }
    record Survey(BlockPos centre, int relief, int wet, boolean small,
                  Map<BlockPos, BlockState> before, Map<BlockPos, BlockState> plan) {}
    private static final Set<Block> GROUND = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL,
        Blocks.ROOTED_DIRT, Blocks.MYCELIUM, Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.STONE, Blocks.CLAY,
        Blocks.ANDESITE, Blocks.GRANITE, Blocks.DIORITE, Blocks.CALCITE, Blocks.MUD, Blocks.SANDSTONE, Blocks.TERRACOTTA,
        Blocks.SNOW_BLOCK, Blocks.PACKED_ICE, Blocks.ICE, Blocks.WATER);
    private static final Set<Block> LIGHT = Set.of(Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.SNOW,
        Blocks.DEAD_BUSH, Blocks.DANDELION, Blocks.POPPY, Blocks.LARGE_FERN, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY);
    private static final Direction[] ORIENT = {Direction.SOUTH, Direction.EAST, Direction.NORTH, Direction.WEST};
    private SiteSurvey() {}

    static BlockState resolve(SitePlan.Brick b) {
        var id = ResourceLocation.withDefaultNamespace(b.id());
        var state = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> new Refused("找不到建筑材料 " + id)).defaultBlockState();
        if (b.face() >= 0) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, ORIENT[b.face()]);
        if (b.upper()) state = state.setValue(BlockStateProperties.HALF, Half.TOP);
        if (state.hasProperty(BlockStateProperties.PERSISTENT)) state = state.setValue(BlockStateProperties.PERSISTENT, true);
        return state;
    }

    static Survey inspect(ServerPlayer p, int type, int cx, int cz, boolean small) {
        ServerLevel level = p.serverLevel();
        SiteBook book = SiteBook.get(level);
        if (!book.fresh || level != p.server.overworld() || type < 0 || type >= 6) throw new Refused("仅支持启用实景后创建的新主世界");
        int rx = small ? 11 : SitePlan.RX;
        int rz = small ? 10 : SitePlan.RZ;
        if (!level.hasChunksAt(new BlockPos(cx-rx-2, 0, cz-rz-2), new BlockPos(cx+rx+2, 0, cz+rz+2)))
            throw new Refused("边缘地块尚未加载，请走近后再勘察");
        int[][] surface = new int[2*rx+1][2*rz+1];
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, wet = 0;
        var colonies = IColonyManager.getInstance();
        var checkedChunks = new HashSet<Long>();
        for (int x = -rx; x <= rx; ++x) for (int z = -rz; z <= rz; ++z) {
            int wx = cx+x, wz = cz+z;
            if (book.edits.contains(SiteBook.column(wx,wz))) throw new Refused("此处有玩家施工记录，请换址");
            int h = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz)-1;
            BlockPos top = new BlockPos(wx,h,wz);
            for (int i=0;i<2 && LIGHT.contains(level.getBlockState(top).getBlock());i++) top = top.below();
            BlockState terrain = level.getBlockState(top);
            if (!GROUND.contains(terrain.getBlock()) || terrain.hasBlockEntity())
                throw new Refused("非自然地面、树木或设施阻挡 " + top.toShortString());
            if (!Frontier.allowed(p, top.above())) throw new Refused("地块不可施工 " + top.toShortString());
            long chunk = SiteBook.column(wx >> 4, wz >> 4);
            if (checkedChunks.add(chunk) && colonies.getColonyByPosFromWorld(level,top) != null)
                throw new Refused("范围内已有殖民地，不能施工");
            h = top.getY();
            if (terrain.is(Blocks.WATER)) wet++;
            surface[x+rx][z+rz] = h;
            low = Math.min(low,h);
            high = Math.max(high,h);
            if (high-low > 5) throw new Refused("地势落差超过五格，请移向缓坡或水面");
        }
        if (high+18 >= level.getMaxBuildHeight()) throw new Refused("上方空间不足");
        BlockPos centre = new BlockPos(cx,high+1,cz);
        if (Math.abs(p.getY()-centre.getY()) > 14) throw new Refused("请抵达地表后再勘察");
        var box = new AABB(cx-rx,low+1,cz-rz,cx+rx+1,high+19,cz+rz+1);
        if (!level.getEntities((Entity)null,box,e -> e.isAlive() && !e.isSpectator()).isEmpty())
            throw new Refused("有人或实体在施工区内，请先走到范围外再勘察");
        SitePlan a = SitePlan.draw(type, small);
        var palette = new HashMap<SitePlan.Brick, BlockState>();
        var next = new LinkedHashMap<BlockPos, BlockState>();
        var old = new LinkedHashMap<BlockPos, BlockState>();
        for (int x=-rx; x<=rx; x++) for (int z=-rz; z<=rz; z++) {
            int ground = surface[x+rx][z+rz];
            boolean post = x%4 == 0 && z%4 == 0;
            if (Math.abs(x) != rx && Math.abs(z) != rz && !post) continue;
            for (int y=ground+1; y<=high; y++) {
                Block block = post ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.COBBLESTONE;
                next.put(new BlockPos(cx+x,y,cz+z), block.defaultBlockState());
            }
        }
        a.cells.entrySet().stream().sorted(Comparator.comparingInt(entry -> {
            String id = entry.getValue().id();
            return entry.getKey().y() + (id.endsWith("banner") || id.equals("lantern") ? 30 : 0);
        })).forEach(entry -> {
            var c = entry.getKey();
            var pos = centre.offset(c.x(),c.y(),c.z());
            next.put(pos,palette.computeIfAbsent(entry.getValue(),SiteSurvey::resolve));
        });
        // The central approach descends in steps if the foundation was raised above the south bank.
        for (int x=-1;x<=1;x++) {
            int extra = high-surface[x+rx][2*rz];
            for (int i=0;i<=extra;i++) {
                int z=rz-i;
                int y=Math.max(surface[x+rx][z+rz]+1, high+1-extra+i);
                next.remove(centre.offset(x,0,z));
                next.put(new BlockPos(cx+x,y,cz+z), Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
            }
        }
        for (BlockPos pos : next.keySet()) {
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !LIGHT.contains(state.getBlock()) || state.hasBlockEntity() || level.getBlockEntity(pos) != null)
                throw new Refused("施工位置已被占用 " + pos.toShortString());
            old.put(pos,state);
        }
        return new Survey(centre,high-low,wet,small,old,next);
    }
}
