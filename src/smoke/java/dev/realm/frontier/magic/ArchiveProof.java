package dev.realm.frontier.magic;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;

/** Only in the dedicated single player fixture. No changes to the player's mana or known spells. */
public final class ArchiveProof {
    private static int count(ServerPlayer p){
        return p.getInventory().items.stream().filter(s->BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals("irons_spellbooks:scroll"))
            .mapToInt(ItemStack::getCount).sum();
    }
    public static void check(ServerPlayer p,boolean reload){
        if(Lineage.selected(p)==null)throw new AssertionError("no learned spell");
        for(var entry:Lineage.ARCHIVE)if(Lineage.scroll(entry).isEmpty())throw new AssertionError("missing "+entry.id());
        for(var id:new String[]{"lineage_jade","war_seal","star_ink"})
            if(p.getServer().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("realmfrontier",id)).isEmpty())
                throw new AssertionError("missing recipe "+id);
        if(count(p)!=0)throw new AssertionError("scroll not consumed");
        Lineage.obtain(p,Lineage.ARCHIVE[0],0);
        if(count(p)!=0)throw new AssertionError("duplicate gift");
        if(!reload){
            var mixed=new Weave("abfsdvpe.",2,false);
            java.util.Set<String> kinds=new java.util.HashSet<>();
            for(int i=0;i<8;i++){
                var type=ForceArt.color(mixed,i);
                var key=BuiltInRegistries.PARTICLE_TYPE.getKey(type);
                if(!key.getNamespace().equals("irons_spellbooks")||!kinds.add(key.getPath())
                    ||type!=ForceArt.color(new Weave(mixed.cells(),2,true),7-i))throw new AssertionError(key);
                var point=p.getEyePosition().add(p.getLookAngle().scale(2.3)).add((i-3.5)*.35,0,0);
                p.serverLevel().sendParticles(type,point.x,point.y,point.z,6,.05,.06,.05,.01);
            }
            System.out.println("ARCHIVE FX "+kinds);
            Lineage.obtain(p,Lineage.ARCHIVE[8],4);
            if(count(p)!=0)throw new AssertionError("locked");
            var inv=p.getInventory();
            if(!inv.add(new ItemStack(Lineage.INK.get(),2)))throw new AssertionError("inventory");
            int ink=inv.countItem(Lineage.INK.get());
            Lineage.obtain(p,Lineage.ARCHIVE[1],1);
            if(count(p)!=1||inv.countItem(Lineage.INK.get())!=ink-1)throw new AssertionError("paid scroll");
            for(var s:inv.items)if(BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals("irons_spellbooks:scroll"))s.shrink(1);
            System.out.println("ARCHIVE PASS 9 native scroll containers, 3 recipes, repeat gift, paid exchange");
        } else System.out.println("ARCHIVE PASS gift state and learned spell on reload");
    }
}
