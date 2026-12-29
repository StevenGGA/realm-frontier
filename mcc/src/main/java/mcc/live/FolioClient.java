package mcc.live;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

final class FolioClient {
    private FolioClient(){}
    static void quest(int n){
        if(n<0||n>=100)return;
        var mc=Minecraft.getInstance();
        long id=0x5200000000010000L+n;
        if(mc.player==null)return;
        if(ClientQuestFile.INSTANCE==null||ClientQuestFile.INSTANCE.getQuest(id)==null){
            mc.player.displayClientMessage(Component.literal("功法任务尚未同步，请稍后重试。"),false);
            return;
        }
        ClientQuestFile.openBookToQuestObject(id);
    }
}
