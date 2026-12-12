package xyz.benjilabs.toolstats;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;

final class ToolListener implements Listener {
    private static final String MARK = "benjilabs-toolstats:";
    private static final NumberFormat COUNT = NumberFormat.getIntegerInstance(Locale.US);
    private final NamespacedKey maker;
    private final NamespacedKey blocksMined;
    private List<Integer> levels = List.of(20, 10, 5, 1);
    private boolean sound = true;
    private boolean onUse = true;

    ToolListener(NamespacedKey maker) {
        this.maker = maker;
        this.blocksMined = new NamespacedKey(maker.getNamespace(), "blocks_mined");
    }

    void configure(ConfigurationSection config) {
        levels = config.getIntegerList("warning-thresholds").stream().filter(n -> n > 0)
                .distinct().sorted(Comparator.reverseOrder()).toList();
        sound = config.getBoolean("warning-sound", true);
        onUse = config.getBoolean("show-durability-on-use", true);
    }

    String warningSummary() {
        if (levels.isEmpty()) return "Durability warnings are off.";
        return "Warn at " + levels + " durability remaining. Sound " + (sound ? "on." : "off.");
    }

    private static boolean supported(ItemStack item) {
        if (item == null) return false;
        Material type = item.getType();
        String name = type.name();
        return name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_HOE")
                || name.endsWith("_SHOVEL") || name.endsWith("_SWORD") || name.endsWith("_SPEAR")
                || switch (type) {
                    case SHEARS, FISHING_ROD, FLINT_AND_STEEL, BRUSH, CARROT_ON_A_STICK,
                         WARPED_FUNGUS_ON_A_STICK, BOW, CROSSBOW, TRIDENT, MACE, SHIELD -> true;
                    default -> false;
                };
    }

    private record History(String author, long blocks) {}

    private record Stats(String author, int left, int max, boolean unbreakable, long blocks) {
        Component mined() {
            return Component.text("Blocks mined ", NamedTextColor.GRAY)
                    .append(Component.text(COUNT.format(blocks), NamedTextColor.GOLD));
        }

        Component byline() {
            return Component.text("Crafted by ", NamedTextColor.GRAY)
                    .append(Component.text(author == null ? "Unknown" : author, NamedTextColor.AQUA));
        }

        Component durability(boolean low) {
            String value = unbreakable ? "Unbreakable" : left + " / " + max;
            return Component.text("Durability ", NamedTextColor.GRAY)
                    .append(Component.text(value, low ? NamedTextColor.RED : NamedTextColor.GREEN));
        }
    }

    private History history(ItemStack item) {
        if (!supported(item)) return null;
        var data = item.getPersistentDataContainer();
        return new History(data.get(maker, PersistentDataType.STRING),
                data.getOrDefault(blocksMined, PersistentDataType.LONG, 0L));
    }

    private Stats refresh(ItemStack item, History base, int damageDelta) {
        return refresh(item, base, damageDelta, false);
    }

    // The damage and Mending events fire before Paper applies the change.
    // Compute the display value without changing the item's actual wear.
    private Stats refresh(ItemStack item, History base, int damageDelta, boolean mined) {
        if (!supported(item) || !(item.getItemMeta() instanceof Damageable meta)) return null;
        int max = meta.hasMaxDamage() ? meta.getMaxDamage() : item.getType().getMaxDurability();
        if (max <= 0) return null;
        var data = meta.getPersistentDataContainer();
        String author = data.get(maker, PersistentDataType.STRING);
        boolean saveMaker = author == null && base != null && base.author != null;
        if (saveMaker) {
            author = base.author;
            data.set(maker, PersistentDataType.STRING, author);
        }
        long stored = data.getOrDefault(blocksMined, PersistentDataType.LONG, 0L);
        long blocks = Math.max(0L, base == null ? stored : base.blocks);
        if (mined && blocks < Long.MAX_VALUE) blocks++;
        if (blocks != stored) data.set(blocksMined, PersistentDataType.LONG, blocks);
        boolean changed = saveMaker || blocks != stored;
        int left = Math.clamp((long) max - meta.getDamage() - damageDelta, 0, max);
        if (left == 0 && damageDelta > 0) return null;
        var stats = new Stats(author, left, max, meta.isUnbreakable(), blocks);
        var old = meta.lore();
        var lines = old == null ? new ArrayList<Component>() : new ArrayList<>(old);
        // Hidden insertion markers keep other plugins' lore intact, even with similar labels.
        lines.removeIf(line -> (MARK + "maker").equals(line.insertion()) || (MARK + "wear").equals(line.insertion())
                || (MARK + "blocks").equals(line.insertion()));
        if (lines.size() > 253) {
            if (changed) item.setItemMeta(meta);
            return stats;
        }
        lines.add(stats.byline().decoration(TextDecoration.ITALIC, false).insertion(MARK + "maker"));
        lines.add(stats.durability(isLow(stats)).decoration(TextDecoration.ITALIC, false).insertion(MARK + "wear"));
        lines.add(stats.mined().decoration(TextDecoration.ITALIC, false).insertion(MARK + "blocks"));
        if (changed || !lines.equals(old)) {
            meta.lore(lines);
            item.setItemMeta(meta);
        }
        return stats;
    }

    private boolean isLow(Stats stats) {
        return !stats.unbreakable && !levels.isEmpty() && stats.left <= levels.getFirst();
    }

    Component inspect(ItemStack item) {
        Stats stats = refresh(item, null, 0);
        if (stats == null) return null;
        return item.effectiveName().append(Component.text(" • ", NamedTextColor.DARK_GRAY))
                .append(stats.byline()).append(Component.text(" • ", NamedTextColor.DARK_GRAY))
                .append(stats.durability(isLow(stats))).append(Component.text(" • ", NamedTextColor.DARK_GRAY))
                .append(stats.mined());
    }

    // Count block breaks independently of item damage. Unbreaking can prevent wear,
    // and combat or a multi-point durability cost must never inflate the count.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (event.isCancelled()) return;
        Player player = event.getPlayer();
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) return;
        refresh(player.getInventory().getItemInMainHand(), null, 0, true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent event) {
        var inventory = event.getInventory();
        var result = inventory.getResult();
        if (!supported(result)) return;
        // Set the preview so normal clicks and every shift-crafted output carry the same data.
        History base = event.isRepair() ? null : new History(event.getView().getPlayer().getName(), 0);
        for (var input : inventory.getMatrix()) {
            if (input != null && input.getType() == result.getType()) {
                base = history(input);
                break;
            }
        }
        ItemStack output = result.clone();
        if (refresh(output, base, 0) != null) inventory.setResult(output);
    }

    private void prepare(com.destroystokyo.paper.event.inventory.PrepareResultEvent event, ItemStack base) {
        ItemStack result = event.getResult();
        if (!supported(result)) return;
        ItemStack output = result.clone();
        if (refresh(output, history(base), 0) != null) event.setResult(output);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent event) {
        prepare(event, event.getInventory().getFirstItem());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmith(PrepareSmithingEvent event) {
        prepare(event, event.getInventory().getInputEquipment());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGrindstone(PrepareGrindstoneEvent event) {
        var inventory = event.getInventory();
        var first = inventory.getUpperItem();
        prepare(event, supported(first) ? first : inventory.getLowerItem());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(PlayerItemDamageEvent event) {
        int loss = event.getDamage();
        if (loss <= 0 || event.isCancelled()) return;
        var item = event.getItem();
        Stats stats = refresh(item, null, loss);
        if (stats == null || stats.unbreakable) return;
        // Crossing several levels in one hit plays one sound. Mending naturally re-arms them.
        boolean warn = false;
        for (int level : levels) {
            if (stats.left <= level && (long) stats.left + loss > level) {
                warn = true;
                break;
            }
        }
        Player player = event.getPlayer();
        if (warn && sound) {
            player.playSound(player.getLocation(), "minecraft:entity.experience_orb.pickup", 0.85f, 1.15f);
        }
        if (warn || onUse) {
            Component label = warn ? Component.text("Low durability! ", NamedTextColor.RED) : Component.empty();
            player.sendActionBar(label.append(item.effectiveName())
                    .append(Component.text(" • ", NamedTextColor.DARK_GRAY))
                    .append(stats.durability(isLow(stats))));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMend(PlayerItemMendEvent event) {
        if (!event.isCancelled() && event.getRepairAmount() > 0) refresh(event.getItem(), null, -event.getRepairAmount());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var inventory = event.getPlayer().getInventory();
        // Refresh existing tooltips once on join, without a repeating inventory scan.
        for (ItemStack item : inventory.getStorageContents()) refresh(item, null, 0);
        refresh(inventory.getItemInOffHand(), null, 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSelect(PlayerItemHeldEvent event) {
        refresh(event.getPlayer().getInventory().getItem(event.getNewSlot()), null, 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        refresh(event.getMainHandItem(), null, 0);
        refresh(event.getOffHandItem(), null, 0);
    }
}
