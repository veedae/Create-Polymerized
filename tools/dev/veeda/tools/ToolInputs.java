package dev.veeda.tools;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Paths the generators read. Arguments: project root and the Minecraft client jar (Loom's minecraft-client.jar).
 * Create's client sources and resources come from the pinned Create Fly commit in extraction.json, downloaded once to
 * .gradle/create-fly-client/&lt;commit&gt;/ (the build's own source cache only holds src/main/java).
 */
public final class ToolInputs {
    public final Path root;
    public final Path minecraftClient;
    public final Path assets;

    private ToolInputs(Path root, Path minecraftClient) {
        this.root = root;
        this.minecraftClient = minecraftClient;
        this.assets = root.resolve("main/resources/assets/create");
    }

    public static ToolInputs of(String[] args) {
        if (args.length < 2) throw new IllegalArgumentException("Arguments: <project root> <minecraft-client.jar>");
        return new ToolInputs(Path.of(args[0]), Path.of(args[1]));
    }

    public JsonObject extraction() {
        try {
            return JsonParser.parseString(Files.readString(root.resolve("build-config/extraction.json")))
                    .getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Path createJar() {
        return root.resolve(".gradle").resolve(extraction().get("original_jar").getAsString());
    }

    /** Create's src/client tree at the pinned commit: {@code java/...} and {@code resources/...}. */
    public Path createClient() throws IOException, InterruptedException {
        String commit = extraction().get("source_reference").getAsString();
        Path cache = root.resolve(".gradle/create-fly-client").resolve(commit);
        if (Files.isDirectory(cache)) return cache;
        Path download = root.resolve(".gradle/create-fly-client-download");
        deleteTree(download);
        String prefix = "Create-Fly-" + commit + "/src/client/";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://codeload.github.com/ZurrTum/Create-Fly/zip/" + commit))
                .build();
        HttpResponse<InputStream> response = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build()
                .send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) throw new IOException("Create Fly download failed: " + response.statusCode());
        try (ZipInputStream zip = new ZipInputStream(response.body())) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (!entry.getName().startsWith(prefix) || entry.isDirectory()) continue;
                String relative = entry.getName().substring(prefix.length());
                if (relative.contains("..")) throw new IOException("Unsafe archive path " + relative);
                Path target = download.resolve(relative);
                Files.createDirectories(target.getParent());
                Files.copy(zip, target);
            }
        }
        Files.createDirectories(cache.getParent());
        Files.move(download, cache);
        return cache;
    }

    public static byte[] entry(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) throw new IOException("Missing " + name + " in " + zip.getName());
        try (InputStream in = zip.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    public static Object json(ZipFile zip, String name) throws IOException {
        return PyJson.parse(new String(entry(zip, name), StandardCharsets.UTF_8));
    }

    public static void write(Path path, String text) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, text, StandardCharsets.UTF_8);
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (var walk = Files.walk(path)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
