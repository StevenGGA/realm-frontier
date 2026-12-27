package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import static dev.realm.frontier.city.PierPlacement.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Vanilla bootstrap only. Checks the batch bill and the exact, non-mutating inventory preview. */
public final class PierPlacementTest {
    private PierPlacementTest(){}
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        WharfTest.bootstrap();
        verify();
        System.out.println("PierPlacementTest OK");
    }
    public static void verify(){
        var special=new ItemStack(Items.SPRUCE_LOG,6);
        special.set(DataComponents.CUSTOM_NAME,Component.literal("不可扣用"));
        var box=new SimpleContainer(special.copy(),new ItemStack(Items.OAK_LOG,64),
            new ItemStack(Items.SPRUCE_LOG,64),new ItemStack(Items.SPRUCE_LOG,2));
        var two=Map.of(Items.SPRUCE_LOG,2);
        check(shortage(box,two,Map.of(Items.BLUE_WOOL,64))==null,"consume smallest pile first");
        check(shortage(box,two,Map.of(Items.BLUE_WOOL,65))!=null,"refund needs second slot");
        check(shortage(box,Map.of(Items.SPRUCE_LOG,67),Map.of())!=null,"named material or oak accepted");
        check(shortage(box,two,Map.of(Items.LANTERN,1,Items.BLUE_WOOL,1))!=null,"different returns need separate slots");
        check(shortage(box,Map.of(Items.SPRUCE_LOG,0),Map.of())!=null,"invalid debit");
        check(shortage(box,Map.of(),Map.of(Items.LANTERN,-1))!=null,"negative return");
        check(ItemStack.matches(box.getItem(0),special)&&box.getItem(2).getCount()==64&&box.getItem(3).getCount()==2,
            "preview mutated depot");
        var full=new SimpleContainer(new ItemStack(Items.BLUE_WOOL,63),new ItemStack(Items.LANTERN,64));
        check(shortage(full,Map.of(),Map.of(Items.BLUE_WOOL,1))==null,"merge into matching stack");
        check(shortage(full,Map.of(),Map.of(Items.LANTERN,1))!=null,"full depot");
        check(shortage(new SimpleContainer(special.copy()),Map.of(),Map.of(Items.SPRUCE_LOG,1))!=null,"named return merge");
        check(shortage(new SimpleContainer(new ItemStack(Items.OAK_LOG)),Map.of(Items.SPRUCE_LOG,1),Map.of())!=null,
            "timber substitution");
        check(shortage(new SimpleContainer(2),Map.of(),Map.of(Items.WATER_BUCKET,2))==null,"nonstackable returns");
        check(shortage(new SimpleContainer(1),Map.of(),Map.of(Items.WATER_BUCKET,2))!=null,"nonstackable overflow");

        var p=BlockPos.ZERO;
        var q=p.east();
        var water=WATER.defaultBlockState();
        var air=AIR.defaultBlockState();
        var timber=SPRUCE_LOG.defaultBlockState();
        var red=RED_WOOL.defaultBlockState();
        var before=Map.of(p,timber,q,water);
        var next=Map.of(p,air,q,timber);
        check(balanced(before,next,Map.of(),Map.of()),"reuse old timber");
        check(!balanced(before,next,Map.of(),Map.of(Items.SPRUCE_LOG,1)),"free refund");
        check(!balanced(before,Map.of(p,air),Map.of(),Map.of(Items.SPRUCE_LOG,1)),"coordinate mismatch");
        check(!balanced(Map.of(p,air),Map.of(p,water),Map.of(),Map.of()),"free terraforming");
        check(balanced(Map.of(p,timber),Map.of(p,red),Map.of(Items.RED_WOOL,1),Map.of(Items.SPRUCE_LOG,1)),"swap");
        check(!balanced(Map.of(p,timber),Map.of(p,red),Map.of(),Map.of()),"free upgrade");
        for(var state:List.of(BARREL.defaultBlockState(),BEDROCK.defaultBlockState(),
            LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true),
            SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.DOUBLE),
            SPRUCE_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true))){
            check(!balanced(Map.of(p,state),Map.of(p,air),Map.of(),Map.of(state.getBlock().asItem(),1)),"invalid "+state);
        }
        check(!balanced(Map.of(p,water.setValue(LiquidBlock.LEVEL,1)),Map.of(p,timber),Map.of(Items.SPRUCE_LOG,1),Map.of()),
            "flowing water");
        var outside=new HashMap<BlockPos,BlockState>();
        var frame=new HashMap<BlockPos,BlockState>();
        for(int i=0;i<=64;i++){outside.put(p.east(i),air);frame.put(p.east(i),timber);}
        check(!balanced(outside,frame,Map.of(Items.SPRUCE_LOG,65),Map.of()),"overlarge batch");
        var allowed=new HashSet<BlockState>();
        for(int stage=1;stage<=3;stage++)for(int turn=0;turn<4;turn++)for(int drop=0;drop<=1;drop++)
            allowed.addAll(PierPlan.blocks(stage,turn,drop).values());
        for(var state:allowed){
            var cost=Map.of(state.getBlock().asItem(),1);
            check(balanced(Map.of(p,air),Map.of(p,state),cost,Map.of()),"build "+state);
            check(balanced(Map.of(p,state),Map.of(p,water),Map.of(),cost),"remove "+state);
        }
        check(!editing()&&!editing(p),"transaction scope leaked");
    }
}

