package dev.realm.frontier;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

public final class LedgerScreen extends AbstractContainerScreen<Panel> {
    private static final int BASE=0xff112329, INK=0xfff6ebcf, GOLD=0xffedba70, EDGE=0xff446262, TEAL=0xff9edac0;
    private int focus=-1,scroll=0,descScroll=0,descMax=0,firstY,left,span;
    private final List<Box> boxes=new ArrayList<>();
    private String notice="";
    private long until;
    void notice(String text) {
        notice=text.replace('\n',' ');
        until=net.minecraft.Util.getMillis()+4300;
    }
    private record Box(int id,int x,int y,int w,int h) {
        boolean has(double mx,double my){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    }
    public LedgerScreen(Panel menu,Inventory inv,Component title){super(menu,inv,title);}
    private void drawIcon(GuiGraphics g,ItemStack item,int x,int y){
        var art=dev.realm.frontier.magic.Lineage.icon(item);
        if(art==null){g.renderItem(item,x,y);return;}
        g.fill(x-1,y-1,x+17,y+17,0xff122127);
        g.blit(art,x,y,0,0,16,16,16,16);
        if(item.has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE))g.fill(x,y,x+16,y+16,0x8015212a);
        else g.renderOutline(x-1,y-1,18,18,GOLD);
    }
    @Override protected void init(){
        imageWidth=Math.min(480,width-12);imageHeight=Math.min(290,height-12);
        super.init();
    }
    private void label(GuiGraphics g,String msg,int x,int y,int color,int limit) {
        if(font.width(msg)>limit) msg=font.plainSubstrByWidth(msg,Math.max(0,limit-8))+"…";
        g.drawString(font,msg,x,y,color,false);
    }
    private void layout(){
        boxes.clear();left=leftPos+9;firstY=topPos+29;
        span=(imageWidth-24)*2/3;
        int h=imageHeight-65,n=menu.size(),col=menu.columns(),cells=menu.gridSize();
        int cell=col==0?0:Math.min(span/2/col, h/Math.max(1,(cells+col-1)/col));
        if(col>0)for(int i=0;i<Math.min(cells,n);i++)
            boxes.add(new Box(i,left+i%col*cell,firstY+i/col*cell,cell-1,cell-1));
        int rest=n-cells, gap=col>0?cell*col+4:0;
        int cols=rest>h/22&&col==0?2:1,rows=Math.max(1,h/22);
        int rh=Math.min(33,h/Math.max(1,Math.min(rows,(rest+cols-1)/cols)));
        int width=(span-gap)/cols;
        scroll=Math.clamp(scroll,0,Math.max(0,(rest+cols-1)/cols-rows));
        for(int i=0;i<rows*cols&&i+scroll*cols<rest;i++)
            boxes.add(new Box(cells+scroll*cols+i,left+gap+width*(i%cols),firstY+rh*(i/cols),width-2,rh-2));
        int tabWidth=(imageWidth-16)/(Frontier.TABS.length+1);
        for(int i=0;i<=Frontier.TABS.length;i++)
            boxes.add(new Box(Panel.MAX+i,left+tabWidth*i,topPos+imageHeight-27,tabWidth-2,19));
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        layout();
        g.fill(0,0,width,height,0xb2091418);
        int right=leftPos+imageWidth, bottom=topPos+imageHeight;
        g.fill(leftPos,topPos,right,bottom,BASE);
        g.renderOutline(leftPos,topPos,imageWidth,imageHeight,0xffa78153);
        g.fill(leftPos+2,topPos+2,right-2,topPos+24,0xff20393d);
        boolean message=net.minecraft.Util.getMillis()<until;
        label(g,message?notice:title.getString(),left+1,topPos+9,message?INK:GOLD,imageWidth-(message?78:142));
        label(g,"ESC  收起",right-64,topPos+9,TEAL,60);
        int picked=-1;
        for(Box b:boxes){
            boolean hot=b.has(mx,my);
            if(hot) picked=b.id;
            boolean nav=b.id>=Panel.MAX,grid=b.id<menu.gridSize();
            g.fill(b.x,b.y,b.x+b.w,b.y+b.h,hot?0xff416965:nav?0xff284647:0xff1e343a);
            if(hot) g.renderOutline(b.x,b.y,b.w,b.h,GOLD);
            if(nav) {
                int i=b.id-Panel.MAX;
                String s=i==Frontier.TABS.length?"刷新":Frontier.TABS[i];
                label(g,s,b.x+Math.max(2,(b.w-font.width(s))/2),b.y+5,hot?GOLD:INK,b.w-3);
            } else {
                ItemStack item=menu.icon(b.id);
                boolean info=item.has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
                boolean glyph=grid&&(menu.columns()==3||item.getHoverName().getString().startsWith("符位 "));
                String glyphName=glyph?item.getHoverName().getString():"";
                int split=glyphName.lastIndexOf(" · ");
                String symbol=split<0?"":glyphName.substring(split+3);
                boolean written=glyph&&!symbol.equals("空")&&!symbol.isBlank();
                if(written){
                    g.fill(b.x+1,b.y+1,b.x+b.w-1,b.y+b.h-1,hot?0xff47746f:0xff294d4f);
                    g.renderOutline(b.x,b.y,b.w,b.h,hot?GOLD:TEAL);
                }
                if(!grid||b.w>=17)drawIcon(g,item,b.x+(grid?(b.w-16)/2:3),b.y+(b.h-16)/2-(written?4:0));
                if(written)label(g,symbol,b.x+(b.w-font.width(symbol))/2,b.y+b.h-11,GOLD,b.w-2);
                if(!grid) label(g,item.getHoverName().getString(),b.x+23,b.y+(b.h-8)/2,info?TEAL:INK,b.w-25);
            }
        }
        if(picked>=0&&picked<Panel.MAX&&picked!=focus){focus=picked;descScroll=0;}
        if(focus<0||focus>=menu.size())focus=0;
        int a=left+span+5,tw=right-a-11,bt=bottom-42;
        g.fill(a-4,firstY,a-3,bt+5,EDGE);
        ItemStack selected=menu.icon(focus);
        if(!selected.isEmpty()){
            drawIcon(g,selected,a+2,firstY+1);
            String name=selected.getHoverName().getString();
            List<FormattedCharSequence> lines=new ArrayList<>();
            lines.addAll(font.split(Component.literal(name),tw-3));
            int titleLines=lines.size();
            for(Component l:selected.getOrDefault(DataComponents.LORE,ItemLore.EMPTY).lines())lines.addAll(font.split(l,tw-3));
            int count=Math.max(1,(bt-24-firstY)/11);
            descMax=Math.max(0,lines.size()-count);
            descScroll=Math.min(descScroll,descMax);
            for(int i=0;i<count&&i+descScroll<lines.size();i++)
                g.drawString(font,lines.get(i+descScroll),a+2,firstY+23+i*11,i+descScroll<titleLines?GOLD:INK,false);
            String hint=descMax>0?"滚轮  阅读":selected.has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)?"记录":"单击  执行";
            label(g,hint,a+3,bt-3,TEAL,tw-2);
        }
        int maxIndex=-1;
        for(Box b:boxes)if(b.id<Panel.MAX)maxIndex=Math.max(maxIndex,b.id);
        if(!message&&(scroll>0||maxIndex<menu.size()-1))label(g,"滚轮  翻页",right-131,topPos+9,TEAL,61);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        int delta=dy>0?-1:1;
        if(x>=left+span)descScroll=Math.clamp(descScroll+delta,0,descMax);
        else scroll=Math.max(0,scroll+delta);
        return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==0&&minecraft!=null&&minecraft.gameMode!=null)for(Box b:boxes)if(b.has(mx,my)){
            if(b.id<Panel.MAX&&menu.icon(b.id).has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE))return true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK,.75f));
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,b.id);
            return true;
        }
        return true;
    }
    @Override public boolean mouseReleased(double mx,double my,int button){return true;}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){return true;}
    @Override protected void renderBg(GuiGraphics g,float pt,int mx,int my){}
}
