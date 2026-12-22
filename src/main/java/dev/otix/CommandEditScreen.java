package dev.otix;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Platz anklicken, dann Befehl und Icon-Item eintragen. */
public class CommandEditScreen extends Screen {
	private int selected = 0;
	private EditBox command, item;

	public CommandEditScreen() {
		super(Component.literal("Otix Befehle"));
	}

	@Override
	protected void init() {
		command = new EditBox(font, width / 2 - 100, height / 2 + 20, 200, 20, Component.literal("Befehl"));
		command.setMaxLength(200);
		item = new EditBox(font, width / 2 - 100, height / 2 + 58, 200, 20, Component.literal("Item"));
		item.setMaxLength(100);
		select(selected);
		command.setResponder(text -> CommandButtons.COMMANDS[selected] = text);
		item.setResponder(text -> CommandButtons.ITEMS[selected] = text);
		addRenderableWidget(command);
		addRenderableWidget(item);
	}

	private void select(int i) {
		// Werte zuerst lesen, da setValue den Responder auslöst
		String c = CommandButtons.COMMANDS[i], it = CommandButtons.ITEMS[i];
		selected = i;
		command.setValue(c);
		item.setValue(it);
	}

	private int slotX(int i) {
		return width / 2 - 86 + (i % 7) * 25;
	}

	private int slotY(int i) {
		return height / 2 - 56 + (i / 7) * 30;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.centeredText(font, "Oben 1. Reihe, unten 2. Reihe. ESC speichert.", width / 2, height / 2 - 74, 0xFFF2F4F7);
		for (int i = 0; i < CommandButtons.COUNT; i++) {
			OtixScreen.rounded(g, slotX(i), slotY(i), 22, 22, 5, i == selected ? 0xFF8B45E0 : 0xFF17111F);
			if (!CommandButtons.COMMANDS[i].isBlank()) g.item(CommandButtons.icon(i), slotX(i) + 3, slotY(i) + 3);
		}
		g.text(font, "Befehl (z. B. spawn)", width / 2 - 100, height / 2 + 9, 0xFF9A8BAD, false);
		g.text(font, "Icon (z. B. compass)", width / 2 - 100, height / 2 + 47, 0xFF9A8BAD, false);
		super.extractRenderState(g, mx, my, delta);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		for (int i = 0; i < CommandButtons.COUNT; i++) {
			if (event.x() >= slotX(i) && event.x() < slotX(i) + 22 && event.y() >= slotY(i) && event.y() < slotY(i) + 22) {
				select(i);
				return true;
			}
		}
		return super.mouseClicked(event, doubled);
	}

	@Override
	public void removed() {
		CommandButtons.save();
	}
}
