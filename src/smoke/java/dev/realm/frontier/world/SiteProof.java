package dev.realm.frontier.world;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;

/** Real survey, placement and saved entity checks on a pre-cleared test platform only. */
public final class SiteProof {
    private SiteProof(){}
    private static UUID trader,clerk;
    private static void require(boolean ok,String error){if(!ok)throw new AssertionError("SiteProof: "+error);}
    private static void isolated(ServerPlayer p,BlockPos base){
        require(p.server.isSameThread()&&p.server.isSingleplayer()&&!p.server.isPublished()&&p.server.getPlayerCount()==1
            &&p.server.getWorldData().getLevelName().startsWith("Proof-")&&p.serverLevel()==p.server.overworld()
            &&p.server.isSingleplayerOwner(p.getGameProfile())&&base.getY()==225&&p.blockPosition().equals(base.south(18)),
            "expected dedicated local test platform");
    }
    public static void setup(ServerPlayer p,BlockPos base){
        isolated(p,base);
        var level=p.serverLevel();
        require(SiteBook.get(level).fresh&&SiteBook.get(level).sites.isEmpty(),"new empty site register");
        for(BlockPos b:BlockPos.betweenClosed(base.offset(-15,-1,-15),base.offset(15,-1,15)))
            require(level.hasChunkAt(b)&&level.getBlockState(b).is(Blocks.STONE),"missing empty platform");
        for(int i=0;i<6;++i){
            var bricks=SitePlan.draw(i).cells.values().stream().distinct().toList();
            for(var brick:bricks)SiteSurvey.resolve(brick);
        }
        var plan=SiteSurvey.inspect(p,0,base.getX(),base.getZ(),false);
        require(plan.centre().equals(base)&&plan.plan().size()>1200&&plan.before().values().stream().allMatch(s->s.isAir()),"survey footprint");
        CivicSites.materialize(p,WorldLife.sim(p).towns.getFirst(),plan);
        var site=SiteBook.get(level).sites.get(0);
        trader=site.trader();clerk=site.clerk();
        require(trader!=null&&clerk!=null&&!trader.equals(clerk),"two different civic officers");
        System.out.println("REALM_PROOF SITE built "+plan.plan().size()+" cells, six palettes resolved");
    }
    public static void check(ServerPlayer p,BlockPos base,boolean reload){
        isolated(p,base);
        var level=p.serverLevel();
        var record=SiteBook.get(level).sites.get(0);
        require(record!=null&&record.built()&&record.builder().equals(p.getUUID())&&base.equals(CivicSites.centre(level,0)),"saved plaza");
        require(level.getBlockState(base).is(Blocks.POLISHED_ANDESITE)&&level.getBlockState(base.offset(-3,10,-1)).is(Blocks.STRIPPED_OAK_WOOD)
            &&level.getBlockState(base.offset(-3,13,-1)).is(Blocks.SPRUCE_WOOD),"road and windmill");
        require(record.trader().equals(trader)&&record.clerk().equals(clerk),"officer identity");
        for(UUID id:new UUID[]{trader,clerk})
            require(level.getEntity(id) instanceof Villager v&&v.isAlive()&&v.isNoAi()&&v.blockPosition().distSqr(base)<150,"missing officer "+id);
        System.out.println("REALM_PROOF SITE PASS "+(reload?"reloaded":"first visit")+" two officers and landmark");
    }
}
