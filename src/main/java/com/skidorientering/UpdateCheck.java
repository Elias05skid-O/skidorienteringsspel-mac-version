package com.skidorientering;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks on GitHub for a newer version of the game than the one running: the latest release in the repository
 * of {@link AppInfo#updatesRepo()}, whose tag is the version, such as "v1.0.1". The player is then offered the
 * page to download it from. Nothing is downloaded or installed by itself.
 */
public final class UpdateCheck {
    /** A newer version, and the page it can be downloaded from. */
    public record Update(String version, URI page) {
    }

    private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern PAGE = Pattern.compile("\"html_url\"\\s*:\\s*\"([^\"]+/releases/tag/[^\"]+)\"");

    private UpdateCheck() {
    }

    /**
     * Asks GitHub in the background. Without a repository, without internet or on any problem, the answer is
     * empty: the game is played as usual.
     * @return a newer version, or empty
     */
    public static CompletableFuture<Optional<Update>> newerVersion() {
        String repo = AppInfo.updatesRepo();
        String running = AppInfo.version();
        if (repo.isEmpty() || !repo.matches("[\\w.-]+/[\\w.-]+") || running.equals("utveckling")) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://api.github.com/repos/" + repo + "/releases/latest"))
                .timeout(Duration.ofSeconds(8))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Skidorienteringsspelet")
                .build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> response.statusCode() == 200
                        ? parse(response.body(), running) : Optional.<Update>empty())
                .exceptionally(problem -> Optional.empty());
    }

    static Optional<Update> parse(String json, String running) {
        Matcher tag = TAG.matcher(json);
        Matcher page = PAGE.matcher(json);
        if (!tag.find() || !page.find()) {
            return Optional.empty();
        }
        String latest = tag.group(1).replaceFirst("^[vV]", "");
        if (compare(latest, running) <= 0) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Update(latest, URI.create(page.group(1))));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Compares versions such as "1.10.0" and "1.9.2" number by number.
     * @return less than 0, 0 or more than 0 as {@code a} is older than, the same as or newer than {@code b}
     */
    static int compare(String a, String b) {
        String[] as = a.split("\\.");
        String[] bs = b.split("\\.");
        for (int i = 0; i < Math.max(as.length, bs.length); i++) {
            int x = i < as.length ? number(as[i]) : 0;
            int y = i < bs.length ? number(bs[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static int number(String part) {
        Matcher digits = Pattern.compile("^\\d+").matcher(part);
        return digits.find() ? Integer.parseInt(digits.group()) : 0;
    }
}
