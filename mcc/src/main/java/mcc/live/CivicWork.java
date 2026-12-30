package mcc.live;

import java.util.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import static mcc.live.Province.*;

/** Side-neutral workshop rules. Inventory changes are planned against copies before either barrel is touched. */
public final class CivicWork {
    private CivicWork(){}
    private static final class Catalog {
        static final List<Province> ALL = List.of(new EastProvince(),new WestProvince(),new NorthProvince(),
            new SandProvince(),new ForestProvince(),new HarborProvince(),new EndProvince());
        static final List<Charter> DATA = java.util.stream.IntStream.range(0, ALL.size())
            .mapToObj(i -> validate(i,ALL.get(i).charter())).toList();
    }
    public static int nationCount(){return Catalog.ALL.size();}
    public static Province rules(int i){return Catalog.ALL.get(i);}
    public static Charter charter(int i){return Catalog.DATA.get(i);}
    private static boolean real(ItemStack s){return !s.isEmpty() && s.getCount()>0;}
    private static Charter validate(int id,Charter c){
        if(c.tech().size()!=5 || c.sites().size()!=3 || c.orders().size()>90 || c.fee().isEmpty()
                || !c.fee().stream().allMatch(CivicWork::real) || c.duration()<=0 || c.cooldown()<c.duration())
            throw new IllegalArgumentException("Bad charter "+c.name());
        for(var tech:c.tech()) if(!real(tech.cost()))throw new IllegalArgumentException("Invalid cost: "+tech.title());
        for(int i=0;i<3;i++)if(!WonderPlan.of(id,i).title().equals(c.sites().get(i).name()))
            throw new IllegalArgumentException("Site index mismatch "+c.name()+" "+i);
        var pairs=new HashSet<Integer>();
        for(var o:c.orders()) {
            if(o.tech()<0||o.tech()>4||o.site()<0||o.site()>1||o.jobs().isBlank()||o.seconds()<=0
                || o.inputs().isEmpty() || o.outputs().isEmpty() || !o.inputs().stream().allMatch(CivicWork::real)
                || !o.outputs().stream().allMatch(CivicWork::real))throw new IllegalArgumentException("Bad civic order "+o.title());
            pairs.add(o.site()*10+o.tech());
        }
        if(!pairs.containsAll(List.of(0,1,3,10,12,14)))throw new IllegalArgumentException("Unreachable charter "+c.name());
        return c;
    }
    public static ItemStack icon(String id){
        var key=ResourceLocation.tryParse(id);
        return key==null?ItemStack.EMPTY:BuiltInRegistries.ITEM.get(key).getDefaultInstance();
    }
    public static String label(ItemStack s){return s.getHoverName().getString()+" ×"+s.getCount();}
    public static String labels(List<ItemStack> stacks){return String.join("、",stacks.stream().map(CivicWork::label).toList());}
    public static int active(CompoundTag t){
        int bits=t.getInt("known");
        if(t.getBoolean("imperial"))return bits;
        return bits&~(1<<(t.getInt("policy")==4?2:4));
    }
    public static String study(CompoundTag t,int n,boolean university){
        if(n==0||((t.getInt("known")>>n)&1)!=0)return "已研习";
        if((t.getInt("known")&1)==0)return "先确立文明";
        if(n==1||n==3)return t.getInt("made0")>0?"":"先完成首座工位的第一批货";
        if(t.getInt("peak")<75)return "需要王城 · 75 人";
        if(t.getInt("made1")==0)return "先用第二座工位交付一批产品";
        if(!university)return "进阶科技需要建成大学";
        if((t.getInt("known")&(1<<(n-1)))==0)return "先研究本支初阶";
        return t.getInt("proof"+(n-1))>0?"":"先交付本支初阶订单";
    }
    public static String gate(CompoundTag t,int site){
        int known=t.getInt("known"),peak=t.getInt("peak");
        if(known==0)return "请先确立文明";
        if(site<0||site>2)return "未知奇观";
        if(site==0)return "";
        if(site==2)return peak>=150?"":"需要都会 · 150 人";
        if(peak<75)return "需要王城 · 75 人";
        if((known&10)==0)return "需要至少一项初阶技术";
        return "";
    }
    public static List<ItemStack> copy(Container c){
        int size=c instanceof Inventory?36:c.getContainerSize();
        var a=new ArrayList<ItemStack>(size);
        for(int i=0;i<size;i++)a.add(c.getItem(i).copy());
        return a;
    }
    public static String subtract(List<ItemStack> slots,List<ItemStack> costs){
        for(ItemStack need:costs){
            if(!real(need))return "无效原料";
            int left=need.getCount();
            for(ItemStack s:slots){
                if(s.isEmpty()||!ItemStack.isSameItemSameComponents(s,need))continue;
                int taken=Math.min(left,s.getCount()); s.shrink(taken); left-=taken;
                if(left==0)break;
            }
            if(left!=0)return "缺 "+need.getHoverName().getString()+" ×"+left;
        }
        return "";
    }
    private static void write(Container c,List<ItemStack> slots){
        for(int j=0;j<slots.size();j++){
            ItemStack s=slots.get(j);
            if(!ItemStack.matches(c.getItem(j),s))c.setItem(j,s.isEmpty()?ItemStack.EMPTY:s.copy());
        }
        c.setChanged();
    }
    public static String spend(Container c,List<ItemStack> fees){
        if(fees.isEmpty())return "没有消耗清单";
        var slots=copy(c);
        String error=subtract(slots,fees);
        if(error.isEmpty())write(c,slots);
        return error;
    }
    public static String transact(Province province,Order template,int bits,boolean imperial,Container from,Container to,boolean commit){
        if(from==to)return "请分开进出料桶";
        var actual=province.match(template,copy(from),bits,imperial);
        if(actual==null)return "缺少合格原料 · 检查品质或组件";
        if(actual.inputs().isEmpty()||actual.outputs().isEmpty())return "无效工序";
        var input=copy(from); var output=copy(to);
        String error=subtract(input,actual.inputs());
        if(!error.isEmpty())return error;
        for(ItemStack product:actual.outputs()){
            if(!real(product))return "无效成品";
            int left=product.getCount();
            for(int pass=0;pass<2 && left>0;pass++)for(int j=0;j<output.size()&&left>0;j++){
                var slot=output.get(j);
                if(pass==0?(slot.isEmpty()||!ItemStack.isSameItemSameComponents(slot,product)):!slot.isEmpty())continue;
                if(!to.canPlaceItem(j,product))continue;
                int n=Math.min(left,Math.min(to.getMaxStackSize(),product.getMaxStackSize())-slot.getCount());
                if(n<=0)continue;
                output.set(j,product.copyWithCount(slot.getCount()+n));left-=n;
            }
            if(left!=0)return "成品桶已满 · 等待卸货";
        }
        if(commit){write(from,input);write(to,output);}
        return "";
    }
}
