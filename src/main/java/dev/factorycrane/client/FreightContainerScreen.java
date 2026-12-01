package dev.factorycrane.client;

import dev.factorycrane.FreightContainerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;

final class FreightContainerScreen extends ContainerScreen {
    private final FreightContainerMenu freight;
    private Button previous, next;
    private int requestedPage = -1;

    FreightContainerScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        freight = (FreightContainerMenu) menu;
    }

    @Override protected void init() {
        super.init();
        previous = pageButton(110, "<", "gui.factorycrane.freight_previous", -1);
        next = pageButton(158, ">", "gui.factorycrane.freight_next", 1);
        refreshButtons();
    }

    private Button pageButton(int x, String glyph, String hint, int delta) {
        var button = Button.builder(Component.literal(glyph), ignored -> requestPage(freight.page() + delta))
            .bounds(leftPos + x, topPos + 3, 12, 13)
            .tooltip(Tooltip.create(Component.translatable(hint))).build();
        return addRenderableWidget(button);
    }

    private void requestPage(int page) {
        if (requestedPage != -1 || page < 0 || page >= freight.pageCount()) return;
        requestedPage = page;
        refreshButtons();
        minecraft.gameMode.handleInventoryButtonClick(freight.containerId, page);
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (requestedPage == freight.page()) requestedPage = -1;
        refreshButtons();
    }

    private void refreshButtons() {
        previous.active = requestedPage == -1 && freight.page() > 0;
        next.active = requestedPage == -1 && freight.page() + 1 < freight.pageCount();
    }

    @Override protected void slotClicked(Slot slot, int id, int button, ClickType type) {
        if (requestedPage == -1 || requestedPage == freight.page()) super.slotClicked(slot, id, button, type);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), 98), titleLabelX, titleLabelY, 0x404040, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
        var page = (freight.page() + 1) + "/" + freight.pageCount();
        graphics.drawString(font, page, 140 - font.width(page) / 2, 6, 0x404040, false);
    }
}
