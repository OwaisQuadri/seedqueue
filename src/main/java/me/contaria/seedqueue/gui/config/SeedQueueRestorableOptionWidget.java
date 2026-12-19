package me.contaria.seedqueue.gui.config;

import me.contaria.speedrunapi.config.api.SpeedrunOption;
import me.contaria.speedrunapi.util.TextUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.AbstractButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SeedQueueRestorableOptionWidget<T> extends AbstractButtonWidget implements ParentElement {
    private final SpeedrunOption<T> option;
    private final T defaultValue;
    private final AbstractButtonWidget valueWidget;
    private final ButtonWidget restoreDefaultButton;

    @Nullable
    private Element focused;
    private boolean isDragging;

    public SeedQueueRestorableOptionWidget(SpeedrunOption<T> option, T defaultValue, AbstractButtonWidget valueWidget, Runnable showOptionValue) {
        super(0, 0, 150, 20, TextUtil.empty());
        this.option = option;
        this.defaultValue = defaultValue;
        this.valueWidget = valueWidget;
        this.restoreDefaultButton = new ButtonWidget(0, 0, 20, 20, TextUtil.literal("↺"), button -> {
            this.option.set(this.defaultValue);
            showOptionValue.run();
        }, (button, matrices, mouseX, mouseY) -> {
            Screen screen = MinecraftClient.getInstance().currentScreen;
            if (screen != null) {
                screen.renderTooltip(matrices, TextUtil.translatable("seedqueue.menu.config.restoreDefault"), mouseX, mouseY);
            }
        });
    }

    @Override
    public Optional<Element> hoveredElement(double mouseX, double mouseY) {
        return ParentElement.super.hoveredElement(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return ParentElement.super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return ParentElement.super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return ParentElement.super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return ParentElement.super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return ParentElement.super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return ParentElement.super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int keyCode) {
        return ParentElement.super.charTyped(chr, keyCode);
    }

    @Override
    public void setInitialFocus(@Nullable Element element) {
        ParentElement.super.setInitialFocus(element);
    }

    @Override
    public void focusOn(@Nullable Element element) {
        ParentElement.super.focusOn(element);
    }

    @Override
    public boolean changeFocus(boolean lookForwards) {
        return ParentElement.super.changeFocus(lookForwards);
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.valueWidget.x = this.x;
        this.valueWidget.y = this.y;
        this.valueWidget.render(matrices, mouseX, mouseY, delta);
        this.restoreDefaultButton.x = this.x + this.width - this.restoreDefaultButton.getWidth();
        this.restoreDefaultButton.y = this.y;
        this.restoreDefaultButton.active = !this.defaultValue.equals(this.option.get());
        this.restoreDefaultButton.render(matrices, mouseX, mouseY, delta);
    }

    @Override
    public List<? extends Element> children() {
        List<Element> children = new ArrayList<>();
        children.add(this.valueWidget);
        children.add(this.restoreDefaultButton);
        return children;
    }

    @Override
    public final boolean isDragging() {
        return this.isDragging;
    }

    @Override
    public final void setDragging(boolean dragging) {
        this.isDragging = dragging;
    }

    @Override
    @Nullable
    public Element getFocused() {
        return this.focused;
    }

    @Override
    public void setFocused(@Nullable Element focused) {
        this.focused = focused;
    }
}
