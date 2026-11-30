package dev.factorycrane.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import dev.factorycrane.CraneControllerEntity;
import dev.factorycrane.CraneMenu;
import dev.factorycrane.CraneRunway;
import dev.factorycrane.FactoryCrane;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class CraneScreen extends AbstractContainerScreen<CraneMenu> {
    private static final int LIGHT = LightTexture.FULL_BRIGHT;
    private static final int OVERLAY = OverlayTexture.NO_OVERLAY;
    private static final float PITCH = 22;
    private final ItemStack controllerIcon = new ItemStack(FactoryCrane.CONTROLLER.get());
    private final ItemStack railIcon = new ItemStack(FactoryCrane.RAIL.get());
    private Button start;
    private EditBox interval;
    private Button applyTimer, stopTimer;
    private int lastServerInterval = -1;
    private CraneRunway previewRunway;
    private long railScanTick;
    private int nearLast, farLast;

    CraneScreen(CraneMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        imageWidth = CranePanel.WIDTH;
        imageHeight = Math.min(222, height - 12);
        super.init();
        int buttonY = topPos + imageHeight - CranePanel.FOOTER_HEIGHT + 6;
        start = iconButton(leftPos + 8, buttonY, AllIcons.I_PLAY, Component.translatable("gui.factorycrane.start"),
            button -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CraneMenu.START_TRIP));
        iconButton(leftPos + CranePanel.BODY_WIDTH - 25, buttonY, AllIcons.I_CONFIRM, CommonComponents.GUI_DONE,
            button -> onClose());
        int timerY = topPos + imageHeight - CranePanel.FOOTER_HEIGHT - CranePanel.TIMER_HEIGHT;
        String previousInput = interval == null ? "" : interval.getValue();
        var intervalLabel = Component.translatable("gui.factorycrane.interval");
        interval = new EditBox(font, leftPos + 160, timerY + 5, 40, 16, intervalLabel);
        interval.setMaxLength(4);
        interval.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        interval.setTooltip(Tooltip.create(Component.translatable("gui.factorycrane.interval_hint",
            CraneControllerEntity.MAX_INTERVAL_SECONDS)));
        interval.setValue(previousInput);
        addRenderableWidget(interval);
        applyTimer = iconButton(leftPos + 211, timerY + 4, AllIcons.I_CONFIG_SAVE,
            Component.translatable("gui.factorycrane.timer_apply"), button -> {
                int seconds = enteredInterval();
                if (seconds > 0) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CraneMenu.TIMER_INTERVAL_BASE + seconds);
            });
        stopTimer = iconButton(leftPos + 247, timerY + 4, AllIcons.I_STOP, Component.translatable("gui.factorycrane.timer_stop"),
            button -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CraneMenu.TIMER_OFF));
    }

    private int enteredInterval() {
        String input = interval.getValue();
        if (input.isEmpty()) return 0;
        int seconds = Integer.parseInt(input);
        return seconds <= CraneControllerEntity.MAX_INTERVAL_SECONDS ? seconds : 0;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (interval.isFocused() && (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)) {
            if (applyTimer.active) applyTimer.onPress();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private Button iconButton(int x, int y, AllIcons icon, Component label, Button.OnPress action) {
        Button button = new Button(x, y, 18, 18, label, action, narration -> narration.get()) {
            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                var background = !active ? AllGuiTextures.BUTTON_DISABLED
                    : isHovered() && AllKeys.isMouseButtonDown(0) ? AllGuiTextures.BUTTON_DOWN
                    : isHoveredOrFocused() ? AllGuiTextures.BUTTON_HOVER : AllGuiTextures.BUTTON;
                background.render(graphics, getX(), getY());
                icon.render(graphics, getX() + 1, getY() + 1);
            }
        };
        button.setTooltip(Tooltip.create(label));
        return addRenderableWidget(button);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawCenteredString(font, title, CranePanel.BODY_WIDTH / 2, 3, 0xffeeeeee);
        graphics.drawString(font, start.getMessage(), 31, imageHeight - 19, 0xff404040, false);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int left = leftPos + 4, right = leftPos + CranePanel.BODY_WIDTH - 4;
        int top = topPos + CranePanel.TITLE_HEIGHT + CranePanel.INFO_HEIGHT;
        int bottom = topPos + imageHeight - CranePanel.FOOTER_HEIGHT - CranePanel.TIMER_HEIGHT;
        CranePanel.draw(graphics, leftPos, topPos, imageHeight);
        start.active = false;
        applyTimer.active = stopTimer.active = false;
        if (minecraft.level == null || !(minecraft.level.getBlockEntity(menu.controller()) instanceof CraneControllerEntity crane))
            return;

        CraneRunway runway = crane.visualRunway();
        if (lastServerInterval != crane.intervalSeconds()) {
            if (lastServerInterval < 0 || interval.getValue().equals(Integer.toString(lastServerInterval)))
                interval.setValue(Integer.toString(crane.intervalSeconds()));
            lastServerInterval = crane.intervalSeconds();
        }
        boolean editable = minecraft.player.mayBuild();
        interval.setEditable(editable);
        int entered = enteredInterval();
        applyTimer.active = editable && entered > 0 && (!crane.timerEnabled() || crane.intervalSeconds() != entered);
        stopTimer.active = editable && crane.timerEnabled();
        var timerStatus = !crane.timerEnabled() ? Component.translatable("gui.factorycrane.timer_off")
            : crane.isWorking() ? Component.translatable("gui.factorycrane.timer_wait")
            : Component.translatable("gui.factorycrane.timer_next", crane.secondsUntilDeparture(minecraft.level.getGameTime()));
        graphics.drawString(font, timerStatus, leftPos + 9, bottom + 9, 0xff404040, false);
        var intervalLabel = interval.getMessage();
        graphics.drawString(font, intervalLabel, leftPos + 155 - font.width(intervalLabel), bottom + 9, 0xff404040, false);
        int infoY = topPos + CranePanel.TITLE_HEIGHT;
        graphics.renderFakeItem(controllerIcon, leftPos + 15, infoY + 7);
        graphics.renderFakeItem(railIcon, leftPos + 246, infoY + 7);
        var status = Component.translatable(runway == null ? "gui.factorycrane.unassembled"
            : crane.isWorking() ? "gui.factorycrane.working" : "gui.factorycrane.idle");
        graphics.drawString(font, status, leftPos + 38, infoY + 10, 0xffeeeeee);
        var span = Component.translatable("gui.factorycrane.span", runway == null ? "—" : Math.abs(runway.span()));
        graphics.drawString(font, span, leftPos + 238 - font.width(span), infoY + 10, 0xfff5f1e7);
        if (runway != null && (railScanTick != minecraft.level.getGameTime() || !runway.equals(previewRunway))) {
            nearLast = lastRail(runway, 0, 1);
            farLast = lastRail(runway, runway.span(), 0);
            railScanTick = minecraft.level.getGameTime();
        }
        previewRunway = runway;
        start.active = editable && crane.pickupPoint() != null && !crane.isWorking();
        if (runway == null) {
            var hint = Component.translatable("gui.factorycrane.assemble");
            var lines = font.split(hint, right - left - 12);
            int hintHeight = lines.size() * font.lineHeight + 6;
            int y = bottom - hintHeight;
            for (var line : lines) {
                graphics.drawCenteredString(font, line, (left + right) / 2, y, 0xffd1d9dd);
                y += font.lineHeight;
            }
            bottom -= hintHeight;
        }

        BlockPos base = crane.getBlockPos();
        AABB bounds = new AABB(base);
        if (runway != null) {
            bounds = bounds.minmax(new AABB(runway.at(nearLast, 0)))
                .minmax(new AABB(runway.at(Math.max(0, farLast), runway.span())));
            Vec3 hook = crane.visualPosition(partialTick);
            if (hook != null) {
                bounds = bounds.minmax(new AABB(hook.add(0, -crane.headDrop(), 0), hook.add(1, 1, 1)));
                var shape = crane.cargoShape();
                if (shape != null) bounds = bounds.minmax(new AABB(shape.min()).minmax(new AABB(shape.max())).move(hook));
            }
        }
        // Project the dimensions of the entire assembly onto the two screen axes.
        float yaw = runway != null && runway.forward().getAxis() == Direction.Axis.X ? -60 : 30;
        double c = Math.abs(Math.cos(Math.toRadians(yaw))), s = Math.abs(Math.sin(Math.toRadians(yaw)));
        double projectedWidth = c * bounds.getXsize() + s * bounds.getZsize();
        double depth = s * bounds.getXsize() + c * bounds.getZsize();
        double projectedHeight = Math.cos(Math.toRadians(PITCH)) * bounds.getYsize() + Math.sin(Math.toRadians(PITCH)) * depth;
        float scale = (float) Math.min((right - left - 16) / projectedWidth, (bottom - top - 12) / projectedHeight);
        Vec3 center = bounds.getCenter().subtract(Vec3.atLowerCornerOf(base));
        var pose = graphics.pose();
        graphics.enableScissor(left, top, right, bottom);
        graphics.flush();
        pose.pushPose();
        try {
            pose.translate((left + right) * .5, (top + bottom) * .5, 150);
            pose.scale(scale, -scale, scale);
            pose.mulPose(Axis.XP.rotationDegrees(PITCH));
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.translate(-center.x, -center.y, -center.z);
            Lighting.setupFor3DItems();
            var blocks = minecraft.getBlockRenderer();
            blocks.renderSingleBlock(crane.getBlockState(), pose, graphics.bufferSource(), LIGHT, OVERLAY);
            if (runway != null) {
                drawRails(graphics, runway, 0, 1, nearLast);
                drawRails(graphics, runway, runway.span(), 0, farLast);
                if (minecraft.getBlockEntityRenderDispatcher().getRenderer(crane) instanceof CraneRenderer renderer)
                    renderer.renderAssembly(crane, partialTick, pose, graphics.bufferSource(), pos -> LIGHT, OVERLAY, true);
            }
            graphics.bufferSource().endBatch();
        } finally {
            pose.popPose();
            graphics.disableScissor();
        }
    }

    private int lastRail(CraneRunway runway, int across, int first) {
        int along = first;
        for (; along < CraneRunway.RANGE; along++) {
            var pos = runway.at(along, across);
            if (!minecraft.level.hasChunkAt(pos)) break;
            var state = minecraft.level.getBlockState(pos);
            if (!state.is(FactoryCrane.RAIL.get())
                || state.getValue(BlockStateProperties.HORIZONTAL_AXIS) != runway.forward().getAxis()) break;
        }
        return along - 1;
    }

    private void drawRails(GuiGraphics graphics, CraneRunway runway, int across, int first, int last) {
        if (first > last) return;
        var pose = graphics.pose();
        var forward = runway.forward();
        var offset = runway.at(first, across).subtract(runway.base());
        Block rail = FactoryCrane.RAIL.get();
        var state = rail.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, forward.getAxis());
        pose.pushPose();
        pose.translate(offset.getX(), 0, offset.getZ());
        for (int along = first; along <= last; along++) {
            minecraft.getBlockRenderer().renderSingleBlock(state, pose, graphics.bufferSource(), LIGHT, OVERLAY);
            pose.translate(forward.getStepX(), 0, forward.getStepZ());
        }
        pose.popPose();
    }
}
