package dev.otix;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** HUD mit der Maus verschieben, mit dem Mausrad skalieren. */
public class HudEditScreen extends Screen {
	private boolean dragging;
	private double grabX, grabY;

	public HudEditScreen() {
		super(Component.literal("Otix HUD"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		InventoryHud.draw(g, minecraft);
		g.centeredText(font, "Ziehen: verschieben | Mausrad: Größe", width / 2, height - 52, 0xFFF2F4F7);
		g.centeredText(font, "Linksklick hier: Hotbar an/aus | Rechtsklick: zurücksetzen | ESC: speichern",
				width / 2, height - 40, 0xFF9A8BAD);
		super.extractRenderState(g, mx, my, delta);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		double mx = event.x(), my = event.y();
		float s = InventoryHud.scale;
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			InventoryHud.x = 10;
			InventoryHud.y = 10;
			InventoryHud.scale = 1f;
		} else if (mx >= InventoryHud.x && mx < InventoryHud.x + InventoryHud.width() * s
				&& my >= InventoryHud.y && my < InventoryHud.y + InventoryHud.height() * s) {
			dragging = true;
			grabX = mx - InventoryHud.x;
			grabY = my - InventoryHud.y;
		} else if (my >= height - 44 && my < height - 28) {
			InventoryHud.hotbar = !InventoryHud.hotbar;
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging) {
			InventoryHud.x = (int) (event.x() - grabX);
			InventoryHud.y = (int) (event.y() - grabY);
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		float next = InventoryHud.scale + (float) Math.signum(sy) * 0.1f;
		InventoryHud.scale = Math.max(0.5f, Math.min(3f, next));
		return true;
	}

	@Override
	public void removed() {
		InventoryHud.save();
	}
}
