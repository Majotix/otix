package dev.otix;

import com.mojang.blaze3d.platform.InputConstants;
import dev.otix.mixin.FishingHookAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.Random;
import java.util.Set;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;

public class OtixClient implements ClientModInitializer {
	// Wartezeit nach Auswerfen/Einholen (20 Ticks = 1 Sekunde)
	int delay = 20;
	boolean reelOnGround = true;

	boolean active = false;
	private int cooldown = 0;
	private int reactionTicks = -1;
	private static final Random RANDOM = new Random();
	int mobs = 0; // noch lebende geangelte Mobs
	// ein Eintrag pro Fang: alle Entities, aus denen die Kreatur besteht
	private final List<Map<Integer, Mob>> creatures = new ArrayList<>();
	private Map<Integer, Mob> current;
	private ClientLevel mobLevel;
	private int watchTicks = 0; // so lange wird nach einem Fang nach Mobs gesucht
	private Vec3 catchPos;
	private final Set<Integer> knownMobs = new HashSet<>();
	private static boolean splash = false;

	// vom Mixin aufgerufen: Biss-Platscher in der Nähe des eigenen Schwimmers
	public static void onSplash(double x, double y, double z) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && player.fishing != null && player.fishing.distanceToSqr(x, y, z) < 4) {
			splash = true;
		}
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("otix", "otix"));

		// Die Taste an der Position von ";" (US) ist auf deutschen Tastaturen "ö"
		KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.otix.toggle", InputConstants.KEY_SEMICOLON, category));

		KeyMapping menu = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.otix.menu", InputConstants.KEY_BACKSLASH, category));

		// ohne Standardtaste, damit nichts überschrieben wird
		KeyMapping skipRoll = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.otix.skip_roll", InputConstants.UNKNOWN.getValue(), category));

		KeyMapping macroRun = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.otix.macro_run", InputConstants.UNKNOWN.getValue(), category));

		KeyMapping macroRecord = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.otix.macro_record", InputConstants.UNKNOWN.getValue(), category));

		InventoryHud.load();
		NucleusRoll.load();
		TerminalOpener.load();
		MacroEngine.load();
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			if (NucleusRoll.enabled && !client.hasSingleplayerServer()) SkyblockIcons.load();
		});
		CommandButtons.init();
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("otix", "inventory"), (graphics, delta) -> {
			Minecraft mc = Minecraft.getInstance();
			if (InventoryHud.enabled && !(mc.gui.screen() instanceof HudEditScreen)) {
				InventoryHud.draw(graphics, mc);
			}
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("otix", "nucleus_roll"),
				(graphics, delta) -> NucleusRoll.draw(graphics, Minecraft.getInstance()));

		// Spoiler-Schutz: Chat während der Nucleus-Walze zurückhalten
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (!overlay) MacroEngine.onGameMessage(message);
			return NucleusRoll.onGameMessage(message, overlay);
		});
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) ->
				NucleusRoll.onChatMessage(message));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (menu.consumeClick()) {
				client.gui.setScreen(new OtixScreen(this, menu));
			}
			while (skipRoll.consumeClick()) {
				NucleusRoll.skip();
			}
			while (macroRun.consumeClick()) {
				MacroEngine.toggleSelected(client);
			}
			while (macroRecord.consumeClick()) {
				MacroEngine.toggleRecording(client);
			}
			NucleusRoll.tick(client);
			TerminalOpener.tick(client);
			MacroEngine.tick(client);
			while (toggle.consumeClick()) {
				toggle(client, client.hasShiftDown()); // Shift+Ö setzt den Zähler zurück
			}
			updateAlive(client);
			tick(client);
		});
	}

	void toggle(Minecraft client, boolean reset) {
		LocalPlayer player = client.player;
		if (player == null) return;

		InteractionHand hand = rodHand(player);

		if (active) {
			active = false;
			// ausgeworfene Angel wieder einholen
			if (hand != null && player.fishing != null) use(client, hand);
			message(player, "Otix: OFF");
		} else if (hand != null && !reset && InventoryHud.mobLimit > 0 && mobs >= InventoryHud.mobLimit) {
			message(player, "Otix: Limit reached. Press Shift + toggle to reset.");
		} else if (hand != null) {
			active = true;
			if (reset) {
				creatures.clear();
				mobs = 0;
			}
			watchTicks = 0;
			cooldown = 0;
			reactionTicks = -1;
			message(player, "Otix: ON");
		} else {
			message(player, "Otix: You are not holding a fishing rod");
		}
	}

	private void tick(Minecraft client) {
		if (!active) return;

		LocalPlayer player = client.player;
		if (player == null || client.gameMode == null || !player.isAlive()) {
			active = false;
			return;
		}

		InteractionHand hand = rodHand(player);
		if (hand == null) {
			active = false;
			message(player, "Otix: OFF (no fishing rod held)");
			return;
		}

		if (watchTicks > 0) {
			watchTicks--;
			countMobs(client, player, hand);
			if (!active) return;
		}

		if (cooldown > 0) {
			cooldown--;
			return;
		}

		// Kein Item-Use, solange ein Makro läuft oder ein Container-GUI (Kiste, Inventar, SkyBlock-Menü) offen ist
		if (MacroEngine.isRunning() || client.gui.screen() instanceof AbstractContainerScreen<?> || player.containerMenu != player.inventoryMenu) {
			reactionTicks = -1;
			return;
		}

		FishingHook hook = player.fishing;
		if (hook == null) {
			reactionTicks = -1;
			use(client, hand); // auswerfen
		} else if (reactionTicks > 0) {
			reactionTicks--;
		} else if (reactionTicks == 0) {
			reactionTicks = -1;
			startWatching(client, hook);
			use(client, hand); // nach menschlicher Reaktionszeit einholen
		} else if (hasBiteMarker(client, hook) || splash || ((FishingHookAccessor) hook).otix$isBiting() || (reelOnGround && hook.onGround())) {
			// 3-7 Ticks (~150-350 ms) menschliche Reaktionszeit statt 0-Tick-Sofortreaktion
			reactionTicks = 3 + RANDOM.nextInt(5);
		}
	}

	// Plugin-Angeln (wie Hypixel SkyBlock): "!!!" als schwebender Name beim Schwimmer
	private static boolean hasBiteMarker(Minecraft client, FishingHook hook) {
		if (client.level == null) return false;
		for (Entity entity : client.level.entitiesForRendering()) {
			Component name = entity.getCustomName();
			if (name != null && name.getString().contains("!!!") && entity.distanceToSqr(hook) < 16) {
				return true;
			}
		}
		return false;
	}

	private void startWatching(Minecraft client, FishingHook hook) {
		catchPos = hook.position();
		knownMobs.clear();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (entity instanceof Mob) knownMobs.add(entity.getId());
		}
		current = null;
		watchTicks = 30;
	}

	// zählt Mobs, die nach dem Einholen neu am Schwimmer auftauchen
	private void countMobs(Minecraft client, LocalPlayer player, InteractionHand hand) {
		boolean found = false;
		for (Entity entity : client.level.entitiesForRendering()) {
			if (entity instanceof Mob && entity.distanceToSqr(catchPos) < 16 && knownMobs.add(entity.getId())) {
				if (current == null) {
					current = new HashMap<>();
					creatures.add(current);
				}
				current.put(entity.getId(), (Mob) entity);
				mobs = creatures.size();
				found = true;
			}
		}
		if (!found) return;

		int limit = InventoryHud.mobLimit;
		if (limit > 0 && mobs >= limit) {
			active = false;
			watchTicks = 0;
			if (player.fishing != null) use(client, hand);
			client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0f));
			message(player, "Otix: AUS (" + mobs + " living mobs reached)");
		} else {
			message(player, "Otix: Mobs " + mobs + (limit > 0 ? "/" + limit : ""));
		}
	}

	// entfernt getötete Mobs aus dem Zähler, auch wenn gerade nicht geangelt wird
	private void updateAlive(Minecraft client) {
		if (client.level != mobLevel) { // Welt oder Server gewechselt
			mobLevel = client.level;
			creatures.clear();
		}
		LocalPlayer player = client.player;
		if (client.level != null && player != null) {
			for (Map<Integer, Mob> parts : creatures) {
				// sichtbare Teile entscheiden, unsichtbare Hilfs-Mobs zählen nur ohne sichtbaren Teil
				boolean hadVisible = parts.values().stream().anyMatch(mob -> !mob.isInvisible());
				Iterator<Map.Entry<Integer, Mob>> it = parts.entrySet().iterator();
				while (it.hasNext()) {
					Map.Entry<Integer, Mob> entry = it.next();
					if (client.level.getEntity(entry.getKey()) instanceof Mob reloaded) entry.setValue(reloaded);
					Mob mob = entry.getValue();
					if (mob.isDeadOrDying() || (mob.isRemoved() && mob.distanceToSqr(player) < 32 * 32)) {
						it.remove();
					}
				}
				if (hadVisible && parts.values().stream().allMatch(Mob::isInvisible)) parts.clear();
			}
			creatures.removeIf(Map::isEmpty);
		}
		mobs = creatures.size();
	}

	private void use(Minecraft client, InteractionHand hand) {
		client.gameMode.useItem(client.player, hand);
		int jitter = RANDOM.nextInt(5) - 2; // -2 bis +2 Ticks gegen starres Metronom-Timing
		cooldown = Math.max(2, delay + jitter);
		splash = false;
	}

	private static InteractionHand rodHand(LocalPlayer player) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (player.getItemInHand(hand).getItem() instanceof FishingRodItem) return hand;
		}
		return null;
	}

	private static void message(LocalPlayer player, String text) {
		player.sendOverlayMessage(Component.literal(text));
	}
}
