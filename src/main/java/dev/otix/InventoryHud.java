package dev.otix;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Inventar-HUD mit gespeicherter Position und Größe. */
public final class InventoryHud {
	public static boolean enabled = true, hotbar = false;
	public static int x = 10, y = 10;
	public static int mobLimit = 0; // Fishing: Stopp bei so vielen Mobs, 0 = aus
	public static float scale = 1f;

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("otix-hud.properties");

	public static int width() {
		return 9 * 18 + 8;
	}

	public static int height() {
		return (hotbar ? 4 : 3) * 18 + 20;
	}

	public static void draw(GuiGraphicsExtractor g, Minecraft client) {
		if (client.player == null) return;
		// im sichtbaren Bereich halten
		x = Math.max(0, Math.min(x, g.guiWidth() - Math.round(width() * scale)));
		y = Math.max(0, Math.min(y, g.guiHeight() - Math.round(height() * scale)));

		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		OtixScreen.rounded(g, 0, 0, width(), height(), 6, 0xD00E0A15);
		g.text(client.font, "Inventar", 6, 5, 0xFF8B45E0, false);

		// Slots 9-35 sind das Inventar, 0-8 die Hotbar
		int slots = hotbar ? 36 : 27;
		for (int i = 0; i < slots; i++) {
			int sx = 4 + (i % 9) * 18, sy = 16 + (i / 9) * 18;
			g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x6045206E);
			ItemStack stack = client.player.getInventory().getItem(i < 27 ? i + 9 : i - 27);
			if (!stack.isEmpty()) {
				g.item(stack, sx + 1, sy + 1);
				g.itemDecorations(client.font, stack, sx + 1, sy + 1);
			}
		}
		g.pose().popMatrix();
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader in = Files.newBufferedReader(FILE)) {
			Properties p = new Properties();
			p.load(in);
			mobLimit = Integer.parseInt(p.getProperty("mobLimit", "0"));
			enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
			hotbar = Boolean.parseBoolean(p.getProperty("hotbar", "false"));
			x = Integer.parseInt(p.getProperty("x", "10"));
			y = Integer.parseInt(p.getProperty("y", "10"));
			scale = Float.parseFloat(p.getProperty("scale", "1"));
		} catch (IOException | NumberFormatException e) {
			System.err.println("Otix: HUD-Einstellungen nicht lesbar: " + e);
		}
	}

	public static void save() {
		Properties p = new Properties();
		p.setProperty("mobLimit", String.valueOf(mobLimit));
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("hotbar", String.valueOf(hotbar));
		p.setProperty("x", String.valueOf(x));
		p.setProperty("y", String.valueOf(y));
		p.setProperty("scale", String.valueOf(scale));
		try (Writer out = Files.newBufferedWriter(FILE)) {
			p.store(out, "Otix HUD");
		} catch (IOException e) {
			System.err.println("Otix: HUD-Einstellungen nicht gespeichert: " + e);
		}
	}
}
