package xyz.benjilabs.toolstats;

import java.io.InputStreamReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

public class ToolStatsCheck {
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static final Component OTHER = Component.text("Durability from another plugin");
    private static final class Tool extends ItemStack {
        final Material type;
        int damage;
        boolean unbreakable;
        String maker;
        List<Component> lore = List.of(OTHER);

        Tool(Material type, int left) {
            this.type = type;
            damage = 100 - left;
        }
        @Override public Tool clone() {
            Tool copy = new Tool(type, 100 - damage);
            copy.maker = maker;
            copy.lore = lore;
            copy.unbreakable = unbreakable;
            return copy;
        }
        @Override public Material getType() { return type; }
        @Override public Component effectiveName() { return Component.text("Favourite tool"); }
        @Override public PersistentDataContainer getPersistentDataContainer() {
            return proxy(PersistentDataContainer.class, (o,m,a) -> switch (m.getName()) {
                case "get" -> maker;
                case "set" -> { maker = (String) a[2]; yield null; }
                default -> throw new AssertionError(m);
            });
        }
        @Override public ItemMeta getItemMeta() {
            return proxy(Damageable.class, (o,m,a) -> switch (m.getName()) {
                case "getDamage" -> damage;
                case "hasMaxDamage" -> true;
                case "getMaxDamage" -> 100;
                case "getPersistentDataContainer" -> getPersistentDataContainer();
                case "isUnbreakable" -> unbreakable;
                case "lore" -> {
                    if (a == null) yield lore;
                    lore = ((List<?>) a[0]).stream().map(Component.class::cast).toList();
                    yield null;
                }
                default -> throw new AssertionError(m);
            });
        }
        @Override public boolean setItemMeta(ItemMeta meta) { return true; }
        void checkLore(String name, String remaining) {
            assert lore.size() == 3 && lore.getFirst().equals(OTHER);
            assert plain(lore.get(1)).equals("Crafted by " + name);
            assert plain(lore.get(2)).equals("Durability " + remaining) : plain(lore.get(2));
        }
    }

    private final ToolListener listener = new ToolListener(new NamespacedKey("toolstats", "maker"));
    private final YamlConfiguration config = new YamlConfiguration();
    private int sounds;
    private String action;
    private String currentName = "Farmer";
    private final Player player = proxy(Player.class, (o,m,a) -> switch (m.getName()) {
        case "getName" -> currentName;
        case "getLocation" -> null;
        case "playSound" -> {
            assert a[1].equals("minecraft:entity.experience_orb.pickup");
            sounds++;
            yield null;
        }
        case "sendActionBar" -> { action = plain((Component) a[0]); yield null; }
        default -> throw new AssertionError(m);
    });

    private Tool craft(Tool input) {
        ItemStack[] result = {new Tool(Material.DIAMOND_PICKAXE, 100)};
        var grid = proxy(CraftingInventory.class, (o,m,a) -> switch (m.getName()) {
            case "getResult" -> result[0];
            case "setResult" -> { result[0] = (ItemStack)a[0]; yield null; }
            case "getMatrix" -> new ItemStack[]{null, input};
            default -> throw new AssertionError(m);
        });
        InventoryView view = proxy(InventoryView.class, (o,m,a) -> player);
        listener.onCraft(new PrepareItemCraftEvent(grid, view, input != null));
        return (Tool) result[0];
    }

    private void hit(Tool tool, int cost, int expectedDings) {
        int before = tool.damage;
        sounds = 0;
        action = "";
        var event = new PlayerItemDamageEvent(player, tool, cost, cost + 1);
        listener.onDamage(event);
        assert tool.damage == before && event.getDamage() == cost && !event.isCancelled();
        assert sounds == expectedDings : sounds;
        if (!tool.unbreakable) tool.damage += cost;
    }

    private void run() throws Exception {
        try (var input = getClass().getResourceAsStream("/config.yml")) {
            config.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }
        listener.configure(config);
        Tool tool = craft(null);
        tool.checkLore("Farmer", "100 / 100");
        currentName = "AnotherPlayer";
        Tool repaired = craft(tool);
        repaired.checkLore("Farmer", "100 / 100");
        var smith = proxy(SmithingInventory.class, (o,m,a) -> tool);
        var view = proxy(InventoryView.class, (o,m,a) -> smith);
        var upgrade = new PrepareSmithingEvent(view, new Tool(Material.NETHERITE_PICKAXE, 98));
        listener.onSmith(upgrade);
        ((Tool)upgrade.getResult()).checkLore("Farmer", "98 / 100");
        var anvil = proxy(AnvilInventory.class, (o,m,a) -> tool);
        var anvilPreview = new PrepareAnvilEvent(proxy(AnvilView.class, (o,m,a) -> anvil),
                new Tool(Material.DIAMOND_PICKAXE, 55));
        listener.onAnvil(anvilPreview);
        ((Tool) anvilPreview.getResult()).checkLore("Farmer", "55 / 100");
        var stone = proxy(GrindstoneInventory.class, (o,m,a) -> tool);
        var stonePreview = new PrepareGrindstoneEvent(proxy(InventoryView.class, (o,m,a) -> stone),
                new Tool(Material.DIAMOND_PICKAXE, 89));
        listener.onGrindstone(stonePreview);
        ((Tool) stonePreview.getResult()).checkLore("Farmer", "89 / 100");
        craft(new Tool(Material.DIAMOND_PICKAXE, 22)).checkLore("Unknown", "100 / 100");
        assert plain(listener.inspect(tool)).contains("Crafted by Farmer");

        for (int left = 99; left >= 1; left--) {
            boolean warning = List.of(20,10,5,1).contains(left);
            hit(tool, 1, warning ? 1 : 0);
            tool.checkLore("Farmer", left + " / 100");
            assert action.contains("Low durability!") == warning;
        }
        var mend = new PlayerItemMendEvent(player, tool, EquipmentSlot.HAND, null, 25, 12);
        listener.onMend(mend);
        assert tool.damage == 99;
        tool.damage -= 25;
        tool.checkLore("Farmer", "26 / 100");
        hit(tool, 23, 1);
        tool.checkLore("Farmer", "3 / 100");
        hit(tool, 0, 0);
        hit(tool, 1, 0);
        var denied = new PlayerItemDamageEvent(player, tool, 1, 1);
        denied.setCancelled(true);
        listener.onDamage(denied);
        assert sounds == 0;
        tool.checkLore("Farmer", "2 / 100");
        hit(tool, 1, 1);
        hit(tool, 1, 0);

        var found = new Tool(Material.SHEARS, 31);
        assert plain(listener.inspect(found)).contains("Unknown");
        assert found.maker == null;
        assert listener.inspect(new Tool(Material.STONE, 100)) == null;
        assert listener.inspect(null) == null;
        config.set("warning-thresholds", List.of(30, -5, 0, 30));
        config.set("show-durability-on-use", false);
        listener.configure(config);
        hit(found, 1, 1);
        assert action.contains("30 / 100");
        hit(found, 1, 0);
        assert action.isEmpty();
        config.set("warning-sound", false);
        listener.configure(config);
        found.damage = 69;
        hit(found, 1, 0);
        assert action.contains("Low durability!");
        config.set("warning-thresholds", List.of());
        config.set("warning-sound", true);
        listener.configure(config);
        found.damage = 69;
        hit(found, 1, 0);
        assert action.isEmpty();
        found.unbreakable = true;
        assert plain(listener.inspect(found)).contains("Unbreakable");
        System.out.println("Crafting, repairs, upgrades, lore, warning thresholds, cancellation and Mending passed.");
    }

    public static void main(String[] args) throws Exception {
        new ToolStatsCheck().run();
    }
}
