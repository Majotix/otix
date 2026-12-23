package dev.otix.loader;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.impl.FabricLoaderImpl;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.jar.JarFile;

/**
 * Loads the newest Otix release before mixins and entrypoints run.
 * A language adapter is the earliest point at which Fabric runs mod code.
 */
public final class OtixLoader implements LanguageAdapter {
	static final String MOD_ID = "otix";
	private static final String REPO = "Majotix/otix-releases";
	private static final String MINECRAFT = "~26.3";

	public OtixLoader() {
		var fabric = FabricLoaderImpl.INSTANCE;
		if (fabric.isDevelopmentEnvironment()) return;
		if (fabric.getModContainer(MOD_ID).isPresent()) {
			throw new IllegalStateException("Remove the otix jar from the mods folder, the Otix Loader downloads it itself.");
		}
		try {
			Path cache = Files.createDirectories(fabric.getConfigDir().resolve("otix").resolve("loader"));
			Path jar;
			try {
				jar = latest(cache);
			} catch (Exception e) {
				System.err.println("Otix Loader: update check failed, using the cached version: " + e);
				jar = cached(cache);
			}
			if (jar == null) throw new IllegalStateException("No Otix version available. Check your internet connection.");
			new ModInjector(fabric).inject(jar);
		} catch (Exception e) {
			throw new IllegalStateException("Otix Loader failed: " + e.getMessage(), e);
		}
	}

	private static Path latest(Path cache) throws Exception {
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
				.followRedirects(HttpClient.Redirect.NORMAL).build();
		var response = http.send(request("https://api.github.com/repos/" + REPO + "/releases/latest"),
				HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) throw new IOException("GitHub answered " + response.statusCode());
		JsonObject release = JsonParser.parseString(response.body()).getAsJsonObject();
		String tag = release.get("tag_name").getAsString();
		String name = "otix-" + (tag.startsWith("v") ? tag.substring(1) : tag) + ".jar";
		if (!name.matches("otix-\\d+\\.\\d+\\.\\d+\\.jar")) throw new IOException("Unexpected tag " + tag);

		for (var element : release.getAsJsonArray("assets")) {
			JsonObject asset = element.getAsJsonObject();
			if (!asset.get("name").getAsString().equals(name)) continue;
			String digest = asset.get("digest").getAsString();
			Path jar = cache.resolve(name);
			if (Files.exists(jar) && hash(jar).equalsIgnoreCase(digest)) return jar;

			String url = asset.get("browser_download_url").getAsString();
			if (!url.startsWith("https://github.com/" + REPO + "/releases/download/")) throw new IOException("Bad URL");
			Path part = cache.resolve(name + ".part");
			var download = http.send(request(url), HttpResponse.BodyHandlers.ofFile(part));
			if (download.statusCode() != 200 || !hash(part).equalsIgnoreCase(digest) || !compatible(part)) {
				Files.deleteIfExists(part);
				throw new IOException("Download rejected: " + name);
			}
			Files.move(part, jar, StandardCopyOption.REPLACE_EXISTING);
			removeOthers(cache, jar);
			return jar;
		}
		throw new IOException("Release has no " + name);
	}

	private static Path cached(Path cache) throws Exception {
		Path best = null;
		Version bestVersion = null;
		try (var files = Files.newDirectoryStream(cache, "otix-*.jar")) {
			for (Path jar : files) {
				Version version = Version.parse(jar.getFileName().toString().replaceAll("^otix-|\\.jar$", ""));
				if (compatible(jar) && (best == null || version.compareTo(bestVersion) > 0)) {
					best = jar;
					bestVersion = version;
				}
			}
		}
		return best;
	}

	private static void removeOthers(Path cache, Path keep) throws IOException {
		try (var files = Files.newDirectoryStream(cache, "otix-*.jar")) {
			for (Path jar : files) {
				if (!jar.equals(keep)) Files.delete(jar);
			}
		}
	}

	private static boolean compatible(Path path) throws IOException {
		try (JarFile jar = new JarFile(path.toFile());
				var reader = new InputStreamReader(jar.getInputStream(jar.getEntry("fabric.mod.json")), StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject()
					.getAsJsonObject("depends").get("minecraft").getAsString().equals(MINECRAFT);
		}
	}

	private static String hash(Path file) throws Exception {
		return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
	}

	private static HttpRequest request(String url) {
		return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
				.header("User-Agent", "Otix-Loader").GET().build();
	}

	@Override
	public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
		throw new LanguageAdapterException("Otix Loader is not a language adapter");
	}
}
