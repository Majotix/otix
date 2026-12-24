package dev.otix;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Random;

/** Right-clicks a terminal once when the crosshair is on it. Does not solve it. */
public final class TerminalOpener {
	static boolean enabled = false;
	private static String marker = "Inactive Terminal"; // floating name of an unsolved terminal
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("otix-terminals.properties");
	private static final Random RANDOM = new Random();

	private static int cooldown;
	private static int reactionTicks = -1;
	private static boolean clicked, opened;

	static void tick(Minecraft client) {
		if (cooldown > 0) cooldown--;
		if (!enabled || client.player == null || client.level == null) return;
		if (client.gui.screen() != null) {
			if (clicked) opened = true;
			reactionTicks = -1;
			return;
		}
		if (!lookingAtTerminal(client)) {
			clicked = false;
			opened = false;
			reactionTicks = -1;
			return;
		}
		// after closing the menu, look away once before it opens again
		if (opened || cooldown > 0) return;

		if (reactionTicks < 0) {
			// 1-3 Ticks (~50-150 ms) menschliche Reaktionszeit beim Anvisieren
			reactionTicks = 1 + RANDOM.nextInt(3);
			return;
		}
		if (reactionTicks > 0) {
			reactionTicks--;
			return;
		}

		reactionTicks = -1;
		KeyMapping.click(KeyMappingHelper.getBoundKeyOf(client.options.keyUse));
		clicked = true;
		cooldown = 18 + RANDOM.nextInt(6); // 18-23 Ticks (~1 s mit Jitter)
	}

	private static boolean lookingAtTerminal(Minecraft client) {
		HitResult hit = client.hitResult;
		if (hit == null || hit.getType() == HitResult.Type.MISS) return false;
		Vec3 spot = hit.getLocation();
		for (Entity entity : client.level.entitiesForRendering()) {
			// distance first: cheap, and rules out nearly every entity
			if (entity.distanceToSqr(spot) >= 4) continue;
			Component name = entity.getCustomName();
			if (name != null && name.getString().contains(marker)) return true;
		}
		return false;
	}

	static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader in = Files.newBufferedReader(FILE)) {
			Properties p = new Properties();
			p.load(in);
			enabled = Boolean.parseBoolean(p.getProperty("enabled", "false"));
			String name = p.getProperty("name", marker).trim();
			if (!name.isEmpty()) marker = name;
		} catch (IOException e) {
			System.err.println("Otix: Could not read terminal settings: " + e);
		}
	}

	static void save() {
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("name", marker);
		try (Writer out = Files.newBufferedWriter(FILE)) {
			p.store(out, "Otix terminals");
		} catch (IOException e) {
			System.err.println("Otix: Could not save terminal settings: " + e);
		}
	}
}
