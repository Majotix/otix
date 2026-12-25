package dev.otix;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Humanisierter Action-Sequencer & Live-Rekorder.
 * Führt ausschließlich spieler-mögliche Vanilla-Inputs mit Reaktionszeiten und Jitter aus.
 */
public final class MacroEngine {
	public enum StepType {
		HOTBAR,     // arg: "1"-"9"
		USE,        // Rechtsklick
		ATTACK,     // Linksklick
		MOVE,       // arg: "W"|"A"|"S"|"D"|"SPACE"|"SHIFT", minTicks..maxTicks
		TURN,       // arg: "dyaw,dpitch", minTicks..maxTicks Dauer
		WAIT,       // minTicks..maxTicks Pause
		WAIT_GUI,   // arg: Teilstring des Container-Titels, maxTicks = Timeout
		CLICK_SLOT, // arg: "<slot>" oder "<slot>:shift"
		CLICK_ITEM, // arg: Teilstring des Item-Namens (optional ":shift")
		COMMAND,    // arg: "/befehl" (schließt ggf. zuerst Container)
		CLOSE_GUI   // schließt offenen Container
	}

	public static final class Step {
		public StepType type;
		public String arg;
		public int minTicks;
		public int maxTicks;

		public Step() {}

		public Step(StepType type, String arg, int minTicks, int maxTicks) {
			this.type = type;
			this.arg = arg == null ? "" : arg;
			this.minTicks = minTicks;
			this.maxTicks = maxTicks;
		}

		public String format() {
			return switch (type) {
				case WAIT -> "WAIT " + minTicks + "-" + maxTicks;
				case MOVE, TURN, WAIT_GUI -> type.name() + " " + arg + " (" + minTicks + "-" + maxTicks + "t)";
				case USE, ATTACK, CLOSE_GUI -> type.name();
				default -> type.name() + " " + arg;
			};
		}

		public static Step parse(String line) {
			String trimmed = line.trim();
			if (trimmed.isEmpty()) return null;
			String[] parts = trimmed.split("\\s+", 3);
			StepType type;
			try {
				type = StepType.valueOf(parts[0].toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				return null;
			}
			String rest = parts.length > 1 ? trimmed.substring(parts[0].length()).trim() : "";
			return switch (type) {
				case USE, ATTACK, CLOSE_GUI -> new Step(type, "", 2, 4);
				case HOTBAR, CLICK_SLOT, CLICK_ITEM, COMMAND -> new Step(type, rest, 2, 4);
				case WAIT -> {
					int[] range = parseRange(rest, 5, 10);
					yield new Step(type, "", range[0], range[1]);
				}
				case MOVE, TURN -> {
					String[] p = rest.split("\\s+");
					String arg = p.length > 0 ? p[0] : (type == StepType.MOVE ? "W" : "30,0");
					int[] range = parseRange(p.length > 1 ? p[1] : "", 8, 14);
					yield new Step(type, arg, range[0], range[1]);
				}
				case WAIT_GUI -> new Step(type, rest, 60, 80);
			};
		}

		private static int[] parseRange(String s, int defMin, int defMax) {
			String clean = s.replace("(", "").replace(")", "").replace("t", "").trim();
			if (clean.contains("-")) {
				String[] p = clean.split("-", 2);
				try {
					int a = Math.max(1, Integer.parseInt(p[0].trim()));
					int b = Math.max(a, Integer.parseInt(p[1].trim()));
					return new int[]{a, b};
				} catch (NumberFormatException ignored) {}
			} else if (!clean.isEmpty()) {
				try {
					int a = Math.max(1, Integer.parseInt(clean));
					return new int[]{a, a + 2};
				} catch (NumberFormatException ignored) {}
			}
			return new int[]{defMin, defMax};
		}
	}

	public static final class Macro {
		public String name = "New Macro";
		public boolean enabled = true;
		public boolean loop = false;
		public String chatTrigger = "";
		public List<Step> steps = new ArrayList<>();
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("otix-macros.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Random RANDOM = new Random();

	public static final List<Macro> macros = new ArrayList<>();
	public static int selectedIndex = 0;

	// Laufzeit-Zustand
	private static Macro running = null;
	private static int stepIndex = 0;
	private static int waitTicks = 0;
	private static int guiWaitTicks = 0;
	private static boolean waitingGuiReaction = false;
	private static ClientLevel startLevel = null;
	private static Vec3 lastPos = null;

	// Gehaltene Bewegungstaste
	private static KeyMapping heldKey = null;
	private static int holdTicks = 0;

	// Sanfte Kamera-Drehung
	private static int turnTicksLeft = 0;
	private static int turnTotalTicks = 0;
	private static float turnAppliedYaw, turnAppliedPitch, turnDeltaYaw, turnDeltaPitch;

	// Live-Rekorder
	private static boolean recording = false;
	private static List<Step> recordedSteps = new ArrayList<>();
	private static int ticksSinceLastAction = 0;
	private static int recLastSlot = -1;
	private static boolean recWasUseDown = false;
	private static boolean recWasAttackDown = false;
	private static boolean recWasContainerOpen = false;
	private static String recLastContainerTitle = "";

	private MacroEngine() {}

	public static boolean isRunning() {
		return running != null;
	}

	public static boolean isRecording() {
		return recording;
	}

	public static String runningName() {
		return running != null ? running.name : "-";
	}

	public static Macro selected() {
		if (macros.isEmpty()) return null;
		selectedIndex = Math.max(0, Math.min(selectedIndex, macros.size() - 1));
		return macros.get(selectedIndex);
	}

	public static void cycle(int delta) {
		if (macros.isEmpty()) return;
		selectedIndex = Math.floorMod(selectedIndex + delta, macros.size());
	}

	public static void toggleSelected(Minecraft client) {
		if (running != null) {
			stop(client, "Macro stopped");
			return;
		}
		Macro m = selected();
		if (m == null || m.steps.isEmpty()) {
			overlay(client, "Otix: No macro steps configured");
			return;
		}
		start(client, m);
	}

	public static void start(Minecraft client, Macro macro) {
		if (client.player == null || client.level == null || macro == null || macro.steps.isEmpty()) return;
		releaseHeldKey(client);
		running = macro;
		stepIndex = 0;
		waitTicks = 0;
		guiWaitTicks = 0;
		waitingGuiReaction = false;
		turnTicksLeft = 0;
		startLevel = client.level;
		lastPos = client.player.position();
		overlay(client, "Otix Macro: " + macro.name);
	}

	public static void stop(Minecraft client, String reason) {
		releaseHeldKey(client);
		boolean wasRunning = running != null;
		running = null;
		stepIndex = 0;
		waitTicks = 0;
		guiWaitTicks = 0;
		waitingGuiReaction = false;
		turnTicksLeft = 0;
		if (wasRunning && reason != null) overlay(client, "Otix: " + reason);
	}

	/** Chat-Trigger prüfen (läuft im Client-Chat-Event). */
	public static void onGameMessage(Component message) {
		if (running != null || recording) return;
		String text = ChatFormatting.stripFormatting(message.getString());
		for (Macro m : macros) {
			if (!m.enabled || m.chatTrigger == null || m.chatTrigger.isBlank() || m.steps.isEmpty()) continue;
			try {
				if (Pattern.compile(m.chatTrigger).matcher(text).find()) {
					Minecraft client = Minecraft.getInstance();
					client.execute(() -> start(client, m));
					return;
				}
			} catch (PatternSyntaxException ignored) {}
		}
	}

	public static void toggleRecording(Minecraft client) {
		if (running != null) stop(client, "Stopped for recording");
		if (!recording) {
			recording = true;
			recordedSteps = new ArrayList<>();
			ticksSinceLastAction = 0;
			recLastSlot = client.player != null ? client.player.getInventory().getSelectedSlot() : -1;
			recWasUseDown = client.options.keyUse.isDown();
			recWasAttackDown = client.options.keyAttack.isDown();
			recWasContainerOpen = client.gui.screen() instanceof AbstractContainerScreen<?>;
			recLastContainerTitle = "";
			overlay(client, "Otix: Recording started");
		} else {
			recording = false;
			if (!recordedSteps.isEmpty()) {
				Macro m = selected();
				if (m == null) {
					m = new Macro();
					m.name = "Recorded " + (macros.size() + 1);
					macros.add(m);
					selectedIndex = macros.size() - 1;
				}
				m.steps = new ArrayList<>(recordedSteps);
				save();
				overlay(client, "Otix: Saved " + m.steps.size() + " steps to " + m.name);
			} else {
				overlay(client, "Otix: Recording cancelled (0 steps)");
			}
			recordedSteps.clear();
		}
	}

	/** Vom Mixin aufgerufen, wenn der Spieler im Container einen Slot klickt. */
	public static void onRecordedContainerClick(int slotId, ContainerInput input) {
		if (!recording || running != null) return;
		Minecraft client = Minecraft.getInstance();
		if (!(client.gui.screen() instanceof AbstractContainerScreen<?>)) return;
		pushRecordedWait();
		String suffix = input == ContainerInput.QUICK_MOVE ? ":shift" : "";
		recordedSteps.add(new Step(StepType.CLICK_SLOT, slotId + suffix, 3, 6));
	}

	private static void pushRecordedWait() {
		if (!recordedSteps.isEmpty() && ticksSinceLastAction >= 2) {
			int min = Math.max(2, ticksSinceLastAction - 2);
			int max = ticksSinceLastAction + 2;
			recordedSteps.add(new Step(StepType.WAIT, "", min, max));
		}
		ticksSinceLastAction = 0;
	}

	public static void tick(Minecraft client) {
		if (recording) tickRecorder(client);
		if (running != null) tickRunner(client);
	}

	private static void tickRecorder(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null) {
			recording = false;
			return;
		}
		ticksSinceLastAction++;

		boolean containerOpen = client.gui.screen() instanceof AbstractContainerScreen<?>;
		if (containerOpen) {
			String title = client.gui.screen().getTitle().getString();
			if (!recWasContainerOpen || !title.equals(recLastContainerTitle)) {
				pushRecordedWait();
				recordedSteps.add(new Step(StepType.WAIT_GUI, title, 60, 80));
				recLastContainerTitle = title;
			}
			recWasContainerOpen = true;
			recWasUseDown = client.options.keyUse.isDown();
			recWasAttackDown = client.options.keyAttack.isDown();
			return;
		}

		if (recWasContainerOpen) {
			pushRecordedWait();
			recordedSteps.add(new Step(StepType.CLOSE_GUI, "", 2, 4));
			recWasContainerOpen = false;
			recLastContainerTitle = "";
		}

		if (client.gui.screen() != null) {
			recWasUseDown = client.options.keyUse.isDown();
			recWasAttackDown = client.options.keyAttack.isDown();
			return;
		}

		int slot = player.getInventory().getSelectedSlot();
		if (recLastSlot != -1 && slot != recLastSlot) {
			pushRecordedWait();
			recordedSteps.add(new Step(StepType.HOTBAR, String.valueOf(slot + 1), 2, 4));
		}
		recLastSlot = slot;

		boolean useDown = client.options.keyUse.isDown();
		if (useDown && !recWasUseDown) {
			pushRecordedWait();
			recordedSteps.add(new Step(StepType.USE, "", 2, 4));
		}
		recWasUseDown = useDown;

		boolean attackDown = client.options.keyAttack.isDown();
		if (attackDown && !recWasAttackDown) {
			pushRecordedWait();
			recordedSteps.add(new Step(StepType.ATTACK, "", 2, 4));
		}
		recWasAttackDown = attackDown;
	}

	private static void tickRunner(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.gameMode == null || !player.isAlive() || client.level != startLevel) {
			stop(client, "Macro aborted (world/player state changed)");
			return;
		}

		// Unerwarteter Teleport (>16 Blöcke in 1 Tick) -> sofort abbrechen
		Vec3 pos = player.position();
		if (lastPos != null && pos.distanceToSqr(lastPos) > 16 * 16) {
			stop(client, "Macro aborted (teleport detected)");
			return;
		}
		lastPos = pos;

		if (holdTicks > 0) {
			if (client.gui.screen() != null) {
				releaseHeldKey(client);
				return;
			}
			holdTicks--;
			if (holdTicks == 0) releaseHeldKey(client);
			return;
		}

		if (turnTicksLeft > 0) {
			turnTicksLeft--;
			float t = 1f - (float) turnTicksLeft / Math.max(1, turnTotalTicks);
			float eased = t * t * (3f - 2f * t); // Smoothstep
			float jitterYaw = turnTicksLeft > 0 ? (RANDOM.nextFloat() - 0.5f) * 0.15f : 0f;
			float jitterPitch = turnTicksLeft > 0 ? (RANDOM.nextFloat() - 0.5f) * 0.1f : 0f;
			float targetYaw = turnDeltaYaw * eased + jitterYaw;
			float targetPitch = turnDeltaPitch * eased + jitterPitch;

			// Auf exakte Vanilla-Mouse-Sensitivity-GCD quantisieren
			double sens = client.options.sensitivity().get();
			double f = sens * 0.6 + 0.2;
			double gcd = f * f * f * 8.0 * 0.15;
			double stepYaw = Math.round((targetYaw - turnAppliedYaw) / gcd) * gcd;
			double stepPitch = Math.round((targetPitch - turnAppliedPitch) / gcd) * gcd;
			if (stepYaw != 0.0 || stepPitch != 0.0) {
				player.turn(stepYaw / 0.15, stepPitch / 0.15);
				turnAppliedYaw += (float) stepYaw;
				turnAppliedPitch += (float) stepPitch;
			}
			return;
		}

		if (waitTicks > 0) {
			waitTicks--;
			return;
		}

		if (stepIndex >= running.steps.size()) {
			if (running.loop && running.enabled) {
				stepIndex = 0;
				waitTicks = 4 + RANDOM.nextInt(5); // kurze menschliche Pause vor Loop
			} else {
				stop(client, "Macro finished: " + running.name);
			}
			return;
		}

		Step step = running.steps.get(stepIndex);
		boolean advance = executeStep(client, player, step);
		if (advance) stepIndex++;
	}

	private static boolean executeStep(Minecraft client, LocalPlayer player, Step step) {
		boolean noScreen = client.gui.screen() == null && player.containerMenu == player.inventoryMenu;
		switch (step.type) {
			case WAIT -> {
				waitTicks = randomTicks(step.minTicks, step.maxTicks);
				return true;
			}
			case HOTBAR -> {
				if (!noScreen) return false;
				int slot = parseInt(step.arg, 1) - 1;
				if (slot >= 0 && slot < client.options.keyHotbarSlots.length) {
					KeyMapping.click(KeyMappingHelper.getBoundKeyOf(client.options.keyHotbarSlots[slot]));
				}
				waitTicks = randomTicks(2, 4);
				return true;
			}
			case USE -> {
				if (!noScreen) return false;
				KeyMapping.click(KeyMappingHelper.getBoundKeyOf(client.options.keyUse));
				waitTicks = randomTicks(2, 4);
				return true;
			}
			case ATTACK -> {
				if (!noScreen) return false;
				KeyMapping.click(KeyMappingHelper.getBoundKeyOf(client.options.keyAttack));
				waitTicks = randomTicks(2, 4);
				return true;
			}
			case MOVE -> {
				if (!noScreen) return false;
				KeyMapping key = moveKey(client, step.arg);
				if (key != null) {
					heldKey = key;
					KeyMapping.set(KeyMappingHelper.getBoundKeyOf(key), true);
					holdTicks = randomTicks(step.minTicks, step.maxTicks);
				}
				return true;
			}
			case TURN -> {
				if (!noScreen) return false;
				String[] p = step.arg.split(",", 2);
				turnDeltaYaw = p.length > 0 ? parseFloat(p[0], 0f) : 0f;
				turnDeltaPitch = p.length > 1 ? parseFloat(p[1], 0f) : 0f;
				turnAppliedYaw = 0f;
				turnAppliedPitch = 0f;
				turnTotalTicks = randomTicks(Math.max(3, step.minTicks), Math.max(4, step.maxTicks));
				turnTicksLeft = turnTotalTicks;
				return true;
			}
			case WAIT_GUI -> {
				if (client.gui.screen() instanceof AbstractContainerScreen<?> container) {
					String title = container.getTitle().getString().toLowerCase(Locale.ROOT);
					if (step.arg.isBlank() || title.contains(step.arg.toLowerCase(Locale.ROOT))) {
						if (!waitingGuiReaction) {
							// Menschliche Reaktionszeit nach GUI-Öffnung (nie auf Tick 0 klicken)
							waitingGuiReaction = true;
							waitTicks = 3 + RANDOM.nextInt(4);
							return false;
						}
						waitingGuiReaction = false;
						guiWaitTicks = 0;
						return true;
					}
				}
				waitingGuiReaction = false;
				guiWaitTicks++;
				if (step.maxTicks > 0 && guiWaitTicks > step.maxTicks) {
					stop(client, "Macro aborted (GUI timeout)");
				}
				return false;
			}
			case CLICK_SLOT -> {
				if (!(client.gui.screen() instanceof AbstractContainerScreen<?> container)) return false;
				boolean shift = step.arg.toLowerCase(Locale.ROOT).endsWith(":shift");
				String raw = shift ? step.arg.substring(0, step.arg.length() - 6).trim() : step.arg.trim();
				int slotId = parseInt(raw, -1);
				if (slotId >= 0 && slotId < container.getMenu().slots.size()) {
					client.gameMode.handleContainerInput(
							container.getMenu().containerId, slotId, 0,
							shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, player);
				}
				waitTicks = randomTicks(3, 6);
				return true;
			}
			case CLICK_ITEM -> {
				if (!(client.gui.screen() instanceof AbstractContainerScreen<?> container)) return false;
				boolean shift = step.arg.toLowerCase(Locale.ROOT).endsWith(":shift");
				String needle = (shift ? step.arg.substring(0, step.arg.length() - 6) : step.arg)
						.trim().toLowerCase(Locale.ROOT);
				for (Slot slot : container.getMenu().slots) {
					if (!slot.hasItem()) continue;
					String itemName = ChatFormatting.stripFormatting(slot.getItem().getHoverName().getString())
							.toLowerCase(Locale.ROOT);
					if (itemName.contains(needle)) {
						client.gameMode.handleContainerInput(
								container.getMenu().containerId, slot.index, 0,
								shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, player);
						break;
					}
				}
				waitTicks = randomTicks(3, 6);
				return true;
			}
			case COMMAND -> {
				if (client.gui.screen() != null || player.containerMenu != player.inventoryMenu) {
					player.closeContainer();
					waitTicks = randomTicks(3, 6);
					return false;
				}
				String cmd = step.arg.trim();
				if (!cmd.isEmpty()) {
					player.connection.sendCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd);
				}
				waitTicks = randomTicks(3, 6);
				return true;
			}
			case CLOSE_GUI -> {
				if (client.gui.screen() != null || player.containerMenu != player.inventoryMenu) {
					player.closeContainer();
				}
				waitTicks = randomTicks(2, 5);
				return true;
			}
		}
		return true;
	}

	private static void releaseHeldKey(Minecraft client) {
		if (heldKey != null) {
			KeyMapping.set(KeyMappingHelper.getBoundKeyOf(heldKey), false);
			heldKey = null;
		}
		holdTicks = 0;
	}

	private static KeyMapping moveKey(Minecraft client, String name) {
		return switch (name.trim().toUpperCase(Locale.ROOT)) {
			case "W", "FORWARD" -> client.options.keyUp;
			case "S", "BACK" -> client.options.keyDown;
			case "A", "LEFT" -> client.options.keyLeft;
			case "D", "RIGHT" -> client.options.keyRight;
			case "SPACE", "JUMP" -> client.options.keyJump;
			case "SHIFT", "SNEAK" -> client.options.keyShift;
			default -> null;
		};
	}

	private static int randomTicks(int min, int max) {
		int lo = Math.max(1, min);
		int hi = Math.max(lo, max);
		return lo + RANDOM.nextInt(hi - lo + 1);
	}

	private static int parseInt(String s, int def) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static float parseFloat(String s, float def) {
		try {
			return Float.parseFloat(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static void overlay(Minecraft client, String text) {
		if (client.player != null) client.player.sendOverlayMessage(Component.literal(text));
	}

	public static void load() {
		macros.clear();
		if (Files.exists(FILE)) {
			try (Reader in = Files.newBufferedReader(FILE)) {
				Type listType = new TypeToken<List<Macro>>() {}.getType();
				List<Macro> loaded = GSON.fromJson(in, listType);
				if (loaded != null) macros.addAll(loaded);
			} catch (Exception e) {
				System.err.println("Otix: Could not read macros: " + e);
			}
		}
		if (macros.isEmpty()) seedDefaults();
	}

	private static void seedDefaults() {
		Macro batphone = new Macro();
		batphone.name = "Slayer Batphone";
		batphone.enabled = false;
		batphone.chatTrigger = "SLAYER QUEST COMPLETE!";
		batphone.steps.add(new Step(StepType.HOTBAR, "8", 2, 4));
		batphone.steps.add(new Step(StepType.USE, "", 2, 4));
		batphone.steps.add(new Step(StepType.WAIT_GUI, "Slayer", 60, 80));
		batphone.steps.add(new Step(StepType.CLICK_ITEM, "Claim", 3, 6));
		batphone.steps.add(new Step(StepType.CLOSE_GUI, "", 2, 4));
		batphone.steps.add(new Step(StepType.HOTBAR, "1", 2, 4));
		macros.add(batphone);

		Macro craft = new Macro();
		craft.name = "Quick Craft";
		craft.enabled = false;
		craft.steps.add(new Step(StepType.COMMAND, "/craft", 3, 6));
		craft.steps.add(new Step(StepType.WAIT_GUI, "Craft", 60, 80));
		craft.steps.add(new Step(StepType.CLICK_SLOT, "16:shift", 3, 6));
		craft.steps.add(new Step(StepType.CLOSE_GUI, "", 2, 4));
		macros.add(craft);
		save();
	}

	public static void save() {
		try (Writer out = Files.newBufferedWriter(FILE)) {
			GSON.toJson(macros, out);
		} catch (IOException e) {
			System.err.println("Otix: Could not save macros: " + e);
		}
	}
}
