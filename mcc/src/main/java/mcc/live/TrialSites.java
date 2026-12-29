package mcc.live;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Resolve equivalent structure pieces by registry key, including optional worldgen replacements. */
final class TrialSites {
    private static final ResourceKey<Structure> YUNG = ResourceKey.create(Registries.STRUCTURE,
            ResourceLocation.parse("betterfortresses:fortress"));
    private static final ResourceKey<Structure> MANOR = ResourceKey.create(Registries.STRUCTURE,
            ResourceLocation.parse("nova_structures:illager_manor"));
    static boolean fortressKey(Holder<Structure> h){return h.is(BuiltinStructures.FORTRESS) || h.is(YUNG);}
    static boolean manorKey(Holder<Structure> h){return h.is(BuiltinStructures.WOODLAND_MANSION) || h.is(MANOR);}
    static boolean fortress(ServerPlayer p,BlockPos pos){
        return p.serverLevel().structureManager().getStructureWithPieceAt(pos,TrialSites::fortressKey).isValid();
    }
    static boolean manor(ServerPlayer p){
        return p.serverLevel().structureManager().getStructureWithPieceAt(p.blockPosition(),TrialSites::manorKey).isValid();
    }
}
