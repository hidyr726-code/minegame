package mg;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import static org.bukkit.Material.*;

public final class Games {
    static final Material[] COLORS = {RED_CONCRETE, ORANGE_CONCRETE, YELLOW_CONCRETE, LIME_CONCRETE,
            LIGHT_BLUE_CONCRETE, BLUE_CONCRETE, PURPLE_CONCRETE, PINK_CONCRETE, WHITE_CONCRETE, BLACK_CONCRETE};

    static void floor(Game g, Builder b, int r, Material m) { b.disc(g.cx, Game.Y, 0, r, m); }
    static Material under(Player p) { return p.getLocation().subtract(0, 0.2, 0).getBlock().getType(); }
    static void set(Game g, int x, int y, int z, Material m) { g.plugin.world.getBlockAt(g.cx + x, Game.Y + y, z).setType(m, false); }

    static class BlockParty extends Game {
        Material target; int phase, left, round;
        void arena(Builder b) {
            for (int x = -16; x < 16; x++)
                for (int z = -16; z < 16; z++)
                    b.set(cx + x, Y, z, COLORS[Math.floorMod((x >> 2) * 3 + (z >> 2), COLORS.length)]);
        }
        void start() { round = 0; phase = 2; left = 60; }
        void tick() {
            if (--left > 0) {
                if (phase == 0) bar("§l" + target.name().replace("_CONCRETE", "") + " §f- " + String.format("%.1f", left / 20.0));
                return;
            }
            if (phase == 0) {          // drop every other color
                for (int x = -16; x < 16; x++)
                    for (int z = -16; z < 16; z++)
                        if (plugin.world.getBlockAt(cx + x, Y, z).getType() != target) set(this, x, 0, z, AIR);
                sound(Sound.ENTITY_GENERIC_EXPLODE, 1.5f);
                phase = 1; left = 70;
            } else if (phase == 1) {   // new random floor
                Material[] grid = new Material[64];
                for (int i = 0; i < 64; i++) grid[i] = COLORS[rnd.nextInt(COLORS.length)];
                for (int x = 0; x < 32; x++)
                    for (int z = 0; z < 32; z++) set(this, x - 16, 0, z - 16, grid[x / 4 * 8 + z / 4]);
                for (Player p : alivePlayers()) p.getInventory().clear();
                phase = 2; left = 40;
            } else {                   // pick the color
                round++;
                Block b = plugin.world.getBlockAt(cx - 16 + rnd.nextInt(32), Y, -16 + rnd.nextInt(32));
                target = b.getType() == AIR ? RED_CONCRETE : b.getType();
                for (Player p : alivePlayers()) {
                    for (int i = 0; i < 9; i++) p.getInventory().setItem(i, new ItemStack(target));
                    if (round % 4 == 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
                }
                title("§e§lROUND " + round, "§f" + target.name().replace("_CONCRETE", ""));
                sound(Sound.BLOCK_NOTE_BLOCK_BELL, 1.2f);
                phase = 0; left = Math.max(25, 110 - round * 7);
            }
        }
        int maxSeconds() { return 600; }
    }

    static class TntTag extends Game {
        UUID it; int fuse;
        void arena(Builder b) {
            floor(this, b, 20, theme.floor);
            b.ring(cx, Y + 1, 0, 21, theme.glass); b.ring(cx, Y + 2, 0, 21, theme.glass);
            for (int i = -8; i <= 8; i += 8) b.box(cx + i, Y + 1, -3, cx + i, Y + 2, 3, theme.accent);
        }
        void start() { pick(); }
        void pick() {
            List<Player> l = alivePlayers();
            if (l.isEmpty()) return;
            tag(l.get(rnd.nextInt(l.size())));
            fuse = 30 * 20;
        }
        void tag(Player p) {
            for (Player o : alivePlayers()) { o.getInventory().setHelmet(null); o.removePotionEffect(PotionEffectType.SPEED); }
            it = p.getUniqueId();
            p.getInventory().setHelmet(new ItemStack(TNT));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 40, 1));
            msg("§c" + p.getName() + " عنده القنبلة!");
        }
        void tick() {
            if (--fuse % 20 == 0) bar("§c💣 " + fuse / 20);
            Player p = Bukkit.getPlayer(it);
            if (fuse <= 0 || p == null || !alive.contains(it)) {
                if (p != null && alive.contains(it)) { sound(Sound.ENTITY_GENERIC_EXPLODE, 1f); eliminate(p); }
                if (running) pick();
            }
        }
        boolean hit(Player v, Player a, boolean pr) { if (a.getUniqueId().equals(it)) tag(v); return true; }
        int maxSeconds() { return 600; }
    }

    static class Spleef extends Game {
        void arena(Builder b) { floor(this, b, 18, SNOW_BLOCK); }
        void start() {
            for (Player p : alivePlayers()) {
                ItemStack s = new ItemStack(DIAMOND_SHOVEL);
                s.addUnsafeEnchantment(Enchantment.EFFICIENCY, 5);
                p.getInventory().addItem(s);
            }
        }
        boolean canBreak(Player p, Block b) { return b.getType() == SNOW_BLOCK; }
    }

    static class TntRun extends Game {
        final Map<Block, Integer> falling = new HashMap<>();
        void arena(Builder b) {
            b.disc(cx, Y, 0, 18, theme.floor);
            b.disc(cx, Y - 4, 0, 18, theme.accent);
            b.disc(cx, Y - 8, 0, 18, theme.roof);
        }
        void start() { falling.clear(); }
        void tick() {
            if (ticks > 60)
                for (Player p : alivePlayers())
                    for (double dx : new double[]{-0.3, 0.3})
                        for (double dz : new double[]{-0.3, 0.3}) {
                            Block b = p.getLocation().add(dx, -0.2, dz).getBlock();
                            if (b.getType() != AIR) falling.putIfAbsent(b, ticks + 8);
                        }
            falling.entrySet().removeIf(e -> {
                if (e.getValue() > ticks) return false;
                e.getKey().setType(AIR, false);
                return true;
            });
        }
    }

    static class BowSpleef extends Game {
        void arena(Builder b) { floor(this, b, 18, TNT); }
        void start() {
            for (Player p : alivePlayers()) {
                ItemStack bow = new ItemStack(BOW);
                bow.addUnsafeEnchantment(Enchantment.INFINITY, 1);
                p.getInventory().addItem(bow);
                give(p, ARROW, 1);
            }
        }
        void projectile(Projectile pr, Block b) { if (b != null && b.getType() == TNT) b.setType(AIR, false); }
    }

    static class SpeedBuild extends Game {
        final Map<UUID, int[]> plot = new LinkedHashMap<>();
        Material[] model = new Material[27];
        int phase, left, round;
        void arena(Builder b) { floor(this, b, 22, theme.floor); }
        int radius() { return 22; }
        void start() {
            plot.clear(); round = 0;
            int i = 0;
            for (Player p : alivePlayers()) {
                plot.put(p.getUniqueId(), new int[]{-15 + (i % 5) * 7, -12 + (i / 5) * 7});
                i++;
            }
            next();
        }
        void paint(int[] o, boolean show) {
            for (int i = 0; i < 27; i++)
                set(this, o[0] + i % 3, 1 + i / 9, o[1] + i / 3 % 3, show ? model[i] : AIR);
        }
        void next() {
            round++; phase = 0; left = 20 * 8;
            Material[] pal = {COLORS[rnd.nextInt(10)], COLORS[rnd.nextInt(10)], COLORS[rnd.nextInt(10)]};
            for (int i = 0; i < 27; i++)   // only stack on a filled block so it can be rebuilt
                model[i] = (i < 9 || model[i - 9] != AIR) && rnd.nextInt(3) > 0 ? pal[rnd.nextInt(3)] : AIR;
            for (Player p : alivePlayers()) {
                int[] o = plot.get(p.getUniqueId());
                p.getInventory().clear();
                set(this, o[0] + 1, 0, o[1] - 2, theme.light);
                p.teleport(at(o[0] + 1.5, 1.2, o[1] - 1.5));
                paint(o, true);
            }
            msg("§eجولة " + round + ": احفظ الشكل!");
        }
        void tick() {
            if (--left % 20 == 0) bar("§e" + left / 20);
            if (left > 0) return;
            if (phase == 0) {
                for (Player p : alivePlayers()) {
                    paint(plot.get(p.getUniqueId()), false);
                    Map<Material, Integer> need = new HashMap<>();
                    for (Material m : model) if (m != AIR) need.merge(m, 1, Integer::sum);
                    need.forEach((m, n) -> give(p, m, n));
                }
                msg("§aابني هسه!");
                phase = 1; left = 20 * 30;
                return;
            }
            Player worst = null; int low = 28;
            for (Player p : alivePlayers()) {
                int[] o = plot.get(p.getUniqueId());
                int ok = 0;
                for (int i = 0; i < 27; i++)
                    if (plugin.world.getBlockAt(cx + o[0] + i % 3, Y + 1 + i / 9, o[1] + i / 3 % 3).getType() == model[i]) ok++;
                p.sendMessage("§eدقة البناء: " + ok * 100 / 27 + "%");
                point(p, ok);
                if (ok < low) { low = ok; worst = p; }
                paint(o, false);
            }
            if (worst != null && startCount > 1) eliminate(worst);
            if (!running) return;
            if (round >= 8) timeUp(); else next();
        }
        boolean inPlot(Player p, Block b) {
            int[] o = plot.get(p.getUniqueId());
            if (phase != 1 || o == null) return false;
            int x = b.getX() - cx - o[0], y = b.getY() - Y - 1, z = b.getZ() - o[1];
            return x >= 0 && x < 3 && y >= 0 && y < 3 && z >= 0 && z < 3;
        }
        boolean canPlace(Player p, Block b) { return inPlot(p, b); }
        boolean canBreak(Player p, Block b) { return inPlot(p, b); }
        int maxSeconds() { return 600; }
    }

    static class Sumo extends Game {
        final int size; final boolean stick;
        Sumo(int size, boolean stick) { this.size = size; this.stick = stick; }
        void arena(Builder b) { floor(this, b, size, theme.floor); b.ring(cx, Y, 0, size, theme.accent); }
        void start() {
            if (!stick) return;
            for (Player p : alivePlayers()) {
                ItemStack s = new ItemStack(STICK);
                s.addUnsafeEnchantment(Enchantment.KNOCKBACK, 2);
                p.getInventory().addItem(s);
            }
        }
        Location randomSpot(int r) { return super.randomSpot(size / 2); }
        boolean hit(Player v, Player a, boolean pr) { return ticks > 60; }
    }

    /** Shared arena for the kill games. */
    abstract static class Combat extends Game {
        abstract void kit(Player p);
        void arena(Builder b) {
            floor(this, b, 20, theme.floor);
            b.ring(cx, Y + 1, 0, 21, theme.glass); b.ring(cx, Y + 2, 0, 21, theme.glass);
            for (int i = 0; i < 4; i++) {
                int x = cx + (i < 2 ? -9 : 9), z = i % 2 == 0 ? -9 : 9;
                b.box(x - 1, Y + 1, z - 1, x + 1, Y + 3, z + 1, theme.wall);
                b.set(x, Y + 4, z, theme.light);
            }
        }
        Location randomSpot(int r) { return super.randomSpot(14); }
        void start() { for (Player p : alivePlayers()) kit(p); }
        boolean damage() { return true; }
        boolean hit(Player v, Player a, boolean pr) { return ticks > 60; }
        boolean lastStanding() { return false; }
        void died(Player v, Player k) {
            v.setHealth(20);
            v.teleport(randomSpot(14));
            v.getInventory().clear();
            kit(v);
            if (k != null && k != v) { point(k, 1); killed(k); }
        }
        void killed(Player k) {}
        void fell(Player p) {
            if (running && alive.contains(p.getUniqueId())) died(p, killerOf(p));
            else p.teleport(spawn());
        }
        int maxSeconds() { return 180; }
    }

    static class Ffa extends Combat {
        void kit(Player p) {
            p.getInventory().addItem(new ItemStack(IRON_SWORD), new ItemStack(BOW), new ItemStack(ARROW, 12), new ItemStack(GOLDEN_APPLE, 2));
            p.getInventory().setChestplate(new ItemStack(IRON_CHESTPLATE));
        }
    }

    static class Oitc extends Combat {
        void kit(Player p) { p.getInventory().addItem(new ItemStack(BOW), new ItemStack(STONE_SWORD), new ItemStack(ARROW)); }
        boolean hit(Player v, Player a, boolean pr) {
            if (ticks <= 60) return false;
            if (pr) { died(v, a); return false; }
            return true;
        }
        void killed(Player k) {
            give(k, ARROW, 1);
            if (running && score.getOrDefault(k.getUniqueId(), 0) >= 10) win(k);
        }
    }

    static class GunGame extends Combat {
        static final Material[] TIERS = {NETHERITE_SWORD, DIAMOND_SWORD, IRON_AXE, IRON_SWORD, STONE_SWORD, WOODEN_SWORD, STICK};
        void kit(Player p) {
            int s = Math.min(score.getOrDefault(p.getUniqueId(), 0), TIERS.length - 1);
            p.getInventory().addItem(new ItemStack(TIERS[s]));
        }
        void killed(Player k) {
            if (score.getOrDefault(k.getUniqueId(), 0) >= TIERS.length) { win(k); return; }
            k.getInventory().clear(); kit(k);
        }
    }

    static class SnowFight extends Combat {
        final Map<UUID, Integer> hits = new HashMap<>();
        void kit(Player p) { give(p, SNOWBALL, 16); }
        void fell(Player p) { if (running && alive.contains(p.getUniqueId())) eliminate(p); else p.teleport(spawn()); }
        boolean damage() { return false; }
        void start() { hits.clear(); super.start(); }
        void tick() { if (ticks % 30 == 0) for (Player p : alivePlayers()) give(p, SNOWBALL, 2); }
        boolean hit(Player v, Player a, boolean pr) {
            if (!pr || ticks <= 60 || !alive.contains(v.getUniqueId())) return false;
            int h = hits.merge(v.getUniqueId(), 1, Integer::sum);
            v.sendMessage("§cإصابة " + h + "/3");
            if (h >= 3) eliminate(v);
            return false;
        }
    }

    static class SkyWars extends Game {
        static final int[][] ISLES = {{18, 0}, {-18, 0}, {0, 18}, {0, -18}, {13, 13}, {-13, -13}, {13, -13}, {-13, 13}};
        int next;
        int radius() { return 24; }
        void arena(Builder b) {
            for (int[] i : ISLES) {
                b.disc(cx + i[0], Y, i[1], 3, theme.floor);
                b.disc(cx + i[0], Y - 1, i[1], 2, theme.wall);
                b.set(cx + i[0], Y + 1, i[1], CHEST);
            }
            b.disc(cx, Y, 0, 5, theme.accent);
            b.set(cx, Y + 1, 0, CHEST);
        }
        Location randomSpot(int r) { int[] i = ISLES[next++ % ISLES.length]; return at(i[0] + 1.5, 1.2, i[1] + 0.5); }
        void start() {
            List<int[]> spots = new ArrayList<>(Arrays.asList(ISLES));
            spots.add(new int[]{0, 0});
            for (int[] i : spots) {
                if (!(plugin.world.getBlockAt(cx + i[0], Y + 1, i[1]).getState() instanceof Chest c)) continue;
                Material[] loot = {IRON_SWORD, BOW, IRON_CHESTPLATE, IRON_HELMET, IRON_PICKAXE, GOLDEN_APPLE, ENDER_PEARL};
                c.getBlockInventory().clear();
                c.getBlockInventory().addItem(new ItemStack(OAK_PLANKS, 48), new ItemStack(ARROW, 8), new ItemStack(COOKED_BEEF, 8));
                for (int n = 0; n < 3; n++) c.getBlockInventory().addItem(new ItemStack(loot[rnd.nextInt(loot.length)]));
            }
        }
        boolean damage() { return true; }
        boolean hit(Player v, Player a, boolean pr) { return ticks > 100; }
        boolean canBreak(Player p, Block b) { return inside(b); }
        boolean canPlace(Player p, Block b) { return inside(b); }
        boolean inside(Block b) { return Math.abs(b.getX() - cx) <= 24 && Math.abs(b.getZ()) <= 24 && b.getY() >= Y - 2 && b.getY() < Y + 12; }
    }

    static class Koth extends Combat {
        void arena(Builder b) { floor(this, b, 20, theme.floor); b.disc(cx, Y, 0, 4, GOLD_BLOCK); b.ring(cx, Y, 0, 5, theme.light); }
        void kit(Player p) {
            ItemStack s = new ItemStack(STICK);
            s.addUnsafeEnchantment(Enchantment.KNOCKBACK, 1);
            p.getInventory().addItem(s, new ItemStack(STONE_SWORD));
        }
        void killed(Player k) {}
        void died(Player v, Player k) { v.setHealth(20); v.teleport(randomSpot(14)); }
        void fell(Player p) { p.teleport(running ? randomSpot(14) : spawn()); }
        void tick() {
            if (ticks % 20 != 0) return;
            for (Player p : alivePlayers())
                if (under(p) == GOLD_BLOCK) {
                    point(p, 1);
                    if (score.get(p.getUniqueId()) >= 30) { win(p); return; }
                }
        }
    }

    static class Parkour extends Game {
        void arena(Builder b) {
            b.disc(cx, Y, 0, 4, theme.floor);
            for (int i = 0; i < 40; i++) {
                double a = i * 0.42;
                int x = cx + (int) Math.round(Math.cos(a) * 8), z = (int) Math.round(Math.sin(a) * 8);
                b.set(x, Y + (i + 1) / 4, z, i == 39 ? GOLD_BLOCK : i % 8 == 7 ? theme.light : theme.accent);
            }
        }
        Location randomSpot(int r) { return spawn(); }
        void start() { msg("§eأول واحد يوصل الذهب يفوز"); }
        void move(Player p) { if (under(p) == GOLD_BLOCK) win(p); }
        void fell(Player p) { p.teleport(spawn()); }
        boolean lastStanding() { return false; }
    }

    static class RedLight extends Game {
        boolean green; int left;
        int radius() { return 24; }
        void arena(Builder b) {
            b.box(cx - 8, Y, -22, cx + 8, Y, 22, theme.floor);
            b.box(cx - 8, Y, 19, cx + 8, Y, 19, GOLD_BLOCK);
            b.box(cx - 8, Y, -19, cx + 8, Y, -19, theme.accent);
        }
        Location spawn() { return at(0.5, 2, -20.5); }
        Location randomSpot(int r) { return at(rnd.nextInt(13) - 6, 1.2, -20.5); }
        void start() { green = false; left = 60; }
        void tick() {
            if (--left > 0) return;
            green = !green;
            left = green ? 40 + rnd.nextInt(60) : 40 + rnd.nextInt(30);
            title(green ? "§a§lأخضر" : "§c§lأحمر", "");
            sound(Sound.BLOCK_NOTE_BLOCK_PLING, green ? 2f : 0.5f);
        }
        void move(Player p) { if (p.getLocation().getZ() >= 19) win(p); }
        final Map<UUID, Location> last = new HashMap<>();
        void gameTick() {
            super.gameTick();
            if (!running) return;
            for (Player p : alivePlayers()) {
                Location n = p.getLocation(), o = last.put(p.getUniqueId(), n);
                // 10 ticks of grace after the light turns red
                if (green || ticks < 80 || o == null || left > 30) continue;
                if (Math.hypot(o.getX() - n.getX(), o.getZ() - n.getZ()) > 0.08) {
                    p.teleport(randomSpot(0));
                    last.remove(p.getUniqueId());
                    p.sendMessage("§cتحركت! ارجع للبداية");
                }
            }
        }
        boolean lastStanding() { return false; }
    }

    static class LavaRise extends Game {
        int level;
        void arena(Builder b) {
            for (int i = 0; i <= 9; i++) b.disc(cx, Y + i, 0, 18 - i * 2 + 1, i % 2 == 0 ? theme.floor : theme.wall);
        }
        Location spawn() { return at(0.5, 12, 0.5); }
        Location randomSpot(int r) { return at(rnd.nextInt(9) - 4, 11, rnd.nextInt(9) - 4); }
        void start() {
            level = -1;
            for (Player p : alivePlayers()) { give(p, COBBLESTONE, 32); give(p, STONE_PICKAXE, 1); }
        }
        void tick() {
            if (ticks % 100 == 0 && level < 13) {
                level++;
                for (int x = -20; x <= 20; x++)
                    for (int z = -20; z <= 20; z++)
                        if (x * x + z * z <= 400 && plugin.world.getBlockAt(cx + x, Y + level, z).getType() == AIR) set(this, x, level, z, LAVA);
            }
            for (Player p : alivePlayers()) if (p.getLocation().getBlock().getType() == LAVA) eliminate(p);
        }
        boolean canPlace(Player p, Block b) { return b.getY() < Y + 16 && Math.abs(b.getX() - cx) <= 20 && Math.abs(b.getZ()) <= 20; }
        boolean canBreak(Player p, Block b) { return canPlace(p, b); }
        boolean hit(Player v, Player a, boolean pr) { return ticks > 100; }
    }

    static class AnvilRain extends Game {
        void arena(Builder b) { floor(this, b, 14, theme.floor); b.ring(cx, Y + 1, 0, 15, theme.glass); }
        void start() {}
        void tick() {
            if (ticks % Math.max(3, 15 - ticks / 200) != 0) return;
            for (int i = 0; i < 4; i++)
                plugin.world.spawnFallingBlock(at(rnd.nextInt(27) - 13 + 0.5, 13, rnd.nextInt(27) - 13 + 0.5), ANVIL.createBlockData());
            for (Player p : alivePlayers())
                if (rnd.nextInt(3) == 0) plugin.world.spawnFallingBlock(p.getLocation().add(0, 11, 0), ANVIL.createBlockData());
        }
    }

    static class Paint extends Game {
        final Map<UUID, Material> color = new HashMap<>();
        void arena(Builder b) { floor(this, b, 18, WHITE_WOOL); }
        void start() {
            color.clear();
            Material[] wool = {RED_WOOL, BLUE_WOOL, LIME_WOOL, YELLOW_WOOL, PURPLE_WOOL, ORANGE_WOOL, PINK_WOOL, CYAN_WOOL};
            int i = 0;
            for (Player p : alivePlayers()) {
                color.put(p.getUniqueId(), wool[i % wool.length]);
                p.getInventory().setHelmet(new ItemStack(wool[i++ % wool.length]));
            }
        }
        void move(Player p) {
            Block b = p.getLocation().subtract(0, 0.2, 0).getBlock();
            Material m = color.get(p.getUniqueId());
            if (m != null && b.getType().name().endsWith("_WOOL")) b.setType(m, false);
        }
        void timeUp() {
            for (Player p : alivePlayers()) {
                int n = 0;
                for (int x = -18; x <= 18; x++)
                    for (int z = -18; z <= 18; z++)
                        if (plugin.world.getBlockAt(cx + x, Y, z).getType() == color.get(p.getUniqueId())) n++;
                score.put(p.getUniqueId(), n);
                msg(p.getName() + ": " + n);
            }
            win(best());
        }
        boolean lastStanding() { return false; }
        void fell(Player p) { p.teleport(running ? randomSpot(8) : spawn()); }
        int maxSeconds() { return 60; }
    }

    static class OreRush extends Game {
        static final Material[] ORES = {COAL_ORE, IRON_ORE, GOLD_ORE, DIAMOND_ORE, EMERALD_ORE};
        void arena(Builder b) {
            floor(this, b, 20, theme.floor);
            for (int x = -10; x <= 10; x++)
                for (int z = -10; z <= 10; z++)
                    for (int y = 1; y <= 3; y++)
                        if (Math.abs(x) > 3 || Math.abs(z) > 3)
                            b.set(cx + x, Y + y, z, rnd.nextInt(5) == 0 ? ORES[Math.min(rnd.nextInt(5), rnd.nextInt(5))] : STONE);
        }
        Location randomSpot(int r) { return at(rnd.nextInt(5) - 2, 1.2, rnd.nextInt(5) - 2); }
        void start() {
            for (Player p : alivePlayers()) {
                ItemStack s = new ItemStack(IRON_PICKAXE);
                s.addUnsafeEnchantment(Enchantment.EFFICIENCY, 3);
                p.getInventory().addItem(s);
            }
        }
        boolean canBreak(Player p, Block b) {
            if (b.getType() == STONE) return true;
            int i = Arrays.asList(ORES).indexOf(b.getType());
            if (i < 0) return false;
            point(p, i + 1);
            return true;
        }
        boolean lastStanding() { return false; }
        int maxSeconds() { return 90; }
    }

    static class Targets extends Game {
        void arena(Builder b) {
            b.box(cx - 10, Y, -10, cx + 10, Y, 10, theme.floor);
            b.box(cx - 10, Y + 1, 12, cx + 10, Y + 10, 12, theme.wall);
            b.box(cx - 10, Y + 1, 5, cx + 10, Y + 1, 5, theme.glass);
        }
        Location randomSpot(int r) { return at(rnd.nextInt(15) - 7, 1.2, -3); }
        void start() {
            for (Player p : alivePlayers()) {
                ItemStack bow = new ItemStack(BOW);
                bow.addUnsafeEnchantment(Enchantment.INFINITY, 1);
                p.getInventory().addItem(bow, new ItemStack(ARROW));
            }
            for (int i = 0; i < 4; i++) newTarget();
        }
        void newTarget() { set(this, rnd.nextInt(19) - 9, 2 + rnd.nextInt(8), 12, TARGET); }
        void projectile(Projectile pr, Block b) {
            if (b == null || b.getType() != TARGET || !(pr.getShooter() instanceof Player p)) return;
            b.setType(theme.wall, false);
            point(p, 1);
            newTarget();
        }
        boolean lastStanding() { return false; }
        int maxSeconds() { return 60; }
    }

    static class MobHunt extends Game {
        void arena(Builder b) { floor(this, b, 18, GRASS_BLOCK); b.ring(cx, Y + 1, 0, 19, theme.glass); b.ring(cx, Y + 2, 0, 19, theme.glass); }
        void start() { for (Player p : alivePlayers()) give(p, IRON_SWORD, 1); }
        void tick() {
            if (ticks % 15 == 0) plugin.world.spawnEntity(randomSpot(14), EntityType.CHICKEN);
        }
        void mobKilled(Player k) { if (alive.contains(k.getUniqueId())) point(k, 1); }
        boolean lastStanding() { return false; }
        int maxSeconds() { return 75; }
    }

    static class Math5 extends Game {
        int answer;
        void arena(Builder b) { floor(this, b, 12, theme.floor); b.ring(cx, Y + 1, 0, 13, theme.glass); }
        void start() { ask(); }
        void ask() {
            int a = 2 + rnd.nextInt(20), c = 2 + rnd.nextInt(12), d = rnd.nextInt(30);
            answer = a * c + d;
            title("§e" + a + " × " + c + " + " + d, "§7اكتب الجواب بالشات");
            msg("§e" + a + " × " + c + " + " + d + " = ؟");
        }
        void chat(Player p, String m) {
            if (!running || !m.trim().equals(String.valueOf(answer))) return;
            point(p, 1);
            msg("§a" + p.getName() + " جاوب صح");
            if (score.get(p.getUniqueId()) >= 5) win(p); else ask();
        }
        boolean lastStanding() { return false; }
    }

    static void register(Main m) {
        m.add("blockparty", "BlockParty", JUKEBOX, Theme.CANDY, new BlockParty());
        m.add("tnttag", "TNT Tag", TNT, Theme.NETHER, new TntTag());
        m.add("spleef", "Spleef", DIAMOND_SHOVEL, Theme.ICE, new Spleef());
        m.add("speedbuild", "Speed Build", BRICKS, Theme.ROYAL, new SpeedBuild());
        m.add("tntrun", "TNT Run", GUNPOWDER, Theme.DESERT, new TntRun());
        m.add("bowspleef", "Bow Spleef", BOW, Theme.OCEAN, new BowSpleef());
        m.add("sumo", "Sumo", LEAD, Theme.CASTLE, new Sumo(7, false));
        m.add("knockback", "KnockBack", STICK, Theme.SPACE, new Sumo(14, true));
        m.add("ffa", "FFA", IRON_SWORD, Theme.CASTLE, new Ffa());
        m.add("oitc", "One In The Chamber", ARROW, Theme.DESERT, new Oitc());
        m.add("gungame", "GunGame", NETHERITE_SWORD, Theme.NETHER, new GunGame());
        m.add("snowfight", "Snow Fight", SNOWBALL, Theme.ICE, new SnowFight());
        m.add("skywars", "SkyWars", ENDER_PEARL, Theme.OCEAN, new SkyWars());
        m.add("koth", "King Of The Hill", GOLD_BLOCK, Theme.ROYAL, new Koth());
        m.add("parkour", "Parkour", FEATHER, Theme.SPACE, new Parkour());
        m.add("redlight", "Red Light", REDSTONE_TORCH, Theme.CANDY, new RedLight());
        m.add("lavarise", "Lava Rise", LAVA_BUCKET, Theme.NETHER, new LavaRise());
        m.add("anvilrain", "Anvil Rain", ANVIL, Theme.CASTLE, new AnvilRain());
        m.add("paint", "Paint War", PAINTING, Theme.CANDY, new Paint());
        m.add("orerush", "Ore Rush", IRON_PICKAXE, Theme.DESERT, new OreRush());
        m.add("targets", "Target Shoot", TARGET, Theme.ROYAL, new Targets());
        m.add("mobhunt", "Mob Hunt", EGG, Theme.OCEAN, new MobHunt());
        m.add("math", "Quick Math", BOOK, Theme.SPACE, new Math5());
    }
}
