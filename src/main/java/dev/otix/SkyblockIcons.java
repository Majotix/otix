package dev.otix;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Item icons from Hypixel's public item list: item model, head skin and glint. */
public final class SkyblockIcons {
	private static final String URL = "https://api.hypixel.net/v2/resources/skyblock/items";
	private static volatile Map<String, JsonObject> items = Map.of();
	private static boolean requested;

	/** Fetches the list once, the first time it is needed. */
	static synchronized void load() {
		if (requested) return;
		requested = true;
		Thread thread = new Thread(() -> {
			try {
				var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
				var request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(30)).build();
				var response = client.send(request, HttpResponse.BodyHandlers.ofString());
				if (response.statusCode() == 200) items = parse(response.body());
			} catch (Exception e) {
				System.err.println("Otix: item list not loaded: " + e);
			}
			if (items.isEmpty()) requested = false; // try again next time
		}, "otix-items");
		thread.setDaemon(true);
		thread.start();
	}

	private static Map<String, JsonObject> parse(String json) {
		Map<String, JsonObject> result = new HashMap<>();
		for (JsonElement element : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("items")) {
			JsonObject item = element.getAsJsonObject();
			if (!item.has("name")) continue;
			String key = key(item.get("name").getAsString());
			if (NucleusRoll.isReward(key)) result.put(key, item);
		}
		return result;
	}

	// drops color codes and leading symbols such as the gemstone icons
	private static String key(String name) {
		return name.replaceAll("§.|%%\\w+%%", "").replaceAll("^[^\\p{L}\\p{N}]+", "").trim().toLowerCase(Locale.ROOT);
	}

	/** The SkyBlock look of an item, or EMPTY if it is unknown or its texture is not loaded. */
	static ItemStack stack(String name) {
		return build(key(name));
	}

	private static ItemStack build(String key) {
		JsonObject item = items.get(key);
		Minecraft client = Minecraft.getInstance();
		if (item == null || client.level == null) return ItemStack.EMPTY;

		JsonObject components = new JsonObject();
		String base = "minecraft:paper";
		if (item.has("item_model")) {
			Identifier model = Identifier.tryParse(item.get("item_model").getAsString());
			// without the resource pack the model would show as the missing texture
			if (model == null || client.getResourceManager()
					.getResource(Identifier.fromNamespaceAndPath(model.getNamespace(), "items/" + model.getPath() + ".json"))
					.isEmpty()) return ItemStack.EMPTY;
			components.addProperty("minecraft:item_model", model.toString());
		} else if (item.has("skin")) {
			base = "minecraft:player_head";
			JsonObject property = new JsonObject();
			property.addProperty("name", "textures");
			property.addProperty("value", skin(item.get("skin")));
			JsonArray properties = new JsonArray();
			properties.add(property);
			JsonObject profile = new JsonObject();
			profile.add("properties", properties);
			components.add("minecraft:profile", profile);
		} else {
			return ItemStack.EMPTY; // old material names: keep the built-in vanilla icon
		}
		if (item.has("glowing") && item.get("glowing").getAsBoolean()) {
			components.addProperty("minecraft:enchantment_glint_override", true);
		}

		JsonObject json = new JsonObject();
		json.addProperty("id", base);
		json.addProperty("count", 1);
		json.add("components", components);
		var ops = client.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		return ItemStack.CODEC.parse(ops, json).result().orElse(ItemStack.EMPTY);
	}

	// the list holds a {value: ...} object, a base64 string or a bare texture hash
	private static String skin(JsonElement skin) {
		if (skin.isJsonObject()) return skin.getAsJsonObject().get("value").getAsString();
		String value = skin.getAsString();
		if (!value.matches("[0-9a-f]{40,64}")) return value;
		String textures = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + value + "\"}}}";
		return Base64.getEncoder().encodeToString(textures.getBytes(StandardCharsets.UTF_8));
	}
}
