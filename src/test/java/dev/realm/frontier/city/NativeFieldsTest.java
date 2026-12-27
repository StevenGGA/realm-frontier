package dev.realm.frontier.city;
import static dev.realm.frontier.city.NativeFieldsData.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;

public final class NativeFieldsTest {
    private static void reject(Runnable run){
        try{run.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("Illegal field accepted");
    }
    public static void main(String[] args){
        WharfTest.bootstrap();
        var data=new NativeFieldsData();
        var owner=new Owner(UUID.randomUUID(),5,new BlockPos(-6,66,6));
        var book=new Book();data.books.put(owner,book);
        var r=Rect.between(new BlockPos(-5,67,5),new BlockPos(-10,67,1));
        book.check(r);book.active().parts.add(r);
        reject(()->book.check(new Rect(-4,67,6,-1,8))); // corner contact only
        reject(()->book.check(new Rect(-9,67,4,-8,7))); // overlap
        reject(()->book.check(new Rect(-10,68,6,-8,8))); // wrong elevation
        reject(()->book.check(new Rect(-4,67,1,54,5))); // too wide together
        var extra=new Rect(-10,67,6,-8,8);
        book.check(extra);book.active().parts.add(extra);
        assert book.active().size()==39 && !book.active().cells().contains(new BlockPos(-5,67,8));
        book.plots.add(new Plot(Use.PEN));book.index++;
        reject(()->book.check(r));
        var pen=new Rect(1,67,7,7,13);
        book.check(pen);book.active().parts.add(pen);
        var fence=NativeFieldsWork.drawing(book.active());
        assert fence.size()==24 && fence.values().stream().filter(s->s.is(Blocks.OAK_FENCE_GATE)).count()==1;
        var gate=fence.values().stream().filter(s->s.is(Blocks.OAK_FENCE_GATE)).findFirst().orElseThrow();
        var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        var reverse=gate.setValue(facing,net.minecraft.core.Direction.NORTH);
        assert NativeBuildPlot.matches(reverse,gate);
        assert NativeBuildPlot.matches(reverse.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN,true),gate);
        assert !NativeBuildPlot.matches(gate.setValue(facing,net.minecraft.core.Direction.EAST),gate);
        assert NativeFieldsWork.hazard(Blocks.MAGMA_BLOCK.defaultBlockState());
        assert NativeFieldsWork.hazard(Blocks.FIRE.defaultBlockState());
        assert NativeFieldsWork.hazard(Blocks.WITHER_ROSE.defaultBlockState());
        assert !NativeFieldsWork.hazard(Blocks.GRASS_BLOCK.defaultBlockState());
        book.active().order=34;book.active().path="test/field.blueprint";
        reject(()->book.check(new Rect(8,67,7,10,13)));
        book.plots.add(new Plot(Use.WOOD));book.index++;
        book.first=new BlockPos(-15,66,-10);
        var copy=NativeFieldsData.read(data.save(new CompoundTag(),null),null).books.get(owner);
        assert copy!=book && copy.plots.size()==3 && copy.active().use==Use.WOOD && copy.first.equals(book.first);
        assert copy.plots.get(0).cells().equals(book.plots.get(0).cells());
        assert copy.plots.get(1).order==34 && copy.plots.get(1).path.equals("test/field.blueprint");
        System.out.println("NativeFields PASS L-shape, ground, overlaps, fence, limits and receipt reload");
    }
}
