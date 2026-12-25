package dev.otix;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Menü im Stil von Stray (github.com/camberX/Stray, CC0). */
public class OtixScreen extends Screen {
	private static final int W = 300, H = 195, SIDE = 88;
	private static final int ACCENT = 0xFF8B45E0, WINDOW = 0xFF0E0A15, SIDEBAR = 0xFF1C1230,
			PILL = 0xFF45206E, CARD = 0xFF17111F, HOVER = 0xFF20182C, TEXT = 0xFFF2F4F7,
			MUTED = 0xFF9A8BAD, OFF = 0xFF463A56;

	private final OtixClient mod;
	private final KeyMapping menuKey;
	private int left, top;
	private static final int FISHING = 0, GUI = 1, NUCLEUS = 2, TERMINALS = 3, MACROS = 4;
	private static final String[] TABS = {"Fishing", "GUI", "Nucleus", "Terminals", "Macros"};
	private static int tab = FISHING; // zuletzt geöffneter Tab

	public OtixScreen(OtixClient mod, KeyMapping menuKey) {
		super(Component.literal("Otix"));
		this.mod = mod;
		this.menuKey = menuKey;
	}

	@Override
	public boolean isPauseScreen() {
		return false; // Angeln läuft weiter
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		left = (width - W) / 2;
		top = (height - H) / 2;

		rounded(g, left, top, W, H, 8, WINDOW);
		rounded(g, left, top, SIDE, H, 8, SIDEBAR);
		g.text(font, "OTIX", left + 12, top + 12, ACCENT, false);
		rounded(g, left + 6, top + 32 + tab * 20, SIDE - 12, 16, 7, PILL);
		for (int i = 0; i < TABS.length; i++) {
			g.text(font, TABS[i], left + 14, top + 36 + i * 20, TEXT, false);
		}
		String version = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("otix")
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
		g.text(font, "v" + version, left + 12, top + H - 16, MUTED, false);

		g.text(font, TABS[tab], left + SIDE + 10, top + 12, TEXT, false);
		if (tab == MACROS) {
			MacroEngine.Macro m = MacroEngine.selected();
			card(g, 0, "Selected", mx, my);
			String mName = m != null ? "<  " + font.plainSubstrByWidth(m.name, 75) + "  >" : "-";
			g.text(font, mName, left + W - 16 - font.width(mName), rowY(0) + 9, ACCENT, false);
			card(g, 1, "Enabled", mx, my);
			toggle(g, 1, m != null && m.enabled);
			card(g, 2, "Loop", mx, my);
			toggle(g, 2, m != null && m.loop);
			card(g, 3, MacroEngine.isRunning() ? "Stop Macro" : "Run Macro", mx, my);
			String runState = MacroEngine.isRunning() ? "Running" : ">";
			g.text(font, runState, left + W - 16 - font.width(runState), rowY(3) + 9, ACCENT, false);
			card(g, 4, "Edit / Record", mx, my);
			g.text(font, ">", left + W - 22, rowY(4) + 9, ACCENT, false);
		} else if (tab == TERMINALS) {
			card(g, 0, "Auto-Open", mx, my);
			toggle(g, 0, TerminalOpener.enabled);
		} else if (tab == NUCLEUS) {
			card(g, 0, "Nucleus Gamble", mx, my);
			toggle(g, 0, NucleusRoll.enabled);
			card(g, 1, "Duration", mx, my);
			String duration = "<  " + NucleusRoll.seconds + " s  >";
			g.text(font, duration, left + W - 16 - font.width(duration), rowY(1) + 9, ACCENT, false);
			card(g, 2, "Preview Roll", mx, my);
			g.text(font, ">", left + W - 22, rowY(2) + 9, ACCENT, false);
			card(g, 3, "Last Reward", mx, my);
			String win = font.plainSubstrByWidth(NucleusRoll.lastWin, 100);
			g.text(font, win, left + W - 16 - font.width(win), rowY(3) + 9, MUTED, false);
		} else if (tab == GUI) {
			card(g, 0, "Inventory HUD", mx, my);
			toggle(g, 0, InventoryHud.enabled);
			card(g, 1, "Edit HUD", mx, my);
			g.text(font, ">", left + W - 22, rowY(1) + 9, ACCENT, false);
			card(g, 2, "Quick Commands", mx, my);
			g.text(font, ">", left + W - 22, rowY(2) + 9, ACCENT, false);
		} else {
			card(g, 0, "Auto-Fishing", mx, my);
			toggle(g, 0, mod.active);
			card(g, 1, "Reel in on land", mx, my);
			toggle(g, 1, mod.reelOnGround);
			card(g, 2, "Delay", mx, my);
			String value = "<  " + mod.delay / 20.0 + " s  >";
			g.text(font, value, left + W - 16 - font.width(value), rowY(2) + 9, ACCENT, false);
			card(g, 3, "Mob Limit", mx, my);
			String limit = "<  " + (InventoryHud.mobLimit == 0 ? "Off" : InventoryHud.mobLimit) + "  >";
			g.text(font, limit, left + W - 16 - font.width(limit), rowY(3) + 9, ACCENT, false);
			card(g, 4, "Living Mobs", mx, my);
			String count = String.valueOf(mod.mobs);
			g.text(font, count, left + W - 16 - font.width(count), rowY(4) + 9, MUTED, false);
		}

		super.extractRenderState(g, mx, my, delta);
	}

	private int rowY(int row) {
		return top + 30 + row * 30;
	}

	private boolean over(double mx, double my, int row) {
		return mx >= left + SIDE + 8 && mx < left + W - 8 && my >= rowY(row) && my < rowY(row) + 26;
	}

	private void card(GuiGraphicsExtractor g, int row, String label, int mx, int my) {
		rounded(g, left + SIDE + 8, rowY(row), W - SIDE - 16, 26, 6, over(mx, my, row) ? HOVER : CARD);
		g.text(font, label, left + SIDE + 16, rowY(row) + 9, TEXT, false);
	}

	private void toggle(GuiGraphicsExtractor g, int row, boolean on) {
		int x = left + W - 38, y = rowY(row) + 7;
		rounded(g, x, y, 22, 12, 6, on ? ACCENT : OFF);
		rounded(g, on ? x + 12 : x + 2, y + 2, 8, 8, 4, TEXT);
	}

	/** Gefülltes Rechteck mit runden Ecken, Zeile für Zeile gezeichnet. */
	static void rounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		for (int i = 0; i < r; i++) {
			double d = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(r * r - d * d));
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
			g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, color);
		}
		g.fill(x, y + r, x + w, y + h - r, color);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		double mx = event.x(), my = event.y();
		// Tabs in der Seitenleiste
		boolean guiTab = tab == GUI, nucleusTab = tab == NUCLEUS;
		if (mx >= left + 6 && mx < left + SIDE - 6 && my >= top + 32 && my < top + 30 + TABS.length * 20) {
			tab = Math.min(TABS.length - 1, (int) (my - top - 30) / 20);
		} else if (tab == MACROS && over(mx, my, 0)) {
			MacroEngine.cycle(mx < left + W - 46 ? -1 : 1);
		} else if (tab == MACROS && over(mx, my, 1)) {
			MacroEngine.Macro m = MacroEngine.selected();
			if (m != null) {
				m.enabled = !m.enabled;
				MacroEngine.save();
			}
		} else if (tab == MACROS && over(mx, my, 2)) {
			MacroEngine.Macro m = MacroEngine.selected();
			if (m != null) {
				m.loop = !m.loop;
				MacroEngine.save();
			}
		} else if (tab == MACROS && over(mx, my, 3)) {
			onClose();
			MacroEngine.toggleSelected(minecraft);
		} else if (tab == MACROS && over(mx, my, 4)) {
			minecraft.gui.setScreen(new MacroEditScreen());
		} else if (tab == MACROS) {
			return super.mouseClicked(event, doubled);
		} else if (tab == TERMINALS && over(mx, my, 0)) {
			TerminalOpener.enabled = !TerminalOpener.enabled;
			TerminalOpener.save();
		} else if (tab == TERMINALS) {
			return super.mouseClicked(event, doubled);
		} else if (nucleusTab && over(mx, my, 0)) {
			NucleusRoll.enabled = !NucleusRoll.enabled;
			NucleusRoll.save();
		} else if (nucleusTab && over(mx, my, 1)) {
			int step = mx < left + W - 34 ? -1 : 1;
			NucleusRoll.seconds = Math.max(3, Math.min(10, NucleusRoll.seconds + step));
			NucleusRoll.save();
		} else if (nucleusTab && over(mx, my, 2)) {
			onClose(); // Walze ist ein HUD-Element und liegt sonst unter dem Menü
			NucleusRoll.preview();
		} else if (nucleusTab) {
			return super.mouseClicked(event, doubled);
		} else if (guiTab && over(mx, my, 0)) {
			InventoryHud.enabled = !InventoryHud.enabled;
			InventoryHud.save();
		} else if (guiTab && over(mx, my, 1)) {
			minecraft.gui.setScreen(new HudEditScreen());
		} else if (guiTab && over(mx, my, 2)) {
			minecraft.gui.setScreen(new CommandEditScreen());
		} else if (guiTab) {
			return super.mouseClicked(event, doubled);
		} else if (!guiTab && over(mx, my, 0)) {
			mod.toggle(minecraft, false);
		} else if (!guiTab && over(mx, my, 1)) {
			mod.reelOnGround = !mod.reelOnGround;
		} else if (!guiTab && over(mx, my, 2)) {
			// linke Hälfte des Werts = weniger, rechte = mehr (0,5 bis 3 s)
			int step = mx < left + W - 36 ? -5 : 5;
			mod.delay = Math.max(10, Math.min(60, mod.delay + step));
		} else if (!guiTab && over(mx, my, 3)) {
			// links klicken = weniger, rechts = mehr; rechte Maustaste in 10er-Schritten
			int step = event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT ? 1 : 10;
			if (mx < left + W - 34) step = -step;
			InventoryHud.mobLimit = Math.max(0, Math.min(1000, InventoryHud.mobLimit + step));
			InventoryHud.save();
		} else {
			return super.mouseClicked(event, doubled);
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (menuKey.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
