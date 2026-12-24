package dev.otix;

import dev.otix.mixin.ContainerAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Schnellbefehle über und unter dem Inventar. */
public final class CommandButtons {
	public static final int COUNT = 14;
	public static final String[] COMMANDS = new String[COUNT];
	public static final String[] ITEMS = new String[COUNT];
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("otix-buttons.properties");

	public static void init() {
		load();
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof CreativeModeInventoryScreen) return;
			for (int i = 0; i < COUNT; i++) {
				if (!COMMANDS[i].isBlank()) Screens.getWidgets(screen).add(new Button(container, i));
			}
		});
	}

	public static ItemStack icon(int i) {
		Identifier id = Identifier.tryParse(ITEMS[i].trim());
		ItemStack stack = id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(id));
		return stack.isEmpty() ? new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("paper"))) : stack;
	}

	private static final class Button extends AbstractWidget {
		private final AbstractContainerScreen<?> screen;
		private final int index;

		Button(AbstractContainerScreen<?> screen, int index) {
			super(0, 0, 22, 22, Component.literal(COMMANDS[index]));
			this.screen = screen;
			this.index = index;
			setTooltip(Tooltip.create(Component.literal("/" + COMMANDS[index])));
			place();
		}

		// jedes Bild neu setzen, weil das Rezeptbuch das Inventar verschiebt
		private void place() {
			ContainerAccessor pos = (ContainerAccessor) screen;
			setX(pos.otix$left() + (index % 7) * 25 + 2);
			setY(index < 7 ? pos.otix$top() - 24 : pos.otix$top() + pos.otix$height() + 2);
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			place();
			OtixScreen.rounded(g, getX(), getY(), 22, 22, 5, isHovered() ? 0xFF45206E : 0xFF0E0A15);
			g.item(icon(index), getX() + 3, getY() + 3);
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubled) {
			Minecraft client = Minecraft.getInstance();
			if (client.player == null) return;
			// Container zuerst schließen, damit die Paketfolge (Close -> Command) Vanilla-konform ist
			client.player.closeContainer();
			String command = COMMANDS[index].trim();
			client.player.connection.sendCommand(command.startsWith("/") ? command.substring(1) : command);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}

	private static void load() {
		Properties p = new Properties();
		if (Files.exists(FILE)) {
			try (Reader in = Files.newBufferedReader(FILE)) {
				p.load(in);
			} catch (IOException e) {
				System.err.println("Otix: Could not read commands: " + e);
			}
		}
		for (int i = 0; i < COUNT; i++) {
			COMMANDS[i] = p.getProperty(i + ".command", "");
			ITEMS[i] = p.getProperty(i + ".item", "");
		}
	}

	public static void save() {
		Properties p = new Properties();
		for (int i = 0; i < COUNT; i++) {
			p.setProperty(i + ".command", COMMANDS[i]);
			p.setProperty(i + ".item", ITEMS[i]);
		}
		try (Writer out = Files.newBufferedWriter(FILE)) {
			p.store(out, "Otix Commands");
		} catch (IOException e) {
			System.err.println("Otix: Could not save commands: " + e);
		}
	}
}
