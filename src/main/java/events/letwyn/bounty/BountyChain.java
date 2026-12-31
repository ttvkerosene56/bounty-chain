package events.letwyn.bounty;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class BountyChain extends JavaPlugin implements Listener {
    private static final long PING_EVERY = 5 * 60 * 20;

    /** Circle of living players. Each one hunts the next. Removing someone relinks it. */
    private final List<UUID> chain = new ArrayList<>();
    private final Set<UUID> out = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Set<UUID> toSpectate = new HashSet<>();
    private final Map<UUID, Long> nextPing = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private boolean running;
    private long ticks;
    private World world;
    private BukkitTask loop;
    private Location oldCenter;
    private double oldSize;

    @Override public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override public void onDisable() { if (running) stop(); }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (args.length != 1) return false;
        if (args[0].equalsIgnoreCase("start")) {
            if (running) s.sendMessage("Already running.");
            else start(s);
        } else if (args[0].equalsIgnoreCase("stop")) {
            if (running) { stop(); Bukkit.broadcast(text("Bounty Chain stopped.", NamedTextColor.RED)); }
            else s.sendMessage("Not running.");
        } else return false;
        return true;
    }

    private void start(CommandSender s) {
        World here = s instanceof Player host ? host.getWorld() : Bukkit.getWorlds().get(0);
        List<Player> players = new ArrayList<>();
        for (Player p : here.getPlayers())
            if (p.getGameMode() == GameMode.SURVIVAL) players.add(p);
        if (players.size() < 3) { s.sendMessage("Need at least 3 players in survival."); return; }
        Collections.shuffle(players);

        chain.clear(); out.clear(); kills.clear(); nextPing.clear();
        running = true;
        ticks = 0;
        world = here;

        WorldBorder border = world.getWorldBorder();
        oldCenter = border.getCenter();
        oldSize = border.getSize();
        Location spawn = world.getSpawnLocation();
        double size = getConfig().getDouble("border-start");
        border.setCenter(spawn);
        border.setSize(size);

        players.forEach(p -> chain.add(p.getUniqueId()));
        double spread = size / 2 - 20;
        for (Player p : players) {
            int x = spawn.getBlockX() + (int) ThreadLocalRandom.current().nextDouble(-spread, spread);
            int z = spawn.getBlockZ() + (int) ThreadLocalRandom.current().nextDouble(-spread, spread);
            world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
                int y = world.getHighestBlockYAt(x, z) + 1;
                p.teleportAsync(new Location(world, x + 0.5, y, z + 0.5));
            });
            p.getInventory().addItem(new ItemStack(Material.COMPASS), new ItemStack(Material.COOKED_BEEF, 16));
            p.showTitle(Title.title(text("BOUNTY CHAIN", NamedTextColor.RED),
                    text("Someone is hunting you...", NamedTextColor.GRAY)));
            tellTarget(p);
        }
        updateCompasses();
        loop = Bukkit.getScheduler().runTaskTimer(this, this::tick, 5, 5);
    }

    private void stop() {
        running = false;
        if (loop != null) loop.cancel();
        world.getWorldBorder().setCenter(oldCenter);
        world.getWorldBorder().setSize(oldSize);
        chain.clear();
        bars.forEach((id, b) -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.hideBossBar(b);
        });
        bars.clear();
    }

    private void tick() {
        ticks += 5;
        long grace = getConfig().getLong("grace-seconds") * 20;
        if (ticks == grace) Bukkit.broadcast(text("PvP is ON. Go hunt.", NamedTextColor.RED));
        if (ticks == getConfig().getLong("shrink-after-seconds") * 20) {
            world.getWorldBorder().setSize(getConfig().getDouble("border-end"),
                    getConfig().getLong("shrink-duration-seconds"));
            Bukkit.broadcast(text("The border is shrinking!", NamedTextColor.GOLD));
        }
        if (ticks % Math.max(5, getConfig().getLong("compass-update-seconds") * 20) == 0) updateCompasses();
        heartbeat();
        for (Map.Entry<UUID, Long> ping : nextPing.entrySet()) {
            if (ticks >= ping.getValue()) {
                announceLocation(ping.getKey());
                ping.setValue(ticks + PING_EVERY);
            }
        }
    }

    private void updateCompasses() {
        for (UUID id : chain) {
            Player p = Bukkit.getPlayer(id), t = Bukkit.getPlayer(target(id));
            if (p != null && t != null && p.getWorld() == t.getWorld()) p.setCompassTarget(t.getLocation());
        }
    }

    private void heartbeat() {
        double range = getConfig().getDouble("heartbeat-range");
        for (UUID id : chain) {
            Player p = Bukkit.getPlayer(id), h = Bukkit.getPlayer(hunter(id));
            if (p == null || h == null || p.getWorld() != h.getWorld()) continue;
            double d = p.getLocation().distance(h.getLocation());
            if (d > range) continue;
            int every = d < range / 4 ? 10 : d < range / 2 ? 20 : 40;
            if (ticks % every == 0)
                p.playSound(p, Sound.ENTITY_WARDEN_HEARTBEAT, (float) (1.0 - d / range * 0.7), 1f);
        }
    }

    private UUID target(UUID id) { return chain.get((chain.indexOf(id) + 1) % chain.size()); }

    private UUID hunter(UUID id) { return chain.get((chain.indexOf(id) - 1 + chain.size()) % chain.size()); }

    private void tellTarget(Player p) {
        String name = Bukkit.getOfflinePlayer(target(p.getUniqueId())).getName();
        p.sendMessage(text("Your target: " + name, NamedTextColor.YELLOW));
        BossBar bar = bars.computeIfAbsent(p.getUniqueId(), id ->
                BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS));
        bar.name(text("Target: " + name, NamedTextColor.YELLOW));
        p.showBossBar(bar);
    }

    private void eliminate(UUID id, UUID killer) {
        if (!running || !chain.contains(id)) return;
        UUID hunterId = hunter(id);
        chain.remove(id);
        out.add(id);
        BossBar bar = bars.remove(id);
        Player gone = Bukkit.getPlayer(id);
        if (bar != null && gone != null) gone.hideBossBar(bar);
        Bukkit.broadcast(text(Bukkit.getOfflinePlayer(id).getName() + " is out. "
                + chain.size() + " left.", NamedTextColor.GRAY));

        nextPing.remove(id);
        Player k = killer != null && chain.contains(killer) ? Bukkit.getPlayer(killer) : null;
        if (k != null) {
            if (kills.getOrDefault(id, 0) >= 5) {
                give(k, 12, 10, 24);
                Bukkit.broadcast(text(k.getName() + " claimed the bounty!", NamedTextColor.GOLD));
            }
            if (hunterId.equals(killer)) give(k, 2, 1, 4);
            streak(k);
        }
        if (chain.size() <= 1) { win(); return; }

        Player h = Bukkit.getPlayer(hunterId);
        if (h != null) tellTarget(h);
        updateCompasses();
    }

    private void give(Player p, int gaps, int diamonds, int charges) {
        p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, gaps),
                        new ItemStack(Material.DIAMOND, diamonds),
                        new ItemStack(Material.WIND_CHARGE, charges))
                .values().forEach(i -> p.getWorld().dropItem(p.getLocation(), i));
    }

    private void streak(Player p) {
        int n = kills.merge(p.getUniqueId(), 1, Integer::sum);
        if (n == 3) {
            Bukkit.broadcast(text(p.getName() + " is on a 3 kill streak!", NamedTextColor.YELLOW));
        } else if (n == 5) {
            Bukkit.broadcast(text("BOUNTY on " + p.getName()
                    + ": 12 gaps, 10 diamonds, 24 wind charges!", NamedTextColor.RED));
        } else if (n == 10) {
            Bukkit.broadcast(text(p.getName() + " has 10 kills! Their location is now public.",
                    NamedTextColor.DARK_RED));
            announceLocation(p.getUniqueId());
            nextPing.put(p.getUniqueId(), ticks + PING_EVERY);
        }
    }

    private void announceLocation(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        Location l = p.getLocation();
        Bukkit.broadcast(text(p.getName() + " is at X " + l.getBlockX() + ", Y " + l.getBlockY()
                + ", Z " + l.getBlockZ(), NamedTextColor.RED));
    }

    private void win() {
        if (!chain.isEmpty()) {
            UUID w = chain.get(0);
            Bukkit.broadcast(text(Bukkit.getOfflinePlayer(w).getName() + " WINS with "
                    + kills.getOrDefault(w, 0) + " kills!", NamedTextColor.GOLD));
        }
        stop();
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!running || !(e.getEntity() instanceof Player victim)) return;
        Entity source = e.getDamageSource().getCausingEntity();
        if (source instanceof Tameable pet && pet.getOwner() != null) source = Bukkit.getPlayer(pet.getOwner().getUniqueId());
        if (!(source instanceof Player attacker) || attacker == victim) return;
        if (ticks < getConfig().getLong("grace-seconds") * 20) {
            e.setCancelled(true);
            return;
        }
    }

    @EventHandler public void onDeath(PlayerDeathEvent e) {
        if (!running || !chain.contains(e.getPlayer().getUniqueId())) return;
        e.getDrops().removeIf(i -> i.getType() == Material.COMPASS);
        Player k = e.getPlayer().getKiller();
        UUID id = e.getPlayer().getUniqueId();
        if ((k == null || k == e.getPlayer()) && kills.getOrDefault(id, 0) >= 5) {
            // no killer: the bounty drops on the floor
            e.getDrops().add(new ItemStack(Material.GOLDEN_APPLE, 12));
            e.getDrops().add(new ItemStack(Material.DIAMOND, 10));
            e.getDrops().add(new ItemStack(Material.WIND_CHARGE, 24));
            Bukkit.broadcast(text("The bounty on " + e.getPlayer().getName() + " dropped where they died!",
                    NamedTextColor.GOLD));
        }
        toSpectate.add(id);
        Player dead = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (dead.isOnline() && dead.isDead()) dead.spigot().respawn();
        }, 2);
        eliminate(id, k == null ? null : k.getUniqueId());
    }

    @EventHandler public void onRespawn(PlayerPostRespawnEvent e) {
        if (toSpectate.remove(e.getPlayer().getUniqueId())) {
            e.getPlayer().setGameMode(GameMode.SPECTATOR);
            e.getPlayer().teleportAsync(world.getSpawnLocation());
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) {
        // logging off counts as death: items (and any bounty) drop
        if (running && chain.contains(e.getPlayer().getUniqueId())) e.getPlayer().setHealth(0);
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (toSpectate.contains(p.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isDead()) p.spigot().respawn();
                else if (toSpectate.remove(p.getUniqueId())) p.setGameMode(GameMode.SPECTATOR);
            }, 2);
        } else if (running && p.getWorld() == world && !chain.contains(p.getUniqueId())) {
            p.setGameMode(GameMode.SPECTATOR);
        }
    }

    @EventHandler public void onWorldChange(PlayerChangedWorldEvent e) {
        // late joiners from the lobby only watch
        Player p = e.getPlayer();
        if (running && p.getWorld() == world && !chain.contains(p.getUniqueId())) p.setGameMode(GameMode.SPECTATOR);
    }

    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        if (running && e.getItemDrop().getItemStack().getType() == Material.COMPASS) e.setCancelled(true);
    }

    @EventHandler public void onPortal(PlayerPortalEvent e) {
        if (running) e.setCancelled(true);
    }

    private static Component text(String s, NamedTextColor c) { return Component.text(s, c); }
}
