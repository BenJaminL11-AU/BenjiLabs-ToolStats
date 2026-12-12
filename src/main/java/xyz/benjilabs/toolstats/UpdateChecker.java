package xyz.benjilabs.toolstats;

import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Join messages are local. The optional background task only checks published releases. */
final class UpdateChecker implements Listener {
    private static final Pattern REPO = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9-]*/[a-zA-Z0-9_][a-zA-Z0-9._-]*");
    private static final Pattern TAG = Pattern.compile("[vV]?[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}");
    private final JavaPlugin plugin;
    private final String name, version;
    private final Component loaded;
    private BukkitTask task;
    private volatile Snapshot snapshot = new Snapshot("disabled", null);
    private volatile int generation;
    private record Snapshot(String status, String newer) {}

    UpdateChecker(JavaPlugin plugin) {
        this.plugin = plugin;
        name = plugin.getPluginMeta().getName();
        version = plugin.getPluginMeta().getVersion();
        loaded = Component.text(name, NamedTextColor.AQUA)
                .append(Component.text(" has loaded.", NamedTextColor.GREEN));
    }

    void start() {
        stop();
        var config = plugin.getConfig();
        if (!config.getBoolean("updates.enabled", false)) return;
        String repo = config.getString("updates.github-repository", "").strip();
        if (!REPO.matcher(repo).matches()) {
            plugin.getLogger().warning("Set updates.github-repository to owner/repository.");
            snapshot = new Snapshot("invalid repository", null);
            return;
        }
        int epoch = generation;
        long period = Math.clamp(config.getInt("updates.check-interval-hours", 6), 1, 168) * 72000L;
        snapshot = new Snapshot("pending", null);
        task = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
                plugin, () -> check(repo, epoch), 20L, period);
    }

    void stop() {
        generation++;
        if (task != null) task.cancel();
        task = null;
        snapshot = new Snapshot("disabled", null);
    }

    private void check(String repo, int epoch) {
        if (epoch != generation) return;
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()) {
            var request = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + repo + "/releases/latest"))
                    .timeout(Duration.ofSeconds(15)).header("Accept", "application/vnd.github+json")
                    .header("User-Agent", name + "/" + version).GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new java.io.IOException("HTTP " + response.statusCode());
            String latest = release(response.body());
            boolean newer = isNewer(latest, version);
            if (generation != epoch) return;
            snapshot = new Snapshot("latest release v" + latest, newer ? latest : null);
            plugin.getLogger().info("Installed v" + version + ", latest GitHub release v" + latest
                    + (newer ? " — https://github.com/" + repo + "/releases/latest" : ""));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            if (generation != epoch) return;
            snapshot = new Snapshot("unavailable", null);
            plugin.getLogger().warning("GitHub release check for " + repo + " failed (" + ex.getMessage() + ").");
        }
    }

    static String release(String json) {
        var result = JsonParser.parseString(json).getAsJsonObject();
        if (result.get("draft").getAsBoolean() || result.get("prerelease").getAsBoolean())
            throw new IllegalArgumentException("Expected a published stable release");
        String tag = result.get("tag_name").getAsString().strip();
        if (!TAG.matcher(tag).matches()) throw new IllegalArgumentException("Expected a vX.Y.Z release tag");
        return tag.replaceFirst("^[vV]", "");
    }

    static boolean isNewer(String latest, String installed) {
        return java.util.Arrays.compare(parts(latest), parts(installed)) > 0;
    }

    private static int[] parts(String version) {
        return java.util.Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        if (plugin.getConfig().getBoolean("show-load-message", true)) player.sendMessage(loaded);
        var cached = snapshot;
        if (cached.newer() != null && plugin.getConfig().getBoolean("updates.notify-on-join", true)
                && player.hasPermission("toolstats.update-notify")) {
            player.sendMessage(link(Component.text(name + " v" + cached.newer() + " is available.", NamedTextColor.GOLD)));
        }
    }

    private Component link(Component message) {
        String repo = plugin.getConfig().getString("updates.github-repository", "").strip();
        if (!REPO.matcher(repo).matches()) return message;
        return message.append(Component.text(" View release", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.openUrl("https://github.com/" + repo + "/releases/latest")));
    }

    void sendStatus(CommandSender sender) {
        var status = snapshot;
        var message = Component.text(name + " v" + version + " • GitHub " + status.status(), NamedTextColor.AQUA);
        sender.sendMessage(status.newer() == null ? message : link(message));
    }
}
