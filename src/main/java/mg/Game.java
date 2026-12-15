package mg;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

/** Shared life cycle: waiting, countdown, running, reset. */
public abstract class Game {
    static final int Y = 100;
    final Random rnd = new Random();
    final Set<UUID> joined = new LinkedHashSet<>();
    final Set<UUID> alive = new LinkedHashSet<>();
    final Map<UUID, Integer> score = new HashMap<>();
    final Map<UUID, UUID> lastHit = new HashMap<>();
    Main plugin;
    String id, title;
    Material icon;
    Theme theme = Theme.CASTLE;
    int cx, ticks, countdown = -1, startCount;
    boolean running, resetting, forced;

    // hooks
    abstract void arena(Builder b);
    abstract void start();
    void tick() {}
    void move(Player p) {}
    /** return true to allow the hit (no real damage unless damage() is true) */
    boolean hit(Player victim, Player attacker, boolean projectile) { return false; }
    boolean damage() { return false; }
    boolean canBreak(Player p, Block b) { return false; }
    boolean canPlace(Player p, Block b) { return false; }
    void projectile(Projectile pr, Block b) {}
    void mobKilled(Player killer) {}
    void chat(Player p, String msg) {}
    void died(Player victim, Player killer) { eliminate(victim); }
    void fell(Player p) { if (running && alive.contains(p.getUniqueId())) eliminate(p); else p.teleport(spawn()); }
    void timeUp() { win(best()); }
    int maxSeconds() { return 300; }
    boolean lastStanding() { return true; }
    int radius() { return 20; }

    Player killerOf(Player v) { UUID u = lastHit.get(v.getUniqueId()); return u == null ? null : Bukkit.getPlayer(u); }
    Location spawn() { return at(0.5, 2, 0.5); }
    Location at(double x, double y, double z) { return new Location(plugin.world, cx + x, Y + y, z); }
    Location randomSpot(int r) { return at(rnd.nextInt(r * 2 + 1) - r + 0.5, 1.2, rnd.nextInt(r * 2 + 1) - r + 0.5); }

    void build() {
        resetting = true;
        Builder b = plugin.builder;
        int r = radius() + 2;
        b.box(cx - r, Y - 12, -r, cx + r, Y + 14, r, Material.AIR);
        b.scenery(cx, Y, 0, radius(), theme);
        arena(b);
        b.then(() -> resetting = false);
    }

    List<Player> players(Set<UUID> ids) {
        List<Player> out = new ArrayList<>();
        for (UUID u : ids) { Player p = Bukkit.getPlayer(u); if (p != null) out.add(p); }
        return out;
    }
    List<Player> alivePlayers() { return players(alive); }
    void msg(String s) { for (Player p : players(joined)) p.sendMessage("§8[§b" + title + "§8] §f" + s); }
    void title(String a, String b) { for (Player p : players(joined)) p.sendTitle(a, b, 0, 30, 5); }
    void bar(String s) { for (Player p : players(joined)) p.sendActionBar(net.kyori.adventure.text.Component.text(s)); }
    void sound(Sound s, float pitch) { for (Player p : players(joined)) p.playSound(p.getLocation(), s, 1f, pitch); }
    void give(Player p, Material m, int n) { p.getInventory().addItem(new ItemStack(m, n)); }

    void add(Player p) {
        joined.add(p.getUniqueId());
        p.teleport(spawn());
        p.setGameMode(running ? GameMode.SPECTATOR : GameMode.ADVENTURE);
        msg("§a" + p.getName() + " §7(" + joined.size() + ")");
    }

    void remove(Player p) {
        joined.remove(p.getUniqueId());
        alive.remove(p.getUniqueId());
        score.remove(p.getUniqueId());
        if (running) check();
    }

    void second() {
        if (resetting) return;
        if (!running) {
            if (joined.size() >= 2 || (forced && !joined.isEmpty())) {
                if (countdown < 0) countdown = forced ? 3 : 20;
                if (countdown == 0) { begin(); return; }
                if (countdown <= 5 || countdown % 5 == 0) { title("§e" + countdown, "§7" + title); sound(Sound.BLOCK_NOTE_BLOCK_PLING, 1f); }
                countdown--;
            } else {
                countdown = -1;
                bar("§7ننتظر لاعبين " + joined.size() + "/2");
            }
        }
    }

    private void begin() {
        running = true; ticks = 0; countdown = -1; forced = false;
        alive.clear(); alive.addAll(joined); score.clear(); lastHit.clear();
        startCount = alive.size();
        for (Player p : alivePlayers()) {
            p.getInventory().clear();
            p.setHealth(20);
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(randomSpot(6));
        }
        title("§aGO!", "§f" + title);
        start();
    }

    void gameTick() {
        if (!running) return;
        ticks++;
        tick();
        if (running && ticks >= maxSeconds() * 20) timeUp();
    }

    void eliminate(Player p) {
        if (!alive.remove(p.getUniqueId())) return;
        p.getInventory().clear();
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(at(0.5, 12, 0.5));
        msg("§c" + p.getName() + " طلع من اللعبة");
        check();
    }

    void check() {
        if (!running) return;
        if (alive.isEmpty()) win(null);
        else if (alive.size() == 1 && startCount > 1) win(Bukkit.getPlayer(alive.iterator().next()));
    }

    void point(Player p, int n) {
        int v = score.merge(p.getUniqueId(), n, Integer::sum);
        p.sendActionBar(net.kyori.adventure.text.Component.text("§eنقاطك: " + v));
    }

    Player best() {
        Player best = null; int top = -1;
        for (Player p : alivePlayers()) {
            int s = score.getOrDefault(p.getUniqueId(), 0);
            if (s > top) { top = s; best = p; }
        }
        return best;
    }

    void win(Player w) {
        if (!running) return;
        running = false;
        if (w != null) {
            Bukkit.broadcastMessage("§6★ " + w.getName() + " §eفاز بلعبة §b" + title);
            if (startCount > 1) plugin.addWin(w, id);
        }
        List<Player> all = players(joined);
        joined.clear(); alive.clear(); score.clear();
        for (Player p : all) plugin.toLobby(p);
        for (Entity e : plugin.world.getEntities())
            if (!(e instanceof Player) && Math.abs(e.getLocation().getX() - cx) < 80 && !plugin.isNpc(e)) e.remove();
        build();
    }
}
