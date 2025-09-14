package com.machina.machinawhisper;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Team;
import org.bukkit.Statistic;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class MachinaWhisperPlugin extends JavaPlugin {

    private final Set<UUID> muted = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Map<String, Long>> lastHint = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getLogger().info("MachinaWhisper enabled");
        startTicker();
        Objects.requireNonNull(getCommand("whisper")).setExecutor(this);
    }

    @Override
    public void onDisable() {
        getLogger().info("MachinaWhisper disabled");
    }

    private void startTicker() {
        int periodTicks = Math.max(1, getConfig().getInt("engine.period_ticks", 40));
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.isValid() || p.isDead()) continue;
                if (muted.contains(p.getUniqueId())) continue;

                if (!getConfig().getBoolean("engine.affect_creative", false)) {
                    if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
                }

                checkTriggers(p);
            }
        }, periodTicks, periodTicks);
    }

    private void checkTriggers(Player p) {
        lavaProximity(p);
        lowHealth(p);
        lowHunger(p);
        creeperNearby(p);
        drowningRisk(p);
        fallRisk(p);
        worldBorderProximity(p);
        fireDamage(p);
        darkSurfaceAtNight(p);
        biomeWelcome(p);

        voidFallRisk(p);
        suffocationRisk(p);
        powderSnowRisk(p);
        lowDurabilityMainHand(p);
        inventoryFull(p);
        thunderstormWarning(p);
        phantomRisk(p);
        pvpProximity(p);
        tntPrimedNearby(p);
        bedNotSetAtNight(p);
        deepDarkness(p);
    }

    private boolean cool(Player p, String key) {
        long now = System.currentTimeMillis();
        int cd = Math.max(1, getConfig().getInt("cooldowns.default_seconds", 30));
        int per = getConfig().getInt("cooldowns." + key + "_seconds", cd);
        long next = lastFor(p, key) + per * 1000L;
        boolean ready = now >= next;
        if (ready) setLast(p, key, now);
        return ready;
    }

    private long lastFor(Player p, String key) {
        return lastHint.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).getOrDefault(key, 0L);
    }

    private void setLast(Player p, String key, long when) {
        lastHint.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(key, when);
    }

    private void send(Player p, String cfgKey, Map<String, String> ctx) {
        String title = color(apply(getConfig().getString("messages." + cfgKey + ".title", ""), ctx));
        String action = color(apply(getConfig().getString("messages." + cfgKey + ".actionbar", ""), ctx));
        int fadeIn = getConfig().getInt("title.fadein", 5);
        int stay = getConfig().getInt("title.stay", 30);
        int fadeOut = getConfig().getInt("title.fadeout", 10);

        if (!title.isEmpty()) p.sendTitle(title, "", fadeIn, stay, fadeOut);
        if (!action.isEmpty()) p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(action));
    }

    private String apply(String s, Map<String, String> ctx) {
        if (s == null) return "";
        String out = s;
        for (Map.Entry<String, String> e : ctx.entrySet()) {
            out = out.replace("%" + e.getKey() + "%", e.getValue());
        }
        return out;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }

    private void lavaProximity(Player p) {
        if (!getConfig().getBoolean("triggers.lava_proximity.enabled", true)) return;
        int r = getConfig().getInt("triggers.lava_proximity.radius", 4);

        boolean near = false;
        Location base = p.getLocation();
        World w = base.getWorld();
        if (w == null) return;

        for (int dx = -r; dx <= r && !near; dx++) {
            for (int dy = -r; dy <= r && !near; dy++) {
                for (int dz = -r; dz <= r && !near; dz++) {
                    Block b = w.getBlockAt(base.getBlockX() + dx, base.getBlockY() + dy, base.getBlockZ() + dz);
                    if (b.getType() == Material.LAVA) near = true;
                }
            }
        }
        if (near && cool(p, "lava_proximity")) send(p, "lava_proximity", Map.of());
    }

    private void lowHealth(Player p) {
        if (!getConfig().getBoolean("triggers.low_health.enabled", true)) return;
        double threshold = getConfig().getDouble("triggers.low_health.health_at_or_below", 6.0);
        if (p.getHealth() > threshold) return;
        if (!cool(p, "low_health")) return;
        send(p, "low_health", Map.of("health", String.valueOf(Math.max(0, (int) p.getHealth()))));
    }

    private void lowHunger(Player p) {
        if (!getConfig().getBoolean("triggers.low_hunger.enabled", true)) return;
        int threshold = getConfig().getInt("triggers.low_hunger.food_at_or_below", 6);
        if (p.getFoodLevel() > threshold) return;
        if (!cool(p, "low_hunger")) return;
        send(p, "low_hunger", Map.of("food", String.valueOf(p.getFoodLevel())));
    }

    private void creeperNearby(Player p) {
        if (!getConfig().getBoolean("triggers.creeper_nearby.enabled", true)) return;
        int r = getConfig().getInt("triggers.creeper_nearby.radius", 12);
        boolean found = !p.getWorld().getNearbyEntities(p.getLocation(), r, r, r,
                e -> e instanceof Creeper && e.isValid()).isEmpty();
        if (found && cool(p, "creeper_nearby")) send(p, "creeper_nearby", Map.of());
    }

    private void drowningRisk(Player p) {
        if (!getConfig().getBoolean("triggers.drowning_risk.enabled", true)) return;
        int ticks = getConfig().getInt("triggers.drowning_risk.air_ticks_at_or_below", 40);
        if (p.getRemainingAir() > ticks) return;
        if (!cool(p, "drowning_risk")) return;
        send(p, "drowning_risk", Map.of());
    }

    private void fallRisk(Player p) {
        if (!getConfig().getBoolean("triggers.fall_risk.enabled", true)) return;
        if (p.isFlying() || p.isGliding()) return;

        int gap = getConfig().getInt("triggers.fall_risk.air_gap_blocks", 12);
        Location l = p.getLocation();
        World w = l.getWorld();
        if (w == null) return;

        int y = l.getBlockY();
        int air = 0;
        for (int yy = y - 1; yy >= w.getMinHeight() && air <= gap; yy--) {
            Material m = w.getBlockAt(l.getBlockX(), yy, l.getBlockZ()).getType();
            if (m.isAir() || m == Material.CAVE_AIR || m == Material.VOID_AIR) air++;
            else break;
        }
        if (air >= gap && cool(p, "fall_risk")) send(p, "fall_risk", Map.of());
    }

    private void worldBorderProximity(Player p) {
        if (!getConfig().getBoolean("triggers.border_proximity.enabled", true)) return;
        WorldBorder b = p.getWorld().getWorldBorder();
        if (b == null) return;

        Location center = b.getCenter();
        double dist = center.distance(p.getLocation());
        double threshold = getConfig().getDouble("triggers.border_proximity.blocks", 16.0);
        if (dist <= threshold && cool(p, "border_proximity")) {
            send(p, "border_proximity", Map.of("blocks", String.valueOf((int) dist)));
        }
    }

    private void fireDamage(Player p) {
        if (!getConfig().getBoolean("triggers.on_fire.enabled", true)) return;
        int fireTicks = p.getFireTicks();
        if (fireTicks <= 0) return;
        if (!cool(p, "on_fire")) return;
        send(p, "on_fire", Map.of());
    }

    private void darkSurfaceAtNight(Player p) {
        if (!getConfig().getBoolean("triggers.dark_night.enabled", true)) return;
        long time = p.getWorld().getTime();
        boolean night = time >= 13000 && time <= 23000;
        if (!night) return;

        int light = p.getLocation().getBlock().getLightLevel();
        if (light > getConfig().getInt("triggers.dark_night.max_light", 4)) return;

        if (!cool(p, "dark_night")) return;
        send(p, "dark_night", Map.of());
    }

    private void biomeWelcome(Player p) {
        if (!getConfig().getBoolean("triggers.biome_welcome.enabled", true)) return;
        String biomeKey = "biome_" + p.getLocation().getBlock().getBiome().name();
        int cdSec = Math.max(getConfig().getInt("triggers.biome_welcome.cooldown_seconds", 600), 60);
        long now = System.currentTimeMillis();
        long last = lastFor(p, biomeKey);
        if (now - last < cdSec * 1000L) return;
        setLast(p, biomeKey, now);

        String biome = p.getLocation().getBlock().getBiome().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        send(p, "biome_welcome", Map.of("biome", biome));
    }

    // New triggers

    private void voidFallRisk(Player p) {
        if (!getConfig().getBoolean("triggers.void_fall.enabled", true)) return;
        int warnY = getConfig().getInt("triggers.void_fall.warn_y", p.getWorld().getMinHeight() + 8);
        if (p.getLocation().getBlockY() > warnY) return;
        if (cool(p, "void_fall")) send(p, "void_fall", Map.of());
    }

    private void suffocationRisk(Player p) {
        if (!getConfig().getBoolean("triggers.suffocation.enabled", true)) return;
        Block head = p.getLocation().getBlock().getRelative(BlockFace.UP);
        if (!head.getType().isSolid()) return;
        if (!cool(p, "suffocation")) return;
        send(p, "suffocation", Map.of());
    }

    private void powderSnowRisk(Player p) {
        if (!getConfig().getBoolean("triggers.powder_snow.enabled", true)) return;
        Block feet = p.getLocation().getBlock();
        if (feet.getType() != Material.POWDER_SNOW) return;
        ItemStack boots = p.getInventory().getBoots();
        boolean leatherBoots = boots != null && boots.getType() == Material.LEATHER_BOOTS;
        if (leatherBoots) return;
        if (!cool(p, "powder_snow")) return;
        send(p, "powder_snow", Map.of());
    }

    private void lowDurabilityMainHand(Player p) {
        if (!getConfig().getBoolean("triggers.low_durability.enabled", true)) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (item == null || item.getType().isAir()) return;

        // Use legacy-style durability access. No Optional in Material here.
        int max = item.getType().getMaxDurability();
        if (max <= 0) return;

        if (!(item.getItemMeta() instanceof Damageable dmg)) return;
        int used = dmg.getDamage();
        int remaining = Math.max(0, max - used);
        int threshold = getConfig().getInt("triggers.low_durability.remaining_at_or_below", 12);

        if (remaining > threshold) return;
        if (!cool(p, "low_durability")) return;
        send(p, "low_durability", Map.of("durability", String.valueOf(remaining)));
    }

    private void inventoryFull(Player p) {
        if (!getConfig().getBoolean("triggers.inventory_full.enabled", true)) return;
        if (p.getInventory().firstEmpty() != -1) return;
        if (!cool(p, "inventory_full")) return;
        send(p, "inventory_full", Map.of());
    }

    private void thunderstormWarning(Player p) {
        if (!getConfig().getBoolean("triggers.thunderstorm.enabled", true)) return;
        World w = p.getWorld();
        if (!(w.hasStorm() && w.isThundering())) return;

        Location l = p.getLocation();
        boolean openSky = w.getHighestBlockYAt(l) <= l.getBlockY();
        if (!openSky) return;

        if (!cool(p, "thunderstorm")) return;
        send(p, "thunderstorm", Map.of());
    }

    private void phantomRisk(Player p) {
        if (!getConfig().getBoolean("triggers.phantom_risk.enabled", true)) return;
        long sinceRest = p.getStatistic(Statistic.TIME_SINCE_REST);
        int needTicks = getConfig().getInt("triggers.phantom_risk.ticks_since_rest", 72000);
        if (sinceRest < needTicks) return;

        long time = p.getWorld().getTime();
        boolean night = time >= 13000 && time <= 23000;
        if (!night) return;

        Location l = p.getLocation();
        boolean openSky = p.getWorld().getHighestBlockYAt(l) <= l.getBlockY();
        if (!openSky) return;

        if (!cool(p, "phantom_risk")) return;
        send(p, "phantom_risk", Map.of());
    }

    private void pvpProximity(Player p) {
        if (!getConfig().getBoolean("triggers.pvp_proximity.enabled", true)) return;
        int r = getConfig().getInt("triggers.pvp_proximity.radius", 24);

        Team myTeam = p.getScoreboard().getEntryTeam(p.getName());
        boolean found = p.getWorld().getNearbyEntities(p.getLocation(), r, r, r, e -> {
            if (!(e instanceof Player q) || !q.isValid() || q.equals(p)) return false;
            if (q.getGameMode() != GameMode.SURVIVAL) return false;
            Team t = q.getScoreboard().getEntryTeam(q.getName());
            if (myTeam != null && t != null && myTeam.equals(t)) return false;
            return true;
        }).size() > 0;

        if (found && cool(p, "pvp_proximity")) send(p, "pvp_proximity", Map.of());
    }

    private void tntPrimedNearby(Player p) {
        if (!getConfig().getBoolean("triggers.tnt_primed.enabled", true)) return;
        int r = getConfig().getInt("triggers.tnt_primed.radius", 16);
        boolean found = !p.getWorld().getNearbyEntities(p.getLocation(), r, r, r, e -> e instanceof TNTPrimed).isEmpty();
        if (found && cool(p, "tnt_primed")) send(p, "tnt_primed", Map.of());
    }

    private void bedNotSetAtNight(Player p) {
        if (!getConfig().getBoolean("triggers.bed_not_set.enabled", true)) return;
        if (p.getBedSpawnLocation() != null) return;
        long time = p.getWorld().getTime();
        boolean night = time >= 13000 && time <= 23000;
        if (!night) return;
        if (!cool(p, "bed_not_set")) return;
        send(p, "bed_not_set", Map.of());
    }

    private void deepDarkness(Player p) {
        if (!getConfig().getBoolean("triggers.deep_darkness.enabled", true)) return;
        if (p.getLocation().getBlockY() > getConfig().getInt("triggers.deep_darkness.y_at_or_below", 0)) return;
        int light = p.getLocation().getBlock().getLightLevel();
        if (light > getConfig().getInt("triggers.deep_darkness.max_light", 2)) return;
        if (!cool(p, "deep_darkness")) return;
        send(p, "deep_darkness", Map.of());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("whisper")) return false;

        if (args.length == 0) {
            sender.sendMessage(color("&7Use /whisper toggle, /whisper reload, /whisper preview <key>"));
            return true;
        }

        if (args[0].equalsIgnoreCase("toggle")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only"); return true; }
            UUID id = p.getUniqueId();
            if (muted.contains(id)) {
                muted.remove(id);
                p.sendMessage(color("&aHints enabled"));
            } else {
                muted.add(id);
                p.sendMessage(color("&eHints disabled"));
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("whisper.admin")) { sender.sendMessage(color("&cNo permission")); return true; }
            reloadConfig();
            sender.sendMessage(color("&aWhisper config reloaded"));
            return true;
        }

        if (args[0].equalsIgnoreCase("preview")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only"); return true; }
            if (args.length < 2) { p.sendMessage(color("&eUsage: /whisper preview <key>")); return true; }
            String key = args[1];
            send(p, key, Map.of("health", "6", "food", "5", "blocks", "10", "biome", "plains", "durability", "5"));
            return true;
        }

        sender.sendMessage(color("&cUnknown subcommand"));
        return true;
    }
}
