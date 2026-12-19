package me.contaria.seedqueue.gui.config;

import me.contaria.speedrunapi.config.api.SpeedrunOption;
import me.contaria.speedrunapi.util.TextUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import org.lwjgl.glfw.GLFW;

public class SeedQueueNumberTextFieldWidget extends TextFieldWidget {
    private final SpeedrunOption<Integer> option;

    public SeedQueueNumberTextFieldWidget(SpeedrunOption<Integer> option, int min, int max, int defaultValue) {
        super(MinecraftClient.getInstance().textRenderer, 0, 0, 125, 20, TextUtil.empty());
        this.option = option;
        this.setText(String.valueOf(option.get()));
        this.setChangedListener(text -> this.option.set(SeedQueueNumberEntry.parseClamped(text, min, max, defaultValue)));
    }

    public void showOptionValue() {
        String optionText = String.valueOf(this.option.get());
        if (!optionText.equals(this.getText())) {
            this.setText(optionText);
        }
    }

    private boolean isInScreenFocusPath() {
        Element element = MinecraftClient.getInstance().currentScreen;
        while (element instanceof ParentElement) {
            element = ((ParentElement) element).getFocused();
            if (element == this) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.isActive() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            this.setSelected(false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (this.isFocused() && !this.isInScreenFocusPath()) {
            this.setSelected(false);
        }
        if (!this.isFocused()) {
            this.showOptionValue();
        }
        super.renderButton(matrices, mouseX, mouseY, delta);
    }
}
