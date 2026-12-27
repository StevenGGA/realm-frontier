package dev.realm.industry.colony;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Compact workshop management UI; no client-side colony mutation or inventory transfer. */
public final class OperatorHutScreen extends AbstractContainerScreen<OperatorHutMenu> {
    private Button registerButton, assignButton, releaseButton, previousCitizen, nextCitizen, previousPress, nextPress, warehouseButton, shiftButton;

    public OperatorHutScreen(OperatorHutMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 300;
        imageHeight = 265;
        inventoryLabelY = -1000;
    }

    @Override protected void init() {
        super.init();
        registerButton = button("登记工棚", 184, 28, 100, OperatorHutMenu.REGISTER);
        previousCitizen = button("上一位", 16, 91, 66, OperatorHutMenu.PREVIOUS_CITIZEN);
        nextCitizen = button("下一位", 218, 91, 66, OperatorHutMenu.NEXT_CITIZEN);
        previousPress = button("上一台", 16, 146, 66, OperatorHutMenu.PREVIOUS_PRESS);
        nextPress = button("下一台", 218, 146, 66, OperatorHutMenu.NEXT_PRESS);
        assignButton = button("分配工人到工位", 16, 183, 132, OperatorHutMenu.ASSIGN);
        releaseButton = button("解除当前岗位", 152, 183, 132, OperatorHutMenu.RELEASE);
        warehouseButton = button(warehouseLabel(), 16, 210, 132, OperatorHutMenu.TOGGLE_WAREHOUSE);
        shiftButton = button(shiftLabel(), 152, 210, 132, OperatorHutMenu.TOGGLE_SHIFT);
    }

    private Button button(String text, int x, int y, int width, int action) {
        return button(Component.literal(text), x, y, width, action);
    }

    private Button button(Component text, int x, int y, int width, int action) {
        return addRenderableWidget(Button.builder(text, ignored -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        }).bounds(leftPos + x, topPos + y, width, 20).build());
    }

    private Component shiftLabel() {
        return Component.translatable(menu.nightShift()
                ? "menu.realmindustry.operator_hut.shift.night" : "menu.realmindustry.operator_hut.shift.day");
    }

    private Component warehouseLabel() {
        return Component.translatable(menu.warehouseEnabled()
                ? "menu.realmindustry.operator_hut.warehouse.on" : "menu.realmindustry.operator_hut.warehouse.off");
    }

    @Override protected void containerTick() {
        super.containerTick();
        registerButton.active = !menu.isBuilt();
        registerButton.setMessage(Component.literal(menu.isBuilt() ? "工棚已登记" : "登记工棚"));
        previousCitizen.active = nextCitizen.active = menu.citizenCount() > 0;
        previousPress.active = nextPress.active = menu.pressCount() > 0;
        assignButton.active = menu.canAssign();
        releaseButton.active = menu.assignedCitizenId() > 0;
        warehouseButton.active = menu.isBuilt();
        warehouseButton.setMessage(warehouseLabel());
        shiftButton.active = menu.isBuilt();
        shiftButton.setMessage(shiftLabel());
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xff18212d);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + 23, 0xff304153);
        graphics.fill(leftPos + 10, topPos + 62, leftPos + 290, topPos + 114, 0xff243341);
        graphics.fill(leftPos + 10, topPos + 117, leftPos + 290, topPos + 169, 0xff243341);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, "冲压工棚 · 殖民地 #" + menu.colonyId(), 12, 8, 0xffe9f1fa, false);
        graphics.drawString(font, menu.isBuilt() ? "已登记 · 可安排一名工人" : "手工建造 · 合成材料已包含费用", 16, 31, 0xffd3dde8, false);
        graphics.drawString(font, "当前岗位：" + (menu.assignedCitizenId() > 0 ? "居民 #" + menu.assignedCitizenId() : "无人"), 16, 47, 0xff9eafc1, false);
        graphics.drawString(font, "待业成年人（工棚 32 格内）", 16, 68, 0xff9eafc1, false);
        String citizen = menu.selectedCitizenId() > 0 ? "居民 #" + menu.selectedCitizenId() : "未选择";
        graphics.drawCenteredString(font, citizen + "  " + menu.selectedCitizenNumber() + "/" + menu.citizenCount(), 150, 97, 0xfff1f6fb);
        graphics.drawString(font, "同殖民地冲压机（工棚 16 格内）", 16, 123, 0xff9eafc1, false);
        String press = menu.hasSelectedPress() ? menu.selectedPressPos().toShortString() : "未选择工位";
        graphics.drawCenteredString(font, press, 150, 136, 0xfff1f6fb);
        graphics.drawCenteredString(font, menu.selectedPressNumber() + "/" + menu.pressCount(), 150, 154, 0xfff1f6fb);
        graphics.drawCenteredString(font, statusText(), 150, 240, 0xffb7c8da);
        graphics.drawCenteredString(font, "可在工棚管理 16 格内工位；材料和成品保留", 150, 252, 0xff8da2b8);
    }

    private String statusText() {
        return switch (menu.statusCode()) {
            case 1 -> "登记完成，现在可以安排居民";
            case 2 -> "岗位已分配，居民将自行前往工位";
            case 3 -> "岗位已解除，居民恢复待业";
            case 4 -> "操作未完成，请查看聊天提示";
            default -> "工作时间、工人、材料和动力齐备后才会加工";
        };
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
