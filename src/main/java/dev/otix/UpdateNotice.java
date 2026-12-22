package dev.otix;

import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

/** Checks the public release repository once per client launch. */
final class UpdateNotice {
	private static final URI LATEST = URI.create("https://api.github.com/repos/Majotix/otix-releases/releases/latest");
	private static final Pattern VERSION = Pattern.compile("^v?(\\d+)\\.(\\d+)\\.(\\d+)$");
	private static volatile String newerVersion;

	private UpdateNotice() {}

	static void init() {
		String installed = FabricLoader.getInstance().getModContainer("otix")
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof TitleScreen) {
				ScreenEvents.afterExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> {
					String version = newerVersion;
					if (version == null) return;
					var font = Minecraft.getInstance().font;
					String label = Component.translatable("otix.update.available", version).getString();
					int y = height - 23;
					graphics.fill(6, y, 18 + font.width(label), y + 17, 0xDD17111F);
					graphics.fill(6, y, 8, y + 17, 0xFF8B45E0);
					graphics.text(font, label, 12, y + 4, 0xFFF2F4F7, false);
				});
			}
		});

		var request = HttpRequest.newBuilder(LATEST)
				.timeout(Duration.ofSeconds(10))
				.header("Accept", "application/vnd.github+json")
				.header("User-Agent", "Otix-Mod")
				.GET().build();
		HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
				.sendAsync(request, HttpResponse.BodyHandlers.ofString())
				.thenAccept(response -> {
					if (response.statusCode() != 200) return;
					var release = JsonParser.parseString(response.body()).getAsJsonObject();
					String tag = release.get("tag_name").getAsString();
					if (isNewer(tag, installed)) newerVersion = tag.startsWith("v") ? tag.substring(1) : tag;
				})
				.exceptionally(error -> null); // Offline or unavailable: leave the menu unchanged.
	}

	static boolean isNewer(String candidate, String installed) {
		var a = VERSION.matcher(candidate);
		var b = VERSION.matcher(installed);
		if (!a.matches() || !b.matches()) return false;
		try {
			for (int i = 1; i <= 3; i++) {
				int comparison = Integer.compare(Integer.parseInt(a.group(i)), Integer.parseInt(b.group(i)));
				if (comparison != 0) return comparison > 0;
			}
		} catch (NumberFormatException ignored) {
			return false;
		}
		return false;
	}
}
