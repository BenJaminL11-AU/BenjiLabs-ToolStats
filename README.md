# BenjiLabs-ToolStats

See who made a tool, how much durability remains and when to switch tools. Built for **Paper 26.4** and **Java 25**.

Hover over a newly crafted tool to see its maker and durability. For example, a worn pickaxe might show these lines.

> Crafted by Alex<br>
> Durability 20 / 1561

A private ding and a red warning above the hotbar alert the player using the tool at **20, 10, 5 and 1 durability points**. A hit that crosses several thresholds makes one sound. The warning does not stop the tool from breaking.

## Install

1. Stop Paper and copy [BenjiLabs-ToolStats-1.0.1.jar](https://github.com/BenJaminL11-AU/BenjiLabs-ToolStats/releases/download/v1.0.1/BenjiLabs-ToolStats-1.0.1.jar) into `plugins/`.
2. Start Paper and craft a tool. Hover over it or run `/toolstats` while holding it.
3. Edit `plugins/BenjiLabs-ToolStats/config.yml` and use `/toolstats reload` to apply changes.

The plugin runs independently of the rest of the BenjiLabs suite. Players do not need a client mod.

## Commands

Both `/toolstats` and `/tstats` work.

| Command | Purpose |
| --- | --- |
| `/toolstats` | Inspect the main-hand tool. |
| `/toolstats offhand` | Inspect the off-hand tool. |
| `/toolstats warnings` | Check the active warning levels and sound setting. |
| `/toolstats version` | Show the installed version and cached GitHub status. |
| `/toolstats reload` | Reload the configuration. Requires `toolstats.reload`, granted to operators by default. |

## Set your warning levels

Use positive durability values in [config.yml](src/main/resources/config.yml). To hear one ding at 30 points, set the following line.

```yaml
warning-thresholds: [30]
```

- Use `[50, 25, 10, 5, 1]` for more warnings or `[]` for none.
- Set `warning-sound: false` to keep visual warnings only.
- Set `show-durability-on-use: false` to show the action bar only when a warning triggers.
- Set `show-load-message: false` to hide the private join message.

One durability point often corresponds to one block mined. Unbreaking can prevent wear, and some actions cost several points. The plugin uses the damage reported by Paper. Cancelled damage and zero-cost uses are silent. Repair above a threshold to re-arm it. A tool already below a threshold will give its next alert when it crosses a lower configured level.

## Tool history and compatibility

- The crafting player's name is stored on the tool at creation. Trading or handing it to another player leaves that name intact.
- Anvil repairs, grindstones, Mending and smithing upgrades retain the maker. Combining tools uses the base tool, or the first matching input in the crafting grid.
- Loot, old tools and other items without a recorded maker show **Unknown**. Select, use or inspect an older tool to refresh its tooltip. The plugin does not scan chests or every inventory each tick.
- Supported tools include pickaxes, axes, shovels, hoes, shears, brushes, fishing rods, flint and steel and both kinds of steering sticks. It also tracks swords, spears, bows, crossbows, tridents, maces and shields.
- The plugin adds two lines of lore and preserves other lore. Servers using strict item comparisons, custom crafting or items with hidden tooltips should check compatibility on a staging server. Changes made by other plugins outside normal Paper events may need a reselect or inspection to refresh the display.

## Optional GitHub checks

Fresh installs check [GitHub Releases](https://github.com/BenJaminL11-AU/BenjiLabs-ToolStats/releases) in the background every six hours. Players with `toolstats.update-notify` (operators by default) see a link on join when a newer stable release is available. The plugin sends no player details and never installs updates automatically. Set `updates.enabled` to `false` to opt out.

**Upgrading from v1.0.0** — Stop Paper, replace the old JAR and keep your existing configuration. To enable update checks, set `enabled` under `updates` to `true` in `config.yml`. Restart and run `/toolstats version` after the first check.

## Build and test

Run `./gradlew clean build` on Linux or macOS or `.\gradlew.bat clean build` on Windows using JDK 25. The Gradle 9.2.1 wrapper targets Paper API 26.4 build 64 alpha. The output JAR is in `build/libs/`.

The build runs `pluginCheck` and `releaseCheck` with assertions enabled. The simulated checks cover crafting, repairs, upgrades, existing lore, unknown makers, durability changes, cancelled damage, warning settings, Mending and release comparisons.
