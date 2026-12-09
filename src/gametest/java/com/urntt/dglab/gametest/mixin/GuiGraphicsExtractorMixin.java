package com.urntt.dglab.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.urntt.dglab.gametest.DrawnTooltips;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Tells {@link DrawnTooltips} where vanilla places each tooltip it draws. Only the client game tests load it; the
 * placement itself stays vanilla's.
 */
@Mixin(GuiGraphicsExtractor.class)
abstract class GuiGraphicsExtractorMixin {
	@WrapOperation(method = "tooltip", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
	private Vector2ic dglabGametest$recordTooltip(final ClientTooltipPositioner positioner, final int screenWidth,
			final int screenHeight, final int x, final int y, final int textWidth, final int textHeight,
			final Operation<Vector2ic> original, @Local(argsOnly = true) final List<ClientTooltipComponent> lines) {
		Vector2ic position = original.call(positioner, screenWidth, screenHeight, x, y, textWidth, textHeight);
		DrawnTooltips.record(position.x(), position.y(), textWidth, textHeight, lines.size(), screenWidth, screenHeight);
		return position;
	}
}
