package dev.otix;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Nucleus-Gamble: Nach einem abgeschlossenen Crystal-Nucleus-Run läuft eine Kisten-Walze wie bei
 * CS-Cases durch die möglichen Items und bleibt beim wertvollsten Item des Runs stehen.
 * Rein kosmetisch: Drops und Chancen ändern sich nicht.
 * Während die Walze läuft, werden Server-Sounds (RNG-Meter usw.) stummgeschaltet und
 * Chatnachrichten zurückgehalten, damit nichts das Ergebnis vorher verrät.
 */
public final class NucleusRoll {
	public static boolean enabled = false;
	public static int seconds = 6; // Dauer der Walze, 3 bis 10 s
	/** Chatzeile, die den Abschluss eines Runs meldet (Hypixel SkyBlock). In der Config änderbar. */
	public static String trigger = "^\\s*CRYSTAL NUCLEUS LOOT BUNDLE";
	/** Trennlinie am Ende des Belohnungsblocks. */
	private static final Pattern END = Pattern.compile("^\\s*▬{20,}\\s*$");
	public static String lastWin = "-";

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("otix-nucleus.properties");

	private static final int CARD_W = 40, CARD_H = 40, STEP = 44, VISIBLE = 9;
	private static final int STRIP = 48, WIN = 42; // Anzahl Karten und Position des Gewinns
	private static final long OPEN_MS = 1000;      // so lange werden Belohnungszeilen gesammelt
	private static final long HOLD_MS = 2500;      // Gewinn so lange anzeigen

	private static final int COMMON = 0xFFFFFFFF, UNCOMMON = 0xFF55FF55, RARE = 0xFF5555FF,
			EPIC = 0xFFAA00AA, LEGENDARY = 0xFFFFAA00;

	/** Mögliches Item. label == null: der gefundene Text wird als Name benutzt (z. B. "Flawless Ruby Gemstone"). */
	record Loot(Pattern pattern, String label, long value, int color, String icon) {
		String match(String text) {
			Matcher m = pattern.matcher(text);
			return m.find() ? (label != null ? label : m.group()) : null;
		}

		ItemStack stack() {
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(icon)));
			return stack.isEmpty() ? new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("paper"))) : stack;
		}
	}

	private static Loot loot(String name, long value, int color, String icon) {
		return new Loot(Pattern.compile("(?i)\\b" + Pattern.quote(name) + "\\b"), name, value, color, icon);
	}

	private static Loot gem(String quality, long value, int color, String icon) {
		return new Loot(Pattern.compile("(?i)\\b" + quality + " \\w+ Gemstone\\b"), null, value, color, icon);
	}

	/** Mögliche Items mit grobem Wert (nur für die Reihenfolge). Teuer zuerst. */
	static final List<Loot> TABLE = List.of(
			loot("Divan's Alloy", 15_000_000, LEGENDARY, "netherite_ingot"),
			gem("Perfect", 15_000_000, LEGENDARY, "nether_star"),
			loot("Bal", 5_000_000, LEGENDARY, "magma_cream"),
			gem("Flawless", 2_500_000, EPIC, "amethyst_shard"),
			loot("Fortune IV", 1_500_000, EPIC, "enchanted_book"),
			loot("Pickonimbus 2000", 900_000, EPIC, "diamond_pickaxe"),
			loot("Prehistoric Egg", 700_000, EPIC, "sniffer_egg"),
			loot("Synthetic Heart", 500_000, RARE, "heart_of_the_sea"),
			loot("Jungle Heart", 300_000, RARE, "jungle_sapling"),
			loot("Robotron Reflector", 250_000, RARE, "daylight_detector"),
			loot("Superlite Motor", 200_000, RARE, "piston"),
			loot("FTX 3070", 180_000, RARE, "observer"),
			loot("Electron Transmitter", 150_000, RARE, "repeater"),
			loot("Control Switch", 120_000, RARE, "lever"),
			loot("Lapidary I", 100_000, UNCOMMON, "enchanted_book"),
			loot("Bob-omb", 30_000, UNCOMMON, "tnt"),
			gem("Fine", 25_000, UNCOMMON, "prismarine_shard"),
			loot("Treasurite", 20_000, UNCOMMON, "raw_iron"),
			loot("Oil Barrel", 20_000, UNCOMMON, "barrel"),
			loot("Ascension Rope", 10_000, UNCOMMON, "lead"),
			loot("Goblin Egg", 10_000, UNCOMMON, "egg"),
			loot("Wishing Compass", 5_000, COMMON, "compass"),
			gem("Flawed", 2_000, COMMON, "flint"),
			loot("Sludge Juice", 2_000, COMMON, "honey_bottle"),
			loot("Yoggie", 2_000, COMMON, "cookie"),
			loot("Gemstone Powder", 1_000, COMMON, "glowstone_dust"),
			loot("Mithril Powder", 500, COMMON, "prismarine_crystals"));

	private static final Loot FALLBACK = TABLE.get(TABLE.size() - 2); // Gemstone Powder gibt es immer

	private record Found(Loot loot, String name, long time) {}

	private static final Random RANDOM = new Random();
	private static final List<Found> run = new ArrayList<>();
	private static final List<Component> held = new ArrayList<>();
	private static Pattern triggerPattern;

	// Zustand der laufenden Walze
	private static volatile boolean rolling = false;
	private static long start;
	private static Loot[] strip;
	private static ItemStack[] icons; // built once per roll, not every frame
	private static Found winner;
	private static boolean decided, landed;
	private static float jitter;
	private static int lastCard;

	private NucleusRoll() {}

	/** Vom Sound-Mixin abgefragt, auch vom Netzwerk-Thread. */
	public static boolean muting() {
		return rolling;
	}

	public static boolean rolling() {
		return rolling;
	}

	private static String name(Loot loot) {
		if (loot.label() != null) return loot.label();
		// gemstone rows: show the ruby of that quality
		return loot.pattern().pattern().replace("(?i)\\b", "").replace(" \\w+ Gemstone\\b", "") + " Ruby Gemstone";
	}

	// SkyBlock texture if available, else the vanilla icon from the table
	private static ItemStack icon(Loot loot, String name) {
		ItemStack stack = SkyblockIcons.stack(name);
		return stack.isEmpty() ? loot.stack() : stack;
	}

	/** Used to keep only the reward items of the public item list. */
	static boolean isReward(String name) {
		return TABLE.stream().anyMatch(loot -> loot.match(name) != null);
	}

	// ---------------------------------------------------------------- Chat

	/** Systemnachricht vom Server. false = Nachricht jetzt nicht anzeigen. */
	static boolean onGameMessage(Component message, boolean overlay) {
		if (overlay) return !rolling; // Actionbar (z. B. RNG-Meter-Fortschritt) während der Walze verwerfen
		if (!enabled && !rolling) return true;
		String text = ChatFormatting.stripFormatting(message.getString()); // Hypixel schickt §-Farbcodes im Text
		if (rolling) {
			if (!decided) {
				// Belohnungszeilen beginnen mit 4 Leerzeichen; die Trennlinie schließt den Block ab
				if (END.matcher(text).find()) decide();
				else if (text.startsWith("    ")) remember(text);
			}
			held.add(message);
			return false;
		}
		if (triggerPattern != null && triggerPattern.matcher(text).find()) {
			begin();
			held.add(message);
			return false;
		}
		return true;
	}

	/** Spielerchat. Während der Walze zurückhalten. */
	static boolean onChatMessage(Component message) {
		if (!rolling) return true;
		held.add(message);
		return false;
	}

	private static void remember(String text) {
		for (Loot loot : TABLE) {
			String name = loot.match(text);
			if (name != null) run.add(new Found(loot, name, System.currentTimeMillis()));
		}
	}

	// ---------------------------------------------------------------- Ablauf

	private static void begin() {
		long now = System.currentTimeMillis();
		SkyblockIcons.load();
		strip = new Loot[STRIP];
		icons = new ItemStack[STRIP];
		for (int i = 0; i < STRIP; i++) {
			strip[i] = filler();
			icons[i] = icon(strip[i], name(strip[i]));
		}
		start = now;
		decided = false;
		landed = false;
		winner = null;
		lastCard = -1;
		jitter = (RANDOM.nextFloat() - 0.5f) * (CARD_W - 8);
		rolling = true;
	}

	/** Probelauf aus dem Menü mit zufälligen Funden. */
	static void preview() {
		if (rolling) return;
		run.clear();
		for (int i = 0; i < 3; i++) {
			Loot loot = filler();
			run.add(new Found(loot, loot.label() != null ? loot.label() : "Fine Ruby Gemstone", System.currentTimeMillis()));
		}
		begin();
	}

	/** Günstige Items kommen auf der Walze häufiger vor, wie bei einer Kiste. */
	private static Loot filler() {
		double total = 0;
		for (Loot loot : TABLE) total += weight(loot);
		double r = RANDOM.nextDouble() * total;
		for (Loot loot : TABLE) {
			r -= weight(loot);
			if (r <= 0) return loot;
		}
		return FALLBACK;
	}

	private static double weight(Loot loot) {
		return 1.0 / Math.sqrt(loot.value());
	}

	private static void decide() {
		Found best = null;
		for (Found found : run) {
			if (best == null || found.loot().value() > best.loot().value()) best = found;
		}
		winner = best != null ? best : new Found(FALLBACK, FALLBACK.label(), System.currentTimeMillis());
		strip[WIN] = winner.loot();
		icons[WIN] = icon(winner.loot(), winner.name());
		decided = true;
	}

	static void skip() {
		if (!rolling) return;
		if (!decided) decide();
		start = Math.min(start, System.currentTimeMillis() - seconds * 1000L);
	}

	static void tick(Minecraft client) {
		if (!rolling) return;
		long elapsed = System.currentTimeMillis() - start;
		if (!decided && elapsed >= OPEN_MS) decide();
		if (!landed && elapsed >= seconds * 1000L) {
			if (!decided) decide();
			landed = true;
			lastWin = winner.name();
			boolean big = winner.loot().value() >= 1_000_000;
			client.getSoundManager().play(SimpleSoundInstance.forUI(
					big ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP, 1.0f));
		}
		if (landed && elapsed >= seconds * 1000L + HOLD_MS) finish(client);
	}

	private static void finish(Minecraft client) {
		rolling = false;
		run.clear();
		// zurückgehaltene Nachrichten jetzt in der richtigen Reihenfolge zeigen
		for (Component message : held) client.gui.hud.getChat().addServerSystemMessage(message);
		held.clear();
	}

	// ---------------------------------------------------------------- Zeichnen

	static void draw(GuiGraphicsExtractor g, Minecraft client) {
		if (!rolling || strip == null) return;
		long elapsed = System.currentTimeMillis() - start;
		float p = Math.min(1f, elapsed / (seconds * 1000f));
		float eased = 1f - (1f - p) * (1f - p) * (1f - p); // schnell los, langsam aus
		float marker = CARD_W / 2f + eased * (WIN * STEP + jitter); // Position der Mitte auf der Walze

		// Hintergrund weichzeichnen; nicht bei offenem Menü, das selbst blurt (nur 1x pro Frame erlaubt)
		g.nextStratum();
		if (client.gui.screen() == null) {
			try {
				g.blurBeforeThisStratum();
			} catch (IllegalStateException ignored) {
				// ein anderer Mod hat in diesem Frame schon geblurrt
			}
		}
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x66000000);

		// größer zeichnen, aber nie breiter als der Bildschirm
		float zoom = Math.max(1f, Math.min(1.75f, (g.guiWidth() - 24f) / (VISIBLE * STEP + 16)));
		int boxW = Math.min(VISIBLE * STEP, (int) (g.guiWidth() / zoom) - 24);
		int cx = g.guiWidth() / 2;
		int y = g.guiHeight() / 3 - CARD_H / 2;
		int left = cx - boxW / 2;

		float pivotY = y + CARD_H / 2f;
		g.pose().pushMatrix();
		g.pose().translate(cx, pivotY);
		g.pose().scale(zoom, zoom);
		g.pose().translate(-cx, -pivotY);

		OtixScreen.rounded(g, left - 8, y - 20, boxW + 16, CARD_H + 42, 8, 0xE80E0A15);
		g.text(client.font, "Nucleus Gamble", left, y - 13, 0xFF8B45E0, false);

		g.enableScissor(left, y, left + boxW, y + CARD_H);
		int first = Math.max(0, (int) ((marker - boxW / 2f) / STEP) - 1);
		int last = Math.min(STRIP - 1, (int) ((marker + boxW / 2f) / STEP) + 1);
		for (int i = first; i <= last; i++) {
			int x = Math.round(cx + i * STEP - marker);
			Loot loot = strip[i];
			boolean win = landed && i == WIN;
			OtixScreen.rounded(g, x, y, CARD_W, CARD_H, 4, win ? 0xFF2A1F3A : 0xFF17111F);
			g.fill(x + 2, y + 2, x + CARD_W - 2, y + CARD_H / 2, (loot.color() & 0x00FFFFFF) | 0x22000000);
			g.fill(x + 2, y + CARD_H - 5, x + CARD_W - 2, y + CARD_H - 2, loot.color());
			g.item(icons[i], x + CARD_W / 2 - 8, y + CARD_H / 2 - 10);
		}
		g.disableScissor();

		// Markierung in der Mitte
		g.fill(cx, y - 3, cx + 1, y + CARD_H + 3, 0xFFFFD24A);

		String label;
		int color;
		if (landed) {
			label = winner.name();
			color = winner.loot().color();
		} else {
			label = "...";
			color = 0xFF9A8BAD;
		}
		g.text(client.font, label, cx - client.font.width(label) / 2, y + CARD_H + 6, color, false);
		g.pose().popMatrix();

		// Klick bei jeder Karte, die an der Markierung vorbeiläuft
		int card = (int) (marker / STEP);
		if (card != lastCard && !landed) {
			if (lastCard >= 0) {
				client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.6f));
			}
			lastCard = card;
		}
	}

	// ---------------------------------------------------------------- Einstellungen

	static void load() {
		Properties p = new Properties();
		if (Files.exists(FILE)) {
			try (Reader in = Files.newBufferedReader(FILE)) {
				p.load(in);
				enabled = Boolean.parseBoolean(p.getProperty("enabled", "false"));
				seconds = Math.max(3, Math.min(10, Integer.parseInt(p.getProperty("seconds", "6"))));
				trigger = p.getProperty("trigger", trigger);
			} catch (IOException | NumberFormatException e) {
				System.err.println("Otix: Could not read Nucleus settings: " + e);
			}
		}
		try {
			triggerPattern = Pattern.compile(trigger);
		} catch (PatternSyntaxException e) {
			System.err.println("Otix: Invalid Nucleus trigger: " + e.getMessage());
			triggerPattern = null;
		}
	}

	static void save() {
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("seconds", String.valueOf(seconds));
		p.setProperty("trigger", trigger);
		try (Writer out = Files.newBufferedWriter(FILE)) {
			p.store(out, "Otix Nucleus-Gamble");
		} catch (IOException e) {
			System.err.println("Otix: Could not save Nucleus settings: " + e);
		}
	}
}
