package dev.realm.industry.client;

import dev.realm.industry.PressMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Stock counters and control buttons intentionally need no bespoke textures or client authority. */
public final class PressScreen extends AbstractContainerScreen<PressMenu> {
    private Button processButton;
    public PressScreen(PressMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 254;
        imageHeight = 265;
    }
    @Override protected void init() {
        super.init();
        add("开始 / 接过值守", 0, 8, 105);
        add("交回居民", 1, 132, 105);
        add("暂停 / 恢复", 2, 8, 130);
        add("结束值守", 6, 132, 130);
        add("投入当前工艺原料", 4, 8, 155);
        add("取出成品", 3, 132, 155);
        add("退回未加工原料", 5, 8, 180);
        addRenderableWidget(Button.builder(Component.literal("关闭"), b -> onClose()).bounds(leftPos + 132, topPos + 180, 114, 20).build());
        processButton = addRenderableWidget(Button.builder(processLabel(), b -> {
            if (minecraft != null && minecraft.gameMode != null)
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, PressMenu.CYCLE_PROCESS);
        }).bounds(leftPos + 8, topPos + 205, 238, 20).build());
    }
    private Component processLabel() {
        return Component.translatable("menu.realmindustry.press.process", menu.process() == null
                ? Component.translatable("menu.realmindustry.press.state.unknown_process") : menu.process().label());
    }
    @Override protected void containerTick() {
        super.containerTick();
        if (processButton != null) processButton.setMessage(processLabel());
    }
    private void add(String label, int action, int x, int y) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        }).bounds(leftPos + x, topPos + y, 114, 20).build());
    }
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xff263238);
        graphics.fill(leftPos + 2, topPos + 2, leftPos + imageWidth - 2, topPos + imageHeight - 2, 0xffe7dfcc);
    }
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, 8, 0x202020, false);
        graphics.drawString(font, "模式：" + (menu.value(5) == 1 ? "玩家值守" : "居民接班")
            + "  动力：" + menu.value(3) + " / 16 RPM", 8, 27, 0x202020, false);
        graphics.drawString(font, "原料 " + menu.value(0) + "/64  →  成品 " + menu.value(1) + "/64", 8, 43, 0x202020, false);
        graphics.drawString(font, "进度 " + menu.value(2) + "/100  " + (menu.value(4) == 1 ? "手动暂停" : ""), 8, 59, 0x202020, false);
        graphics.drawString(font, Component.translatable("menu.realmindustry.press.status_with_citizen",
                PressMenu.stateLabel(menu.value(10)), menu.citizenId()), 8, 75, 0x203060, false);
        graphics.drawString(font, menu.value(6) == 0 ? "当前无人值守" : menu.value(7) == 1 ? "当前由你值守" : "其他玩家正在值守", 8, 90, 0x503020, false);
        graphics.drawString(font, "值守须在 2.5 格内；关面板 / 离开即停止。", 8, 235, 0x404040, false);
        graphics.drawString(font, "切工艺须清空机器和工人在途料，并结束值守。", 8, 249, 0x404040, false);
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
