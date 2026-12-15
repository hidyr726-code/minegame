package mg;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

public class Main extends JavaPlugin implements Listener {
    World world;
    Builder builder;
    final Map<String, Game> games = new LinkedHashMap<>();
    private final Map<String, UUID> npcs = new HashMap<>();
    private Theme lobbyTheme;
    private NamespacedKey npcKey;

    private static final class Menu implements InventoryHolder {
        Inventory inv;
        public Inventory getInventory() { return inv; }
    }

    @Override
    public void onEnable() {
        npcKey = new NamespacedKey(this, "game");
        world = new WorldCreator("minegame").generator(new ChunkGenerator() {}).createWorld();
        builder = new Builder(world);
        lobbyTheme = theme(getConfig().getString("design.lobby"), Theme.ROYAL);
        Games.register(this);
        getServer().getPluginManager().registerEvents(this, this);
        if (getConfig().getBoolean("setup")) keepNpcChunks();
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            builder.tick();
            games.values().forEach(Game::gameTick);
        }, 1, 1);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            games.values().forEach(Game::second);
            npcUpkeep();
            world.setTime(6000);
            world.setStorm(false);
        }, 20, 20);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) restore(p, true);
        for (UUID u : npcs.values()) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
    }

    void add(String id, String title, Material icon, Theme def, Game g) {
        g.plugin = this; g.id = id; g.title = title; g.icon = icon;
        g.theme = theme(getConfig().getString("design." + id), def);
        g.cx = (games.size() + 1) * 200;
        games.put(id, g);
    }

    private static Theme theme(String name, Theme def) {
        for (Theme t : Theme.values()) if (t.name().equalsIgnoreCase(name)) return t;
        return def;
    }

    // ---------- lobby, NPCs, player state ----------
    Location lobby() { return new Location(world, 0.5, Game.Y + 1.2, 0.5); }

    private Location npcSpot(int i) {
        double a = Math.PI * 2 * i / games.size();
        Location l = new Location(world, Math.round(Math.cos(a) * 22) + 0.5, Game.Y + 1, Math.round(Math.sin(a) * 22) + 0.5);
        l.setDirection(lobby().toVector().subtract(l.toVector()).setY(0));
        return l;
    }

    private void keepNpcChunks() {
        for (int i = 0; i < games.size(); i++) {
            Location l = npcSpot(i);
            world.addPluginChunkTicket(l.getBlockX() >> 4, l.getBlockZ() >> 4, this);
        }
    }

    private void npcUpkeep() {
        if (!getConfig().getBoolean("setup")) return;
        int i = 0;
        for (Game g : games.values()) {
            Location l = npcSpot(i++);
            if (!world.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
            UUID u = npcs.get(g.id);
            Entity e = u == null ? null : Bukkit.getEntity(u);
            if (e == null || !e.isValid()) {
                Villager v = (Villager) world.spawnEntity(l, EntityType.VILLAGER);
                v.setAI(false); v.setInvulnerable(true); v.setSilent(true);
                v.setPersistent(false); v.setRemoveWhenFarAway(false); v.setCollidable(false);
                v.getPersistentDataContainer().set(npcKey, org.bukkit.persistence.PersistentDataType.STRING, g.id);
                v.setCustomNameVisible(true);
                npcs.put(g.id, v.getUniqueId());
                e = v;
            }
            e.setCustomName("§b§l" + g.title + " §7(" + g.joined.size() + ")" + (g.running ? " §c●" : " §a●"));
        }
    }

    boolean isNpc(Entity e) { return e.getPersistentDataContainer().has(npcKey); }

    private Game gameOf(Player p) {
        for (Game g : games.values()) if (g.joined.contains(p.getUniqueId())) return g;
        return null;
    }

    private void save(Player p) {
        String k = "saved." + p.getUniqueId();
        if (getConfig().contains(k)) return;
        getConfig().set(k + ".inv", Arrays.asList(p.getInventory().getContents()));
        getConfig().set(k + ".loc", p.getLocation());
        getConfig().set(k + ".mode", p.getGameMode().name());
        saveConfig();
    }

    /** Give the player back what they had before entering the minigames world. */
    private void restore(Player p, boolean teleport) {
        String k = "saved." + p.getUniqueId();
        if (!getConfig().contains(k)) return;
        Game g = gameOf(p);
        List<?> inv = getConfig().getList(k + ".inv");
        Location l = getConfig().getLocation(k + ".loc");
        GameMode mode = GameMode.valueOf(getConfig().getString(k + ".mode", "SURVIVAL"));
        getConfig().set(k, null);
        saveConfig();
        if (g != null) g.remove(p);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        p.getInventory().clear();
        if (inv != null)
            for (int i = 0; i < inv.size() && i < p.getInventory().getSize(); i++)
                p.getInventory().setItem(i, (ItemStack) inv.get(i));
        p.setGameMode(mode);
        p.setPlayerListName(null);
        if (teleport) p.teleport(l != null && l.getWorld() != null && l.getWorld() != world ? l : Bukkit.getWorlds().get(0).getSpawnLocation());
    }

    void toLobby(Player p) {
        p.getInventory().clear();
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        p.setFireTicks(0);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.teleport(lobby());
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().setItem(4, item(Material.COMPASS, "§a§lالألعاب"));
        p.setPlayerListName(prefix(p) + p.getName());
    }

    private void join(Player p, Game g) {
        if (!getConfig().getBoolean("setup")) { p.sendMessage("§cلازم الأدمن يكتب /mg setup أول"); return; }
        if (g.resetting || !builder.isIdle()) { p.sendMessage("§eاللعبة جاي تنبني، انتظر شوية"); return; }
        Game old = gameOf(p);
        if (old == g) return;
        save(p);
        if (old != null) old.remove(p);
        toLobby(p);
        p.getInventory().clear();
        g.add(p);
    }

    private static ItemStack item(Material m, String name) {
        ItemStack s = new ItemStack(m);
        ItemMeta meta = s.getItemMeta();
        meta.setDisplayName(name);
        s.setItemMeta(meta);
        return s;
    }

    private void openMenu(Player p) {
        Menu menu = new Menu();
        menu.inv = Bukkit.createInventory(menu, 36, "§0MineGame");
        for (Game g : games.values()) menu.inv.addItem(item(g.icon, "§b§l" + g.title + " §7(" + g.joined.size() + ")"));
        p.openInventory(menu.inv);
    }

    // ---------- ranks ----------
    private String rank(Player p) {
        String r = getConfig().getString("ranks." + p.getUniqueId());
        if (r != null) return r;
        int w = getConfig().getInt("wins." + p.getUniqueId() + ".total");
        return w >= 50 ? "LEGEND" : w >= 20 ? "ELITE" : w >= 5 ? "PRO" : "ROOKIE";
    }

    private String prefix(Player p) {
        String r = rank(p);
        String c = switch (r) {
            case "OWNER" -> "§4§l"; case "ADMIN" -> "§c"; case "MVP" -> "§b"; case "VIP" -> "§a";
            case "LEGEND" -> "§6§l"; case "ELITE" -> "§5"; case "PRO" -> "§9"; default -> "§7";
        };
        return c + "[" + r + "] §f";
    }

    void addWin(Player p, String game) {
        String k = "wins." + p.getUniqueId();
        getConfig().set(k + ".name", p.getName());
        getConfig().set(k + ".total", getConfig().getInt(k + ".total") + 1);
        getConfig().set(k + "." + game, getConfig().getInt(k + "." + game) + 1);
        saveConfig();
    }

    // ---------- commands ----------
    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length == 0 ? "help" : a[0].toLowerCase();
        boolean admin = s.hasPermission("minegame.admin");
        if (List.of("setup", "design", "start", "rank").contains(sub) && !admin) { s.sendMessage("§cما عندك صلاحية"); return true; }
        if (sub.equals("setup")) {
            if (!builder.isIdle() || games.values().stream().anyMatch(g -> !g.joined.isEmpty())) { s.sendMessage("§cانتظر لين تخلص الألعاب والبناء"); return true; }
            builder.lobby(Game.Y, lobbyTheme);
            games.values().forEach(Game::build);
            builder.then(() -> {
                getConfig().set("setup", true);
                saveConfig();
                keepNpcChunks();
                Bukkit.broadcastMessage("§a§lMineGame جاهز! اكتب /mg lobby");
            });
            s.sendMessage("§eجاي أبني اللوبي و " + games.size() + " لعبة، ياخذ كم دقيقة...");
        } else if (sub.equals("design")) {
            Theme t = a.length == 3 ? theme(a[2], null) : null;
            if (t == null) { s.sendMessage("§e/mg design <game|lobby|all> <" + String.join("|", themes()) + ">"); return true; }
            String what = a[1].toLowerCase();
            if (!what.equals("all") && !what.equals("lobby") && !games.containsKey(what)) { s.sendMessage("§cماكو لعبة بهذا الاسم"); return true; }
            if (what.equals("all") || what.equals("lobby")) {
                lobbyTheme = t;
                getConfig().set("design.lobby", t.name());
                builder.lobby(Game.Y, t);
            }
            for (Game g : games.values()) {
                if (!what.equals("all") && !what.equals(g.id)) continue;
                if (!g.joined.isEmpty()) { s.sendMessage("§c" + g.title + " بيها لاعبين، ما تغيرت"); continue; }
                g.theme = t;
                getConfig().set("design." + g.id, t.name());
                g.build();
            }
            saveConfig();
            s.sendMessage("§aجاي يتغير التصميم");
        } else if (sub.equals("rank")) {
            Player t = a.length == 3 ? Bukkit.getPlayer(a[1]) : null;
            if (t == null) { s.sendMessage("§e/mg rank <لاعب> <OWNER|ADMIN|MVP|VIP|auto>"); return true; }
            String r = a[2].toUpperCase();
            if (!List.of("OWNER", "ADMIN", "MVP", "VIP", "AUTO").contains(r)) { s.sendMessage("§cرتبة غلط"); return true; }
            getConfig().set("ranks." + t.getUniqueId(), r.equals("AUTO") ? null : r);
            saveConfig();
            if (t.getWorld() == world) t.setPlayerListName(prefix(t) + t.getName());
            s.sendMessage("§aتم");
        } else if (sub.equals("top")) {
            var wins = getConfig().getConfigurationSection("wins");
            if (wins == null) { s.sendMessage("§7ماكو فوزات بعد"); return true; }
            wins.getKeys(false).stream()
                .sorted(Comparator.comparingInt((String k) -> wins.getInt(k + ".total")).reversed()).limit(10)
                .forEach(k -> s.sendMessage("§e" + wins.getString(k + ".name") + " §f- " + wins.getInt(k + ".total")));
        } else if (s instanceof Player p) {
            Game g = a.length > 1 ? games.get(a[1].toLowerCase()) : gameOf(p);
            switch (sub) {
                case "lobby", "leave" -> {
                    if (!getConfig().getBoolean("setup")) { p.sendMessage("§cاكتب /mg setup أول"); break; }
                    Game cur = gameOf(p);
                    save(p);
                    if (cur != null) cur.remove(p);
                    toLobby(p);
                }
                case "exit" -> restore(p, true);
                case "join" -> { if (g != null) join(p, g); else openMenu(p); }
                case "start" -> { if (g != null) g.forced = true; else p.sendMessage("§e/mg start <game>"); }
                case "stats" -> p.sendMessage(prefix(p) + p.getName() + " §eالفوزات: " + getConfig().getInt("wins." + p.getUniqueId() + ".total"));
                default -> p.sendMessage("§b/mg setup, lobby, join <game>, leave, exit, start <game>, design <game|lobby|all> <theme>, rank, stats, top");
            }
        }
        return true;
    }

    private List<String> themes() { return Arrays.stream(Theme.values()).map(t -> t.name().toLowerCase()).toList(); }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.addAll(List.of("setup", "lobby", "join", "leave", "exit", "start", "design", "rank", "stats", "top"));
        else if (a.length == 2 && List.of("join", "start", "design").contains(a[0])) {
            out.addAll(games.keySet());
            if (a[0].equals("design")) out.addAll(List.of("lobby", "all"));
        } else if (a.length == 3 && a[0].equals("design")) out.addAll(themes());
        else return null;
        out.removeIf(x -> !x.startsWith(a[a.length - 1].toLowerCase()));
        return out;
    }

    // ---------- events (only inside the minigames world) ----------
    private Game playing(Player p) {
        Game g = gameOf(p);
        return g != null && g.running && g.alive.contains(p.getUniqueId()) ? g : null;
    }

    private boolean builderMode(Player p) { return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("minegame.admin"); }

    @EventHandler public void onNpc(PlayerInteractEntityEvent e) {
        if (!isNpc(e.getRightClicked())) return;
        e.setCancelled(true);
        String id = e.getRightClicked().getPersistentDataContainer().get(npcKey, org.bukkit.persistence.PersistentDataType.STRING);
        if (e.getHand() == EquipmentSlot.HAND && games.containsKey(id)) join(e.getPlayer(), games.get(id));
    }

    @EventHandler public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld() != world) return;
        if (e.getItem() != null && e.getItem().getType() == Material.COMPASS && gameOf(p) == null) { openMenu(p); e.setCancelled(true); }
        else if (e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.CHEST && playing(p) == null && !builderMode(p)) e.setCancelled(true);
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) {
            e.setCancelled(true);
            if (e.getRawSlot() >= 0 && e.getRawSlot() < games.size()) {
                Player p = (Player) e.getWhoClicked();
                Game g = new ArrayList<>(games.values()).get(e.getRawSlot());
                p.closeInventory();
                join(p, g);
            }
        } else if (e.getWhoClicked() instanceof Player p && p.getWorld() == world && playing(p) == null && !builderMode(p)) e.setCancelled(true);
    }

    @EventHandler public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getWorld() != world || builderMode(e.getPlayer())) return;
        Game g = playing(e.getPlayer());
        if (g == null || !g.canBreak(e.getPlayer(), e.getBlock())) e.setCancelled(true);
        else e.setDropItems(g instanceof Games.SpeedBuild || g instanceof Games.SkyWars || g instanceof Games.LavaRise);
    }

    @EventHandler public void onPlace(BlockPlaceEvent e) {
        if (e.getBlock().getWorld() != world || builderMode(e.getPlayer())) return;
        Game g = playing(e.getPlayer());
        if (g == null || !g.canPlace(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        if (e.getPlayer().getWorld() == world && !(playing(e.getPlayer()) instanceof Games.SkyWars)) e.setCancelled(true);
    }

    @EventHandler public void onFood(FoodLevelChangeEvent e) { if (e.getEntity().getWorld() == world) e.setCancelled(true); }

    @EventHandler public void onDamage(EntityDamageEvent e) {
        if (e.getEntity().getWorld() != world) return;
        if (isNpc(e.getEntity())) { e.setCancelled(true); return; }
        Entity source = e instanceof EntityDamageByEntityEvent by ? by.getDamager() : null;
        boolean projectile = source instanceof Projectile;
        if (source instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) source = shooter;
        if (!(e.getEntity() instanceof Player v)) {
            if (source instanceof Player a && playing(a) == null && !builderMode(a)) e.setCancelled(true);
            return;
        }
        Game g = playing(v);
        if (g == null || (e instanceof EntityDamageByEntityEvent d && d.getDamager() instanceof Snowball)) { e.setCancelled(true); return; }
        Player killer = null;
        if (source instanceof Player a) {
            if (playing(a) != g || !g.hit(v, a, projectile)) { e.setCancelled(true); return; }
            killer = a;
            g.lastHit.put(v.getUniqueId(), a.getUniqueId());
            if (!g.damage()) e.setDamage(0);
        } else if (!g.damage()) { e.setCancelled(true); return; }
        if (g.damage() && e.getFinalDamage() >= v.getHealth()) {
            e.setCancelled(true);
            if (killer == null) killer = g.killerOf(v);
            g.died(v, killer);
        }
    }

    @EventHandler public void onProjectile(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        if (pr.getWorld() != world || !(pr.getShooter() instanceof Player p)) return;
        Game g = playing(p);
        if (g == null) return;
        g.projectile(pr, e.getHitBlock());
        if (pr instanceof Snowball && e.getHitEntity() instanceof Player v && playing(v) == g) g.hit(v, p, true);
        if (e.getHitBlock() != null) pr.remove();
    }

    @EventHandler public void onDeathMob(EntityDeathEvent e) {
        if (e.getEntity().getWorld() != world || e.getEntity() instanceof Player) return;
        e.getDrops().clear();
        Player k = e.getEntity().getKiller();
        if (k != null && playing(k) != null) playing(k).mobKilled(k);
    }

    @EventHandler public void onFallingBlock(EntityChangeBlockEvent e) {
        if (e.getBlock().getWorld() != world || !(e.getEntity() instanceof FallingBlock f)) return;
        e.setCancelled(true);
        f.remove();
        for (Player p : world.getPlayers())
            if (playing(p) instanceof Games.AnvilRain g && p.getLocation().distanceSquared(e.getBlock().getLocation().add(0.5, 0, 0.5)) < 1.7) g.eliminate(p);
    }

    @EventHandler public void onSpawn(CreatureSpawnEvent e) {
        if (e.getEntity().getWorld() == world && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler public void onExplode(EntityExplodeEvent e) { if (e.getEntity().getWorld() == world) e.blockList().clear(); }
    @EventHandler public void onFlow(BlockFromToEvent e) { if (e.getBlock().getWorld() == world) e.setCancelled(true); }

    @EventHandler public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld() != world || builderMode(p)) return;
        Game g = gameOf(p);
        double y = e.getTo().getY();
        if (g == null) { if (y < Game.Y - 20) p.teleport(lobby()); }
        else if (y < Game.Y - 11) g.fell(p);
        else if (playing(p) != null) g.move(p);
    }

    @EventHandler public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld() != world) return;
        String text = e.getMessage();
        e.setFormat(prefix(p).replace("%", "%%") + "%1$s§7: §f%2$s");
        Bukkit.getScheduler().runTask(this, () -> { Game g = playing(p); if (g != null) g.chat(p, text); });
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { restore(e.getPlayer(), true); }

    @EventHandler public void onLogin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (getConfig().contains("saved." + p.getUniqueId())) restore(p, true);
        else if (p.getWorld() == world && getConfig().getBoolean("setup")) p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
    }

    @EventHandler public void onWorld(PlayerChangedWorldEvent e) {
        if (e.getFrom() == world) restore(e.getPlayer(), false);
    }
}
