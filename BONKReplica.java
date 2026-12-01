package dev.bonk.replica;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public final class BONKReplica extends JavaPlugin implements Listener, CommandExecutor {
    private final Set<UUID> queued = new LinkedHashSet<>();
    private final Set<UUID> playing = new HashSet<>();
    private final Map<UUID, Location> saved = new HashMap<>();
    private NamespacedKey itemKey;
    private boolean countdown = false;

    @Override public void onEnable() {
        saveDefaultConfig();
        itemKey = new NamespacedKey(this, "bonk_item");
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("bonk")).setExecutor(this);
        getLogger().info("BONKReplica enabled. Use /bonk build to generate the recreation.");
    }

    @Override public void onDisable() {
        for (UUID id : new HashSet<>(playing)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) leaveGame(p, false);
        }
    }

    private Component c(String s) { return Component.text(s, NamedTextColor.WHITE); }
    private ItemStack item(Material mat, String name, String id, String... lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(LegacyComponentSerializer.legacySection().deserialize(name).decoration(TextDecoration.ITALIC, false));
        if (lore.length > 0) meta.lore(Arrays.stream(lore).map(x -> Component.text(x, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    private Location lobby() {
        World w = Bukkit.getWorld(getConfig().getString("lobby.world", "world"));
        if (w == null) w = Bukkit.getWorlds().get(0);
        return new Location(w, getConfig().getDouble("lobby.x", .5), getConfig().getDouble("lobby.y", 100), getConfig().getDouble("lobby.z", .5));
    }
    private Location arenaCenter() {
        World w = lobby().getWorld();
        return new Location(w, getConfig().getDouble("arena.center-x", 80), getConfig().getDouble("arena.center-y", 90), getConfig().getDouble("arena.center-z", 0));
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            p.teleport(lobby());
            giveLobbyItems(p);
            p.sendMessage(Component.text("✦ BONK! ", NamedTextColor.LIGHT_PURPLE).append(c("Welcome to the arena.")));
            p.sendTitle("§d§lBONK!", "§fChoose a mode to play", 10, 50, 10);
        }, 2L);
    }
    private void giveLobbyItems(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, item(Material.BLAZE_ROD, "§dPlay", "play", "Click to find a match"));
        p.getInventory().setItem(4, item(Material.COMPASS, "§bModes", "modes", "Choose a game"));
        p.getInventory().setItem(8, item(Material.PLAYER_HEAD, "§eProfile", "profile", "Your BONK profile"));
    }

    @EventHandler public void onInteract(PlayerInteractEvent e) {
        ItemStack hand = e.getItem();
        if (hand == null || !hand.hasItemMeta()) return;
        String id = hand.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        if (id == null) return;
        e.setCancelled(true);
        switch (id) {
            case "play", "modes" -> openModes(e.getPlayer());
            case "profile" -> openProfile(e.getPlayer());
            case "practice" -> e.getPlayer().teleport(new Location(lobby().getWorld(), 0, 101, 35));
            case "queue" -> joinQueue(e.getPlayer());
            case "leave" -> leaveGame(e.getPlayer(), true);
        }
    }

    private void openModes(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, Component.text("Select a Game", NamedTextColor.DARK_GRAY));
        // The recordings show a clean, vanilla chest selector: game icons grouped across the top.
        inv.setItem(10, item(Material.PACKED_ICE, "§bIce Knockback", "queue", "§7Knock opponents off the ice", "§eClick to play"));
        inv.setItem(12, item(Material.SLIME_BLOCK, "§aPractice Jumping", "practice", "§7Train your jumps", "§eClick to practice"));
        inv.setItem(14, item(Material.GOLD_INGOT, "§6BONK Practice", "practice", "§7Try the BONK movement course"));
        inv.setItem(16, item(Material.PLAYER_HEAD, "§fPlayer Profile", "profile", "§7View your player information"));
        p.openInventory(inv);
    }
    private void openProfile(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, Component.text("Player Information", NamedTextColor.DARK_GRAY));
        inv.setItem(13, item(Material.PLAYER_HEAD, "§f" + p.getName(), "profile", "§7BONK player"));
        inv.setItem(31, item(Material.PACKED_ICE, "§bGame: Ice Knockback", "modes", "§7Return to game selection"));
        p.openInventory(inv);
    }
    @EventHandler public void onMenu(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.getView().title());
        if (!title.startsWith("BONK")) return;
        e.setCancelled(true);
        ItemStack it = e.getCurrentItem();
        if (it == null || !it.hasItemMeta()) return;
        String id = it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        if (id == null) return;
        p.closeInventory();
        switch (id) {
            case "queue" -> joinQueue(p);
            case "practice" -> p.teleport(new Location(lobby().getWorld(), 0, 101, 35));
            case "profile" -> openProfile(p);
            case "modes" -> openModes(p);
        }
    }

    private void joinQueue(Player p) {
        if (playing.contains(p.getUniqueId())) return;
        if (!queued.add(p.getUniqueId())) { p.sendMessage("§cYou are already queued."); return; }
        p.sendMessage("§dBONK §7» Searching for players...");
        if (queued.size() >= Math.max(2, getConfig().getInt("game.min-players", 2)) && !countdown) startCountdown();
    }
    private void startCountdown() {
        countdown = true;
        new BukkitRunnable() {
            int seconds = getConfig().getInt("game.countdown-seconds", 10);
            public void run() {
                queued.removeIf(id -> Bukkit.getPlayer(id) == null);
                if (queued.size() < 2) { countdown = false; cancel(); return; }
                for (UUID id : queued) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) p.sendActionBar(Component.text("Match starting in " + seconds + "...", NamedTextColor.LIGHT_PURPLE));
                }
                if (seconds-- <= 0) { startMatch(); cancel(); }
            }
        }.runTaskTimer(this, 0L, 20L);
    }
    private void startMatch() {
        List<UUID> entrants = new ArrayList<>(queued); queued.clear(); countdown = false;
        Location center = arenaCenter();
        buildArena(center);
        int i = 0;
        for (UUID id : entrants) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            saved.put(id, p.getLocation().clone()); playing.add(id);
            p.getInventory().clear();
            p.teleport(center.clone().add(i++ == 0 ? -4 : 4, 2, 0));
            p.getInventory().setItem(0, item(Material.GOLD_INGOT, "§6BONK Fist", "fist", "Knock opponents off the platform"));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 999, 0, false, false));
            p.sendTitle("§d§lBONK!", "§fKnock them off!", 5, 35, 10);
        }
        new BukkitRunnable() {
            int time = getConfig().getInt("game.round-seconds", 180);
            public void run() {
                List<Player> alive = playing.stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList();
                if (alive.size() <= 1 || time-- <= 0) {
                    if (alive.size() == 1) alive.get(0).sendTitle("§aVICTORY!", "§fYou won the match!", 5, 50, 10);
                    for (Player p : alive) leaveGame(p, true);
                    cancel(); return;
                }
                for (Player p : alive) p.sendActionBar(Component.text("ICE KNOCKBACK  •  " + time + "s", NamedTextColor.AQUA));
            }
        }.runTaskTimer(this, 20L, 20L);
    }

    private void buildArena(Location c) {
        World w = c.getWorld(); int r = getConfig().getInt("arena.radius", 14);
        for (int x=-r-2;x<=r+2;x++) for (int z=-r-2;z<=r+2;z++) {
            if (x*x+z*z <= r*r) w.getBlockAt(c.getBlockX()+x,c.getBlockY()-1,c.getBlockZ()+z).setType(Material.PACKED_ICE);
        }
        for (int y=0;y<4;y++) for (int a=0;a<360;a+=5) {
            double rad=Math.toRadians(a); int x=c.getBlockX()+(int)Math.round(Math.cos(rad)*(r+2)); int z=c.getBlockZ()+(int)Math.round(Math.sin(rad)*(r+2));
            w.getBlockAt(x,c.getBlockY()+y,z).setType(y==0?Material.BLUE_ICE:Material.AIR);
        }
        for (int x=-r-3;x<=r+3;x++) for (int z=-r-3;z<=r+3;z++) if (x*x+z*z>(r+1)*(r+1)&&x*x+z*z<=(r+3)*(r+3)) w.getBlockAt(c.getBlockX()+x,c.getBlockY()-1,c.getBlockZ()+z).setType(Material.WATER);
    }

    @EventHandler public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !(e.getDamager() instanceof Player attacker)) return;
        if (!playing.contains(attacker.getUniqueId()) || !playing.contains(victim.getUniqueId())) return;
        e.setDamage(0); e.setCancelled(true);
        Vector direction = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).normalize();
        direction.setY(getConfig().getDouble("game.knockback-vertical", .55));
        direction.multiply(getConfig().getDouble("game.knockback-horizontal", 1.45));
        victim.setVelocity(direction);
        victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0,1,0), 12, .35,.35,.35,.08);
        victim.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1, 1.2f);
    }
    @EventHandler public void noFall(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && playing.contains(p.getUniqueId()) && e.getCause()==EntityDamageEvent.DamageCause.FALL) e.setCancelled(true);
    }
    @EventHandler public void onMove(PlayerMoveEvent e) {
        Player p=e.getPlayer();
        if (playing.contains(p.getUniqueId()) && p.getLocation().getY() < arenaCenter().getY()-8) {
            playing.remove(p.getUniqueId());
            p.sendMessage("§cYou were knocked out!");
            p.teleport(lobby()); giveLobbyItems(p);
        }
    }
    private void leaveGame(Player p, boolean returnLobby) {
        queued.remove(p.getUniqueId()); playing.remove(p.getUniqueId());
        p.removePotionEffect(PotionEffectType.SPEED);
        if (returnLobby) { p.teleport(lobby()); giveLobbyItems(p); }
        saved.remove(p.getUniqueId());
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) {
        UUID id=e.getPlayer().getUniqueId(); queued.remove(id); playing.remove(id); saved.remove(id);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length==0 || args[0].equalsIgnoreCase("play")) {
            if (sender instanceof Player p) openModes(p);
            return true;
        }
        if (args[0].equalsIgnoreCase("practice") && sender instanceof Player p) {
            p.teleport(new Location(lobby().getWorld(),0,101,35)); return true;
        }
        if (args[0].equalsIgnoreCase("join") && sender instanceof Player p) { p.teleport(lobby()); giveLobbyItems(p); return true; }
        if (args[0].equalsIgnoreCase("setlobby") && sender instanceof Player p && p.hasPermission("bonk.admin")) {
            Location l=p.getLocation(); getConfig().set("lobby.world",l.getWorld().getName()); getConfig().set("lobby.x",l.getX()); getConfig().set("lobby.y",l.getY()); getConfig().set("lobby.z",l.getZ()); saveConfig(); p.sendMessage("§aLobby saved."); return true;
        }
        if (args[0].equalsIgnoreCase("build") && sender instanceof Player p && p.hasPermission("bonk.admin")) {
            buildLobby(p.getLocation()); buildArena(arenaCenter()); p.sendMessage("§aBONK lobby and ice arena generated around your configured locations."); return true;
        }
        if (args[0].equalsIgnoreCase("reload") && sender.hasPermission("bonk.admin")) { reloadConfig(); sender.sendMessage("§aBONKReplica config reloaded."); return true; }
        sender.sendMessage("§dBONK §7» /bonk play, /bonk practice, /bonk join, /bonk setlobby, /bonk build");
        return true;
    }
    private void buildLobby(Location origin) {
        World w=origin.getWorld(); int ox=origin.getBlockX(), oy=origin.getBlockY()-1, oz=origin.getBlockZ();
        Material[] palette={Material.WHITE_CONCRETE,Material.PINK_CONCRETE,Material.LIGHT_BLUE_CONCRETE,Material.YELLOW_CONCRETE};
        for(int x=-12;x<=12;x++) for(int z=-12;z<=12;z++) {
            Material m=palette[(Math.abs(x/4)+Math.abs(z/4))%palette.length];
            w.getBlockAt(ox+x,oy,oz+z).setType(m);
        }
        for(int y=0;y<8;y++) {
            w.getBlockAt(ox-10,oy+y,oz-10).setType(Material.PINK_CONCRETE);
            w.getBlockAt(ox+10,oy+y,oz-10).setType(Material.LIGHT_BLUE_CONCRETE);
            w.getBlockAt(ox-10,oy+y,oz+10).setType(Material.YELLOW_CONCRETE);
            w.getBlockAt(ox+10,oy+y,oz+10).setType(Material.WHITE_CONCRETE);
        }
        w.setSpawnLocation(ox,oy+2,oz);
    }
}
