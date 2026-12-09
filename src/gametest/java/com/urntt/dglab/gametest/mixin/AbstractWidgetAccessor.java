package com.urntt.dglab.gametest.mixin;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Gives the game tests a widget's tooltip, which vanilla keeps to itself.
 */
@Mixin(AbstractWidget.class)
public interface AbstractWidgetAccessor {
	@Accessor("tooltip")
	WidgetTooltipHolder dglabGametest$tooltip();
}
