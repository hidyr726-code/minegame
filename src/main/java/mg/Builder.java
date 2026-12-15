package mg;

import java.util.ArrayDeque;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;

/** Places blocks a few thousand per tick so the server does not freeze. */
public class Builder {
    private record Job(int x, int y, int z, Material m, Runnable done) {}
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private final World world;

    Builder(World w) { world = w; }

    void tick() {
        for (int i = 0; i < 5000 && !queue.isEmpty(); i++) {
            Job j = queue.poll();
            if (j.done != null) { j.done.run(); continue; }
            BlockData d = j.m.createBlockData();
            if (d instanceof Leaves l) l.setPersistent(true);
            world.getBlockAt(j.x, j.y, j.z).setBlockData(d, false);
        }
    }

    boolean isIdle() { return queue.isEmpty(); }
    void set(int x, int y, int z, Material m) { queue.add(new Job(x, y, z, m, null)); }
    void then(Runnable r) { queue.add(new Job(0, 0, 0, Material.AIR, r)); }

    void box(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int y = y1; y <= y2; y++)
            for (int x = x1; x <= x2; x++)
                for (int z = z1; z <= z2; z++) set(x, y, z, m);
    }

    void disc(int cx, int y, int cz, int r, Material m) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                if (x * x + z * z <= r * r) set(cx + x, y, cz + z, m);
    }

    void ring(int cx, int y, int cz, int r, Material m) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                int d = x * x + z * z;
                if (d <= r * r && d > (r - 1) * (r - 1)) set(cx + x, y, cz + z, m);
            }
    }

    void tower(int x, int y, int z, int r, int h, Theme t) {
        for (int i = -4; i < h; i++) ring(x, y + i, z, r, i % 6 == 0 ? t.accent : t.wall);
        for (int i = 3; i < h - 2; i += 5) {
            set(x + r, y + i, z, t.light); set(x - r, y + i, z, t.light);
            set(x, y + i, z + r, t.light); set(x, y + i, z - r, t.light);
        }
        disc(x, y + h, z, r + 1, t.accent);
        for (int i = 0; i <= r + 1; i++) {
            disc(x, y + h + 1 + i * 2, z, r + 1 - i, t.roof);
            disc(x, y + h + 2 + i * 2, z, r + 1 - i, t.roof);
        }
        int top = y + h + 2 * (r + 2) + 1;
        set(x, top, z, t.accent); set(x, top + 1, z, t.light);
    }

    void tree(int x, int y, int z, Theme t) {
        box(x, y, z, x, y + 4, z, t.accent);
        for (int dy = 3; dy <= 7; dy++) disc(x, y + dy, z, dy < 6 ? 3 : 8 - dy, t.leaves);
        set(x, y + 5, z, t.light);
    }

    /** Scenery around a play area: floating rim, towers, arches and trees. */
    void scenery(int cx, int y, int cz, int r, Theme t) {
        for (int i = 0; i < 4; i++) ring(cx, y - 3 - i, cz, r + 6 - i, i == 0 ? t.floor : t.wall);
        ring(cx, y - 3, cz, r + 5, t.floor);
        ring(cx, y - 3, cz, r + 4, t.accent);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            int x = cx + (int) Math.round(Math.cos(a) * (r + 7));
            int z = cz + (int) Math.round(Math.sin(a) * (r + 7));
            tower(x, y, z, i % 2 == 0 ? 4 : 3, i % 2 == 0 ? 18 : 12, t);
        }
        for (int d = 0; d < 360; d += 3) {
            int x = cx + (int) Math.round(Math.cos(Math.toRadians(d)) * (r + 7));
            int z = cz + (int) Math.round(Math.sin(Math.toRadians(d)) * (r + 7));
            set(x, y + 9 + (int) Math.round(Math.abs(Math.sin(Math.toRadians(d * 4))) * 4), z, d % 15 == 0 ? t.light : t.accent);
        }
    }

    void lobby(int y, Theme t) {
        disc(0, y, 0, 34, t.floor);
        for (int r = 6; r <= 34; r += 7) ring(0, y, 0, r, t.accent);
        for (int i = 1; i <= 14; i++) disc(0, y - i, 0, 34 - i * 2, t.wall);
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12 + 0.26;
            tower((int) Math.round(Math.cos(a) * 36), y, (int) Math.round(Math.sin(a) * 36), i % 3 == 0 ? 5 : 3, i % 3 == 0 ? 24 : 14, t);
        }
        for (int i = 0; i < 4; i++) tree(i < 2 ? -12 : 12, y + 1, i % 2 == 0 ? -12 : 12, t);
        // floating crystal and dome above the spawn
        for (int i = -5; i <= 5; i++) disc(0, y + 20 + i, 0, 5 - Math.abs(i), Math.abs(i) % 2 == 0 ? t.glass : t.light);
        for (int d = 0; d < 360; d += 2) {
            int x = (int) Math.round(Math.cos(Math.toRadians(d)) * 11), z = (int) Math.round(Math.sin(Math.toRadians(d)) * 11);
            set(x, y + 20 + (int) Math.round(Math.sin(Math.toRadians(d * 3)) * 3), z, t.accent);
        }
        for (int i = 0; i < 4; i++) ring(0, y, 0, 2 + i, i % 2 == 0 ? t.light : t.accent);
    }
}
