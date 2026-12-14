package net.recxmc.rankroulette;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class RankRoulettePlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Map<UUID, Integer> ranks = new HashMap<>();
    private final Set<UUID> rolling = new HashSet<>();
    private File dataFile;
    private YamlConfiguration data;

    @Override public void onEnable() {
        saveDefaultConfig();
        loadRanks();
        PluginCommand cmd = Objects.requireNonNull(getCommand("rankedsmp"));
        cmd.setExecutor(this);
        cmd.setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this, this);
        for (Player p : Bukkit.getOnlinePlayers()) applyPrefix(p);
        getLogger().info("RECXMC Rank Roulette enabled.");
    }

    @Override public void onDisable() { saveRanks(); }

    private int min() { return getConfig().getInt("ranks.minimum", 1); }
    private int max() { return getConfig().getInt("ranks.maximum", 20); }
    private String c(String s) { return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s); }
    private String msg(String key) {
        return c(getConfig().getString("messages.prefix", "&8[&bRECXMC&8] &r")
                + getConfig().getString("messages." + key, ""));
    }

    private void loadRanks() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        dataFile = new File(getDataFolder(), "ranks.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        if (!data.isConfigurationSection("players")) return;
        Set<Integer> used = new HashSet<>();
        for (String raw : Objects.requireNonNull(data.getConfigurationSection("players")).getKeys(false)) {
            try {
                UUID id = UUID.fromString(raw);
                int rank = data.getInt("players." + raw);
                if (rank >= min() && rank <= max() && used.add(rank)) ranks.put(id, rank);
            } catch (IllegalArgumentException ignored) { getLogger().warning("Invalid UUID in ranks.yml: " + raw); }
        }
    }

    private void saveRanks() {
        if (data == null) data = new YamlConfiguration();
        data.set("players", null);
        ranks.forEach((uuid, rank) -> data.set("players." + uuid, rank));
        try { data.save(dataFile); }
        catch (IOException ex) { getLogger().severe("Could not save ranks.yml: " + ex.getMessage()); }
    }

    private String prefix(UUID id) {
        Integer rank = ranks.get(id);
        if (rank == null) return c(getConfig().getString("ranks.unranked-prefix", "&e&l[UNRANKED] &r"));
        return c(getConfig().getString("ranks.prefix-format", "&e&l[#{rank}] &r").replace("{rank}", rank.toString()));
    }

    // Uses Bukkit scoreboard teams so the prefix appears in TAB and above the player.
    private void applyPrefix(Player p) {
        Scoreboard board = Objects.requireNonNull(Bukkit.getScoreboardManager()).getMainScoreboard();
        String teamName = "rx" + p.getUniqueId().toString().replace("-", "").substring(0, 14);
        Team team = board.getTeam(teamName);
        if (team == null) team = board.registerNewTeam(teamName);
        for (String entry : new HashSet<>(team.getEntries())) if (!entry.equals(p.getName())) team.removeEntry(entry);
        if (!team.hasEntry(p.getName())) team.addEntry(p.getName());
        team.setPrefix(prefix(p.getUniqueId()));
        p.setScoreboard(board);
    }

    private void sound(Player p, String name) {
        if (name == null || name.equalsIgnoreCase("NONE")) return;
        try { p.playSound(p.getLocation(), Sound.valueOf(name.toUpperCase(Locale.ROOT)), .6f, 1.1f); }
        catch (IllegalArgumentException ex) { getLogger().warning("Unknown sound: " + name); }
    }

    // Pick distinct rank numbers while keeping ranks belonging to offline players reserved.
    private List<Integer> allocateRanks(List<Player> targets) {
        Set<UUID> targetIds = new HashSet<>();
        targets.forEach(p -> targetIds.add(p.getUniqueId()));
        Set<Integer> reserved = new HashSet<>();
        ranks.forEach((id, rank) -> { if (!targetIds.contains(id)) reserved.add(rank); });
        List<Integer> available = new ArrayList<>();
        for (int i = min(); i <= max(); i++) if (!reserved.contains(i)) available.add(i);
        if (available.size() < targets.size()) return Collections.emptyList();
        Collections.shuffle(available);
        return new ArrayList<>(available.subList(0, targets.size()));
    }

    private void beginRoll(Player p, int result) {
        if (!rolling.add(p.getUniqueId())) return;
        int total = Math.max(20, getConfig().getInt("animation.duration-seconds", 10) * 20);
        int fast = Math.max(1, getConfig().getInt("animation.fast-interval-ticks", 2));
        new BukkitRunnable() {
            int tick = 0, next = 0;
            @Override public void run() {
                if (!p.isOnline()) { rolling.remove(p.getUniqueId()); cancel(); return; }
                if (tick >= total) {
                    ranks.put(p.getUniqueId(), result);
                    saveRanks();
                    applyPrefix(p);
                    p.sendTitle("", c("&e&l#" + result), 0, 50, 10);
                    sound(p, getConfig().getString("animation.finish-sound", "UI_TOAST_CHALLENGE_COMPLETE"));
                    rolling.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                if (tick >= next) {
                    int shown = ThreadLocalRandom.current().nextInt(min(), max() + 1);
                    p.sendTitle("", c("&e&l#" + shown), 0, Math.max(2, fast), 0);
                    sound(p, getConfig().getString("animation.tick-sound", "UI_BUTTON_CLICK"));
                    double progress = (double) tick / total;
                    int interval = progress < .65 ? fast : progress < .85 ? fast * 3 : progress < .95 ? fast * 5 : fast * 8;
                    next = tick + Math.max(1, interval);
                }
                tick++;
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void rerollAll(CommandSender sender) {
        List<Player> targets = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (!rolling.contains(p.getUniqueId())) targets.add(p);
        if (targets.isEmpty()) { sender.sendMessage(c("&8[&bRECXMC&8] &cNo available online players.")); return; }
        // This intentionally releases every target's old rank first, so already-ranked players reroll too.
        List<Integer> results = allocateRanks(targets);
        if (results.isEmpty()) { sender.sendMessage(msg("not-enough-ranks")); return; }
        for (int i = 0; i < targets.size(); i++) beginRoll(targets.get(i), results.get(i));
    }

    private void rerollOne(Player p, CommandSender sender) {
        if (rolling.contains(p.getUniqueId())) { sender.sendMessage(msg("already-rolling")); return; }
        List<Integer> result = allocateRanks(List.of(p));
        if (result.isEmpty()) { sender.sendMessage(msg("not-enough-ranks")); return; }
        beginRoll(p, result.get(0));
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) { sender.sendMessage(msg("usage")); return true; }
        if (args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("recxmc.rankedsmp.admin")) { sender.sendMessage(msg("no-permission")); return true; }
            reloadConfig(); sender.sendMessage(msg("reloaded")); return true;
        }
        if (args[0].equalsIgnoreCase("rank")) {
            Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player ? (Player)sender : null);
            if (target == null) { sender.sendMessage(msg("player-not-found")); return true; }
            Integer r = ranks.get(target.getUniqueId());
            sender.sendMessage(r == null ? c(msg("unranked").replace("{player}", target.getName()))
                    : c("&8[&bRECXMC&8] &f" + target.getName() + " has rank &b&l#" + r));
            return true;
        }
        if (args[0].equalsIgnoreCase("reroll")) {
            if (!sender.hasPermission("recxmc.rankedsmp.admin")) { sender.sendMessage(msg("no-permission")); return true; }
            if (args.length > 1 && args[1].equalsIgnoreCase("all")) { rerollAll(sender); return true; }
            if (args.length > 1) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(msg("player-not-found")); return true; }
                rerollOne(target, sender); return true;
            }
            rerollAll(sender);
            return true;
        }
        sender.sendMessage(msg("usage"));
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("reroll", "rank", "reload");
        if (args.length == 2 && args[0].equalsIgnoreCase("reroll")) {
            List<String> out = new ArrayList<>(List.of("all"));
            Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("rank")) {
            List<String> out = new ArrayList<>();
            Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
            return out;
        }
        return Collections.emptyList();
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(this, () -> applyPrefix(event.getPlayer()));
    }
}
