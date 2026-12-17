package dev.veeda.build;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Populate the project cache without exposing incomplete downloads to compilation. */
public final class FetchCreateBaseline {
    private final Path cache;
    private final boolean offline;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(30))
            .build();

    private FetchCreateBaseline(Path root, boolean offline) throws Exception {
        cache = Files.createDirectories(root.resolve(".gradle"));
        this.offline = offline;
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var fetch = new FetchCreateBaseline(root, Boolean.parseBoolean(args[1]));
        JsonObject pins = JsonParser.parseString(Files.readString(root.resolve("build-config/extraction.json")))
                .getAsJsonObject();
        for (String key : new String[] {"original", "polymer", "sgui"}) {
            fetch.jar(pins.get(key + "_jar").getAsString(), pins.get(key + "_url").getAsString(),
                    pins.get(key + "_sha256").getAsString());
        }
        fetch.sources(pins.get("source_reference").getAsString(), pins.get("source_tree_sha256").getAsString());
    }

    private InputStream download(String url) throws Exception {
        if (offline) throw new IllegalStateException("Missing cached dependency for " + url + ". Run fetchCreateBaseline without --offline.");
        System.out.println("Fetching " + url);
        var request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "createpoly-build")
                .timeout(Duration.ofMinutes(5)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IllegalStateException("HTTP " + response.statusCode() + " for " + url);
        }
        return response.body();
    }

    private void jar(String name, String url, String expected) throws Exception {
        Path target = cache.resolve(name);
        if (Files.exists(target)) {
            verify(target, expected);
        } else {
            Path tmp = Files.createTempFile(cache, name, ".part");
            try {
                try (InputStream body = download(url); var out = Files.newOutputStream(tmp)) {
                    body.transferTo(out);
                }
                verify(tmp, expected);
                Files.move(tmp, target);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
        System.out.println("Verified " + name);
    }

    private static void verify(Path file, String expected) throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) hash.update(buffer, 0, n);
        }
        String actual = HexFormat.of().formatHex(hash.digest());
        if (!actual.equals(expected)) throw new IllegalStateException(
                "SHA-256 mismatch for " + file + ". Expected " + expected + ", got " + actual);
    }

    private void sources(String ref, String expected) throws Exception {
        Path parent = Files.createDirectories(cache.resolve("create-fly-source"));
        Path target = parent.resolve(ref);
        if (Files.exists(target)) {
            if (!CreatePatches.sourceDigest(target).equals(expected))
                throw new IllegalStateException("Cached Create Fly source checksum mismatch at " + target);
        } else {
            Path tmp = Files.createTempDirectory(parent, "partial-");
            try {
                String prefix = "Create-Fly-" + ref + "/src/main/java/";
                try (var zip = new ZipInputStream(download("https://codeload.github.com/ZurrTum/Create-Fly/zip/" + ref))) {
                    for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                        if (entry.isDirectory() || !entry.getName().startsWith(prefix)) continue;
                        Path out = tmp.resolve(entry.getName().substring(prefix.length())).normalize();
                        if (!out.startsWith(tmp)) throw new IllegalStateException("Unsafe path " + entry.getName());
                        Files.createDirectories(out.getParent());
                        Files.copy(zip, out);
                    }
                }
                if (!CreatePatches.sourceDigest(tmp).equals(expected))
                    throw new IllegalStateException("Downloaded Create Fly source checksum mismatch for " + ref);
                Files.move(tmp, target);
            } finally {
                if (Files.exists(tmp)) {
                    try (var paths = Files.walk(tmp)) {
                        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
                    }
                }
            }
        }
        System.out.println("Verified Create Fly source " + ref);
    }
}
