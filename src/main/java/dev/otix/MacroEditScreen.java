package dev.otix;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Makro-Editor: Name, Chat-Trigger, Steps verwalten und Live-Rekorder starten. */
public class MacroEditScreen extends Screen {
	private static final int W = 320, H = 215;
	private static final int ACCENT = 0xFF8B45E0, WINDOW = 0xFF0E0A15, CARD = 0xFF17111F,
			HOVER = 0xFF20182C, TEXT = 0xFFF2F4F7, MUTED = 0xFF9A8BAD, DANGER = 0xFF9E2A4B;

	private int left, top;
	private EditBox nameBox, triggerBox, stepBox;
	private int scroll = 0;

	public MacroEditScreen() {
		super(Component.literal("Otix Macros"));
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
		if (MacroEngine.macros.isEmpty()) {
			MacroEngine.macros.add(new MacroEngine.Macro());
			MacroEngine.selectedIndex = 0;
		}

		nameBox = new EditBox(font, left + 12, top + 36, 140, 18, Component.literal("Name"));
		nameBox.setMaxLength(40);
		triggerBox = new EditBox(font, left + 160, top + 36, 148, 18, Component.literal("Chat Trigger"));
		triggerBox.setMaxLength(120);
		stepBox = new EditBox(font, left + 12, top + H - 30, 236, 18, Component.literal("Add Step"));
		stepBox.setMaxLength(120);

		syncFields();
		nameBox.setResponder(text -> {
			MacroEngine.Macro m = MacroEngine.selected();
			if (m != null) m.name = text;
		});
		triggerBox.setResponder(text -> {
			MacroEngine.Macro m = MacroEngine.selected();
			if (m != null) m.chatTrigger = text;
		});

		addRenderableWidget(nameBox);
		addRenderableWidget(triggerBox);
		addRenderableWidget(stepBox);
	}

	private void syncFields() {
		MacroEngine.Macro m = MacroEngine.selected();
		nameBox.setValue(m != null ? m.name : "");
		triggerBox.setValue(m != null && m.chatTrigger != null ? m.chatTrigger : "");
		scroll = 0;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		left = (width - W) / 2;
		top = (height - H) / 2;
		OtixScreen.rounded(g, left, top, W, H, 8, WINDOW);

		MacroEngine.Macro m = MacroEngine.selected();
		String header = "Macro " + (MacroEngine.selectedIndex + 1) + "/" + MacroEngine.macros.size();
		g.text(font, header, left + 12, top + 10, TEXT, false);

		// Kleine Aktions-Buttons oben rechts: <, >, +New, Del, Rec
		btn(g, left + 150, top + 6, 18, 16, "<", CARD, mx, my);
		btn(g, left + 170, top + 6, 18, 16, ">", CARD, mx, my);
		btn(g, left + 192, top + 6, 32, 16, "+New", CARD, mx, my);
		btn(g, left + 228, top + 6, 28, 16, "Del", DANGER, mx, my);
		btn(g, left + 260, top + 6, 48, 16, MacroEngine.isRecording() ? "Stop" : "Record",
				MacroEngine.isRecording() ? DANGER : ACCENT, mx, my);

		g.text(font, "Name", left + 12, top + 26, MUTED, false);
		g.text(font, "Chat Trigger (Regex, optional)", left + 160, top + 26, MUTED, false);

		// Step-Liste (max 6 sichtbar)
		int listTop = top + 62;
		int visible = 6;
		if (m != null) {
			for (int i = 0; i < visible; i++) {
				int idx = scroll + i;
				int sy = listTop + i * 19;
				if (idx >= m.steps.size()) break;
				boolean hovered = over(mx, my, left + 12, sy, W - 24, 17);
				OtixScreen.rounded(g, left + 12, sy, W - 24, 17, 4, hovered ? HOVER : CARD);
				String label = (idx + 1) + ". " + m.steps.get(idx).format();
				g.text(font, font.plainSubstrByWidth(label, W - 54), left + 18, sy + 5, TEXT, false);
				g.text(font, "x", left + W - 24, sy + 5, MUTED, false);
			}
			if (m.steps.isEmpty()) {
				g.centeredText(font, "No steps yet. Add below or use Record.", left + W / 2, listTop + 45, MUTED);
			}
		}

		g.text(font, "Step (e.g. HOTBAR 8 | USE | WAIT 5-10 | CLICK_ITEM Claim | COMMAND /craft)",
				left + 12, top + H - 41, MUTED, false);
		btn(g, left + 254, top + H - 30, 54, 18, "+ Add", ACCENT, mx, my);

		super.extractRenderState(g, mx, my, delta);
	}

	private void btn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int color, int mx, int my) {
		OtixScreen.rounded(g, x, y, w, h, 4, over(mx, my, x, y, w, h) && color == CARD ? HOVER : color);
		g.centeredText(font, label, x + w / 2, y + (h - 8) / 2, TEXT);
	}

	private static boolean over(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		double mx = event.x(), my = event.y();
		MacroEngine.Macro m = MacroEngine.selected();

		if (over(mx, my, left + 150, top + 6, 18, 16)) {
			MacroEngine.cycle(-1);
			syncFields();
			return true;
		}
		if (over(mx, my, left + 170, top + 6, 18, 16)) {
			MacroEngine.cycle(1);
			syncFields();
			return true;
		}
		if (over(mx, my, left + 192, top + 6, 32, 16)) {
			MacroEngine.Macro created = new MacroEngine.Macro();
			created.name = "Macro " + (MacroEngine.macros.size() + 1);
			MacroEngine.macros.add(created);
			MacroEngine.selectedIndex = MacroEngine.macros.size() - 1;
			syncFields();
			MacroEngine.save();
			return true;
		}
		if (over(mx, my, left + 228, top + 6, 28, 16) && MacroEngine.macros.size() > 1) {
			MacroEngine.macros.remove(MacroEngine.selectedIndex);
			MacroEngine.selectedIndex = Math.max(0, MacroEngine.selectedIndex - 1);
			syncFields();
			MacroEngine.save();
			return true;
		}
		if (over(mx, my, left + 260, top + 6, 48, 16)) {
			onClose();
			MacroEngine.toggleRecording(minecraft);
			return true;
		}

		// Step entfernen bei Klick auf "x" rechts in der Zeile
		if (m != null) {
			int listTop = top + 62;
			for (int i = 0; i < 6; i++) {
				int idx = scroll + i;
				int sy = listTop + i * 19;
				if (idx >= m.steps.size()) break;
				if (over(mx, my, left + W - 32, sy, 20, 17)) {
					m.steps.remove(idx);
					scroll = Math.max(0, Math.min(scroll, Math.max(0, m.steps.size() - 6)));
					MacroEngine.save();
					return true;
				}
			}
		}

		if (over(mx, my, left + 254, top + H - 30, 54, 18) && m != null) {
			MacroEngine.Step parsed = MacroEngine.Step.parse(stepBox.getValue());
			if (parsed != null) {
				m.steps.add(parsed);
				stepBox.setValue("");
				scroll = Math.max(0, m.steps.size() - 6);
				MacroEngine.save();
			}
			return true;
		}

		return super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		MacroEngine.Macro m = MacroEngine.selected();
		if (m != null && m.steps.size() > 6) {
			scroll = Math.max(0, Math.min(m.steps.size() - 6, scroll - (int) Math.signum(sy)));
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public void removed() {
		MacroEngine.save();
	}
}
