package xyz.benjilabs.toolstats;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class ToolStatsPlugin extends JavaPlugin {
    private ToolListener tools;
    private UpdateChecker updates;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        tools = new ToolListener(new NamespacedKey(this, "maker"));
        updates = new UpdateChecker(this);
        var manager = getServer().getPluginManager();
        manager.registerEvents(tools, this);
        manager.registerEvents(updates, this);
        Objects.requireNonNull(getCommand("toolstats")).setExecutor(this);
        applySettings();
    }

    private void applySettings() {
        tools.configure(getConfig());
        updates.start();
    }

    @Override
    public void onDisable() {
        if (updates != null) updates.stop();
    }

    private void message(CommandSender sender, String text) {
        sender.sendMessage(Component.text("[BenjiLabs | ToolStats] ", NamedTextColor.AQUA)
                .append(Component.text(text, NamedTextColor.GRAY)));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 1) return false;
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "", "offhand" -> {
                if (!(sender instanceof Player player)) {
                    message(sender, "Inspect a tool in game or use /toolstats warnings.");
                    return true;
                }
                var inv = player.getInventory();
                var item = action.isEmpty() ? inv.getItemInMainHand() : inv.getItemInOffHand();
                var status = tools.inspect(item);
                if (status == null) message(sender, "Hold a tool in that hand to view its stats.");
                else player.sendMessage(status);
            }
            case "warnings" -> message(sender, tools.warningSummary());
            case "version" -> updates.sendStatus(sender);
            case "reload" -> {
                if (!sender.hasPermission("toolstats.reload")) {
                    message(sender, "You need toolstats.reload to reload settings.");
                    return true;
                }
                reloadConfig();
                applySettings();
                message(sender, "Configuration reloaded.");
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return List.of("offhand", "warnings", "version", "reload").stream()
                .filter(s -> s.startsWith(prefix))
                .filter(s -> !s.equals("reload") || sender.hasPermission("toolstats.reload"))
                .toList();
    }
}
