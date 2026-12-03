package com.extantape.paulbunyan;

import com.extantape.paulbunyan.fall.Animation;
import com.extantape.paulbunyan.fall.Axis3;
import com.extantape.paulbunyan.fall.Direction;
import com.extantape.paulbunyan.fall.FallPlan;
import com.extantape.paulbunyan.fall.Journal;
import com.extantape.paulbunyan.fall.Landing;
import com.extantape.paulbunyan.fall.OnePiece;
import com.extantape.paulbunyan.fall.Replanter;
import com.extantape.paulbunyan.fall.Terrain;
import com.extantape.paulbunyan.hook.BlockLog;
import com.extantape.paulbunyan.hook.Protection;
import com.extantape.paulbunyan.regrow.Regrowth;
import com.extantape.paulbunyan.tree.Pos;
import com.extantape.paulbunyan.tree.Scan;
import com.extantape.paulbunyan.tree.Species;
import com.extantape.paulbunyan.tree.Tree;
import com.extantape.paulbunyan.tree.TreeScanner;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.Axis;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/**
 * Runs falls: checks a chopped tree, removes it, animates it and lands it, and puts things right after
 * a crash. Everything happens on the main thread.
 */
public final class Feller {
    /** How long a landed fall's journal is kept: longer than the default five-minute autosave. */
    static final long KEEP_LANDED_MS = 10 * 60 * 1000L;
    /** How long a player who was on or under a falling tree is spared fall damage. */
    static final long FALL_GRACE_MS = 10_000L;

    private final PaulBunyan plugin;
    private Settings settings;
    private final PlacedBlocks placed;
    private final FallenLogs fallen;
    private com.extantape.paulbunyan.tools.SpecialAxes axes;
    private com.extantape.paulbunyan.tools.Perks perks;
    private Protection protection;
    private BlockLog blockLog;
    private final Journal journal;
    private final Regrowth regrowth;

    private final Set<String> busy = new HashSet<>();
    private final Map<UUID, Long> fallGrace = new HashMap<>();
    private final Map<UUID, Active> active = new HashMap<>();
    private final List<Runnable> pendingAfterFall = new ArrayList<>();
    /** Landed fall journals still kept, and where their landed blocks are. */
    private final Map<UUID, Journal.Entry> landed = new HashMap<>();
    private final Map<String, UUID> landedAt = new HashMap<>();

    /** One fall in progress. */
    private final class Active {
        final Journal.Entry entry;
        final World world;
        final FallPlan plan;
        final Animation animation;
        final List<LeafDrop> leafDrops;
        final Species species;
        final String sprout;
        final com.extantape.paulbunyan.tools.AxeKind axe;
        BukkitTask task;
        int tick;

        Active(Journal.Entry entry, World world, FallPlan plan, Animation animation, List<LeafDrop> leafDrops, Species species, String sprout,
               com.extantape.paulbunyan.tools.AxeKind axe) {
            this.entry = entry;
            this.world = world;
            this.plan = plan;
            this.animation = animation;
            this.leafDrops = leafDrops;
            this.species = species;
            this.sprout = sprout;
            this.axe = axe;
        }
    }

    private record LeafDrop(Pos target, Collection<ItemStack> items) {}

    public Feller(PaulBunyan plugin, Settings settings, PlacedBlocks placed, FallenLogs fallen, Protection protection,
                  BlockLog blockLog, Journal journal, Regrowth regrowth) {
        this.plugin = plugin;
        this.settings = settings;
        this.placed = placed;
        this.fallen = fallen;
        this.protection = protection;
        this.blockLog = blockLog;
        this.journal = journal;
        this.regrowth = regrowth;
    }

    public void reload(Settings settings, Protection protection, BlockLog blockLog) {
        this.settings = settings;
        this.protection = protection;
        this.blockLog = blockLog;
    }

    public Settings settings() {
        return settings;
    }

    public PlacedBlocks placed() {
        return placed;
    }

    public Protection protection() {
        return protection;
    }

    public BlockLog blockLog() {
        return blockLog;
    }

    private com.extantape.paulbunyan.tools.Wedges wedges;

    public void wedges(com.extantape.paulbunyan.tools.Wedges wedges) {
        this.wedges = wedges;
    }

    /** A block was broken some other way than a fall: a wedge in it comes back. */
    public void wedgeGone(Block b) {
        if (wedges != null) wedges.blockGone(b);
    }

    public FallenLogs fallen() {
        return fallen;
    }

    /** Special axes and their perks, when they're on. */
    public void tools(com.extantape.paulbunyan.tools.SpecialAxes axes, com.extantape.paulbunyan.tools.Perks perks) {
        this.axes = axes;
        this.perks = perks;
    }

    public com.extantape.paulbunyan.tools.AxeKind axeKind(ItemStack item) {
        return axes == null ? null : axes.of(item);
    }

    static String key(World w, Pos p) {
        return w.getUID() + ":" + p;
    }

    static Pos pos(Block b) {
        return new Pos(b.getX(), b.getY(), b.getZ());
    }

    public Scan scan(Block b, UUID player) {
        return new TreeScanner(new BukkitView(b.getWorld(), placed, protection, player), settings.limits()).scan(pos(b));
    }

    public boolean isBusy(Block b) {
        return busy.contains(key(b.getWorld(), pos(b)));
    }

    /** Would this axe survive one point of wear per log, at worst? */
    static boolean axeHolds(ItemStack item, int logs) {
        if (item.hasData(DataComponentTypes.UNBREAKABLE)) return true;
        Integer max = item.getData(DataComponentTypes.MAX_DAMAGE);
        if (max == null) return true;
        int damage = item.getDataOrDefault(DataComponentTypes.DAMAGE, 0);
        return max - damage > logs;
    }

    public enum Outcome { FELLS, VANILLA, AXE_TOO_WORN, PROTECTED, TOUCHES_BUILD, TOO_BIG }

    /**
     * Called while a player's break of {@code chopped} is being allowed. Decides now, while the tree is
     * still whole, and starts the fall next tick, once the chopped log is gone.
     */
    public Outcome chop(Player player, Block chopped, ItemStack axe, boolean wear) {
        Scan scan = scan(chopped, player.getUniqueId());
        if (!scan.fells()) {
            return switch (scan.skip()) {
                case TOUCHES_BUILD -> Outcome.TOUCHES_BUILD;
                case TOO_BIG -> Outcome.TOO_BIG;
                default -> Outcome.VANILLA;
            };
        }
        Tree whole = scan.tree();
        World world = chopped.getWorld();
        // Everything below the cut stays standing as a stump; the cut and everything above it falls.
        Pos cutAt = pos(chopped);
        Tree tree = aboveCut(whole, cutAt.y());
        if (wear && !axeHolds(axe, tree.logs().size())) return Outcome.AXE_TOO_WORN;
        for (Pos p : tree.logs()) if (busy.contains(key(world, p))) return Outcome.VANILLA;
        for (Pos p : tree.logs()) if (!protection.mayBreak(player, block(world, p))) return Outcome.PROTECTED;
        for (Pos p : tree.leaves()) if (!protection.mayBreak(player, block(world, p))) return Outcome.PROTECTED;

        Pos choppedPos = pos(chopped);
        Map<Pos, BlockData> before = new HashMap<>();
        for (Pos p : tree.logs()) before.put(p, block(world, p).getBlockData());
        for (Pos p : tree.logs()) busy.add(key(world, p));
        // Toward its heaviest side; a tree standing straight falls away from whoever cut it.
        Direction leans = com.extantape.paulbunyan.fall.Lean.of(tree.logs(), tree.leaves(), tree.base(),
                Direction.facing(player.getLocation().getYaw()));
        // A felling wedge in the trunk sends it straight away from the wedge, whatever its lean.
        List<Runnable> afterFall = new ArrayList<>();
        Direction wedged = wedges == null ? null : wedges.take(world, whole, afterFall);
        Direction dir = wedged != null ? wedged : leans;
        int extra = tree.logs().size() - 1;
        com.extantape.paulbunyan.tools.AxeKind kind = axeKind(axe);
        int warning = settings.warningTicks();
        if (warning > 0) creak(world, cutAt, warning);
        Runnable returnWedges = () -> {
            for (Runnable r : afterFall) r.run();
        };
        if (!afterFall.isEmpty()) pendingAfterFall.add(returnWedges);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            boolean started = false;
            try {
                started = start(player, world, tree, choppedPos, before, dir, wear ? extra : 0, kind);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "A fall failed part-way through starting", e);
            } finally {
                if (!started) for (Pos p : tree.logs()) busy.remove(key(world, p));
                if (afterFall.isEmpty() || pendingAfterFall.remove(returnWedges)) returnWedges.run();
            }
        }, Math.max(1, warning));
        return Outcome.FELLS;
    }

    /** Where a tree would fall if {@code player} cut it at {@code log}: from its base, which way, and how far. */
    public record Preview(List<Pos> base, Direction dir, int length) {}

    /** For the amethyst axe. Null when chopping here wouldn't fell anything. */
    public Preview preview(Player player, Block log) {
        Scan scan = scan(log, player.getUniqueId());
        if (!scan.fells()) return null;
        Tree tree = aboveCut(scan.tree(), log.getY());
        int top = Integer.MIN_VALUE;
        for (Pos p : tree.logs()) top = Math.max(top, p.y());
        for (Pos p : tree.leaves()) top = Math.max(top, p.y());
        Direction dir = com.extantape.paulbunyan.fall.Lean.of(tree.logs(), tree.leaves(), tree.base(), Direction.facing(player.getLocation().getYaw()));
        return new Preview(tree.base(), dir, top - log.getY() + 1);
    }

    /** The part of a tree from the cut up: logs and leaves at or above it. The logs at the cut height are its base. */
    static Tree aboveCut(Tree whole, int cutY) {
        if (cutY <= whole.minY()) return whole;
        List<Pos> logs = new ArrayList<>(), leaves = new ArrayList<>(), base = new ArrayList<>();
        for (Pos p : whole.logs()) {
            if (p.y() < cutY) continue;
            logs.add(p);
            if (p.y() == cutY) base.add(p);
        }
        for (Pos p : whole.leaves()) if (p.y() >= cutY) leaves.add(p);
        return new Tree(whole.species(), logs, leaves, base, cutY, whole.strays());
    }

    /** True when logs of the tree stay standing under the cut. */
    static boolean leavesStump(Tree whole, int cutY) {
        return cutY > whole.minY();
    }

    /** The warning: the trunk creaks a few times while it leans, so anyone under it can move. */
    private void creak(World world, Pos at, int ticks) {
        for (int t = 0; t < ticks; t += 7) {
            float pitch = 0.5f + 0.1f * (t / 7);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                world.playSound(Sound.sound(Key.key("block.wood.hit"), Sound.Source.BLOCK, 1.3f, pitch), at.x() + 0.5, at.y() + 1.5, at.z() + 0.5);
                world.playSound(Sound.sound(Key.key("entity.creaking.ambient"), Sound.Source.BLOCK, 0.8f, 0.6f), at.x() + 0.5, at.y() + 2, at.z() + 0.5);
                world.spawnParticle(org.bukkit.Particle.BLOCK, at.x() + 0.5, at.y() + 1, at.z() + 0.5, 6, 0.3, 0.4, 0.3,
                        world.getBlockAt(at.x(), at.y() + 1, at.z()).getBlockData());
            }, t);
        }
    }

    private static Block block(World w, Pos p) {
        return w.getBlockAt(p.x(), p.y(), p.z());
    }

    private boolean start(Player player, World world, Tree tree, Pos chopped, Map<Pos, BlockData> before, Direction dir, int wear,
                          com.extantape.paulbunyan.tools.AxeKind kind) {
        busy.remove(key(world, chopped));
        // The break went through, and nothing else changed the tree since. Something else may have filled the cut during
        // the warning (water flowing in, say); that doesn't stop the fall, only the log still being there does.
        if (block(world, chopped).getBlockData().equals(before.get(chopped))) return false;
        for (Pos p : tree.logs()) {
            if (p.equals(chopped)) continue;
            if (!block(world, p).getBlockData().equals(before.get(p))) return false;
        }
        if (wear > 0) {
            if (!player.isOnline()) return false;
            ItemStack axe = player.getInventory().getItemInMainHand();
            if (!org.bukkit.Tag.ITEMS_AXES.isTagged(axe.getType()) || !axeHolds(axe, wear)) return false;
            player.damageItemStack(EquipmentSlot.HAND, wear);
        }

        FallPlan plan = new FallPlan(dir, tree.minY(), tree.base());
        // Uphill it strikes the slope before it's flat and lands short; over a drop it tips past flat. Worked out while
        // the tree still stands, so the tree itself is ignored.
        int endDegrees = 90;
        java.util.function.Function<Pos, Pos> lands = plan::tipped;
        if (settings.terrain()) {
            Set<Pos> self = new HashSet<>(tree.logs());
            self.addAll(tree.leaves());
            List<Pos> moving = new ArrayList<>(tree.logs());
            moving.remove(chopped);
            BukkitView view = new BukkitView(world, placed, protection, player.getUniqueId());
            int hit = Terrain.contact(view::solid, plan, moving, self, Terrain.MAX_DEGREES);
            if (hit >= Terrain.SHORTEST && hit < Terrain.UPHILL_BELOW) {
                double rad = Math.toRadians(hit);
                lands = p -> plan.tippedAt(p, rad);
                endDegrees = hit;
            } else if (hit >= 90) {
                endDegrees = hit;
            }
        }
        List<Journal.Log> logs = new ArrayList<>();
        Set<Pos> taken = new HashSet<>();
        for (Pos p : tree.logs()) {
            if (p.equals(chopped)) continue;
            BlockData data = before.get(p);
            // At a slant two logs can round to the same block; the second goes on top of the first.
            Pos to = lands.apply(p);
            while (!taken.add(to)) to = to.above();
            logs.add(new Journal.Log(p, data.getAsString(), to, tipped(data, dir).getAsString()));
        }
        // A sapling only goes in when the tree was cut at the ground. A stump left behind grows back by itself (see Regrowth).
        List<Pos> stumpTops = stumpTops(world, tree, chopped);
        boolean ground = stumpTops.isEmpty() && groundCut(world, tree);
        String sproutSapling = sapling(world, tree);
        String sapling = ground ? sproutSapling : null;
        UUID id = UUID.randomUUID();
        Journal.Entry entry = new Journal.Entry(id, world.getName(), player.getUniqueId(), player.getName(),
            settings.landAsItems(), tree.minY(), settings.replant() ? sapling : null, tree.base(), logs, false, 0, List.of());
        try {
            journal.write(entry);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Couldn't write the fall journal, so the tree won't fall", e);
            return false;
        }

        boolean animate = settings.fallTicks() > 0;
        boolean animateLeaves = animate && logs.size() + tree.leaves().size() <= settings.maxAnimated();
        Animation animation = new Animation(plan, settings.fallTicks(), endDegrees);
        List<LeafDrop> leafDrops = new ArrayList<>();
        for (Pos p : tree.leaves()) {
            Block b = block(world, p);
            BlockData data = b.getBlockData();
            Collection<ItemStack> drops = b.getDrops();
            if (kind != null && kind.head() == com.extantape.paulbunyan.tools.Head.EMERALD) drops = com.extantape.paulbunyan.tools.Perks.moreFruit(drops);
            leafDrops.add(new LeafDrop(lands.apply(p), drops));
            if (animateLeaves) animation.add(world, p, data);
            blockLog.removed(player.getName(), b.getLocation(), data);
            b.setType(Material.AIR, true);
        }
        for (Journal.Log l : logs) {
            Block b = block(world, l.origin());
            if (animate && logs.size() <= settings.maxAnimated()) animation.add(world, l.origin(), b.getBlockData());
            blockLog.removed(player.getName(), b.getLocation(), b.getBlockData());
            b.setType(Material.AIR, true);
        }
        spareFallDamage(world, tree);
        nearTrunk(world, tree);
        Pos stump = tree.base().getFirst();
        world.playSound(Sound.sound(Key.key("block.wood.break"), Sound.Source.BLOCK, 1.2f, 0.55f), stump.x() + 0.5, stump.y() + 1, stump.z() + 0.5);
        world.playSound(Sound.sound(Key.key("block.grass.break"), Sound.Source.BLOCK, 0.8f, 0.7f), stump.x() + 0.5, stump.y() + 3, stump.z() + 0.5);

        if (!ground && !stumpTops.isEmpty()) regrowth.stumpLeft(world, tree.species(), stumpTops);
        if (kind != null && kind.head() == com.extantape.paulbunyan.tools.Head.LAPIS && perks != null) perks.experience(world, stump, tree.logs().size());
        Active a = new Active(entry, world, plan, animation, leafDrops, tree.species(), sproutSapling, kind);
        active.put(id, a);
        if (!animate) {
            land(a);
            return true;
        }
        a.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            a.tick++;
            if (a.tick > animation.ticks()) land(a);
            else animation.tick(a.tick);
        }, 1L, 1L);
        return true;
    }

    /** The top standing log of each trunk column left under the cut, including a diagonal step below the cut block. */
    private List<Pos> stumpTops(World world, Tree tree, Pos chopped) {
        Set<Pos> tops = new java.util.LinkedHashSet<>();
        for (Pos p : tree.base()) {
            Pos below = p.below();
            Block b = block(world, below);
            if (Species.ofLog(b.getType().name()) == tree.species() && !placed.isPlaced(b) && !fallen.has(b)) tops.add(below);
        }
        if (tops.isEmpty()) {
            for (Pos n : chopped.around()) {
                if (n.y() != chopped.y() - 1) continue;
                Block b = block(world, n);
                if (Species.ofLog(b.getType().name()) == tree.species() && !placed.isPlaced(b) && !fallen.has(b)) tops.add(n);
            }
        }
        return new ArrayList<>(tops);
    }

    /** The cut was at the bottom of the trunk: nothing of the tree's own wood is left under it. */
    private static boolean groundCut(World world, Tree tree) {
        for (Pos p : tree.base()) {
            Block below = world.getBlockAt(p.x(), p.y() - 1, p.z());
            if (org.bukkit.Tag.LOGS.isTagged(below.getType()) || below.getType().name().endsWith("_STEM")
                    || below.getType().name().endsWith("_HYPHAE")) return false;
        }
        return true;
    }

    /** Azalea trees grow oak logs, so they're told apart by their leaves. */
    private static String sapling(World world, Tree tree) {
        if (tree.species() == Species.OAK) {
            int azalea = 0;
            for (Pos p : tree.leaves()) {
                Material m = block(world, p).getType();
                if (m == Material.AZALEA_LEAVES || m == Material.FLOWERING_AZALEA_LEAVES) azalea++;
            }
            if (azalea * 2 > tree.leaves().size()) return "AZALEA";
        }
        return tree.species().sapling;
    }

    static BlockData tipped(BlockData data, Direction dir) {
        BlockData out = data.clone();
        if (out instanceof Orientable o) {
            Axis3 a = Axis3.valueOf(o.getAxis().name()).tipped(dir);
            Axis to = Axis.valueOf(a.name());
            if (o.getAxes().contains(to)) o.setAxis(to);
        }
        return out;
    }

    private void spareFallDamage(World world, Tree tree) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (Pos p : tree.logs()) {
            minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
            minZ = Math.min(minZ, p.z()); maxZ = Math.max(maxZ, p.z());
            maxY = Math.max(maxY, p.y());
        }
        for (Pos p : tree.leaves()) {
            minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
            minZ = Math.min(minZ, p.z()); maxZ = Math.max(maxZ, p.z());
            maxY = Math.max(maxY, p.y());
        }
        long until = System.currentTimeMillis() + FALL_GRACE_MS;
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            if (l.getX() >= minX - 1 && l.getX() <= maxX + 2 && l.getZ() >= minZ - 1 && l.getZ() <= maxZ + 2
                && l.getY() >= tree.minY() - 1 && l.getY() <= maxY + 4) fallGrace.put(p.getUniqueId(), until);
        }
    }

    /** Anyone right by the trunk as it goes is knocked back from it, at every danger level. */
    private void nearTrunk(World world, Tree tree) {
        double cx = 0, cz = 0;
        for (Pos p : tree.base()) { cx += p.x() + 0.5; cz += p.z() + 0.5; }
        cx /= Math.max(1, tree.base().size());
        cz /= Math.max(1, tree.base().size());
        for (Player p : world.getPlayers()) {
            if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            double dx = l.getX() - cx, dz = l.getZ() - cz;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > 2.0 || l.getY() < tree.minY() - 1 || l.getY() > tree.minY() + 3) continue;
            if (d < 0.01) { dx = 1; d = 1; }
            p.setVelocity(p.getVelocity().add(new org.bukkit.util.Vector(dx / d * com.extantape.paulbunyan.fall.Danger.NEAR_TRUNK_FLING, 0.3,
                    dz / d * com.extantape.paulbunyan.fall.Danger.NEAR_TRUNK_FLING)));
        }
    }

    /**
     * Whoever the falling wood lands on is flung clear, and at fall-danger max, hurt or killed. A log landing above a
     * player falls through their head and then their feet, so it counts on both.
     */
    private void strike(Active a) {
        var level = settings.danger(a.world.getName());
        Map<Long, List<Integer>> logsByColumn = new HashMap<>(), leavesByColumn = new HashMap<>();
        for (Journal.Log l : a.entry.logs()) logsByColumn.computeIfAbsent(column(l.target()), k -> new ArrayList<>()).add(l.target().y());
        for (LeafDrop d : a.leafDrops) leavesByColumn.computeIfAbsent(column(d.target()), k -> new ArrayList<>()).add(d.target().y());
        Direction dir = a.plan.direction();
        for (Player p : a.world.getPlayers()) {
            if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            int feet = l.getBlockY(), head = feet + 1;
            long col = column(new Pos(l.getBlockX(), 0, l.getBlockZ()));
            int onFeet = 0, onHead = 0, leaves = 0;
            for (int y : logsByColumn.getOrDefault(col, List.of())) {
                if (y > head) { onFeet++; onHead++; }
                else if (y == head) onHead++;
                else if (y == feet) onFeet++;
            }
            for (int y : leavesByColumn.getOrDefault(col, List.of())) if (y >= feet) leaves++;
            boolean hurtable = p.getGameMode() == org.bukkit.GameMode.SURVIVAL || p.getGameMode() == org.bukkit.GameMode.ADVENTURE;
            var hit = com.extantape.paulbunyan.fall.Danger.hit(hurtable ? level : com.extantape.paulbunyan.fall.Danger.Level.OFF, onFeet, onHead, leaves);
            if (hit.fling() == 0 && !hit.kills() && hit.damage() == 0) continue;
            // Flung sideways off the line the tree fell along, away from it.
            double side = dir.alongX() ? Math.signum(l.getZ() - (a.entry.replant().getFirst().z() + 0.5)) : Math.signum(l.getX() - (a.entry.replant().getFirst().x() + 0.5));
            if (side == 0) side = 1;
            org.bukkit.util.Vector v = dir.alongX() ? new org.bukkit.util.Vector(dir.dx * 0.3, 0.45, side * hit.fling())
                    : new org.bukkit.util.Vector(side * hit.fling(), 0.45, dir.dz * 0.3);
            p.setVelocity(v);
            if (hit.kills()) p.setHealth(0);
            else if (hit.damage() > 0) p.damage(hit.damage());
        }
    }

    private static long column(Pos p) {
        return ((long) p.x() << 32) ^ (p.z() & 0xffffffffL);
    }

    public boolean sparesFallDamage(UUID player) {
        Long until = fallGrace.get(player);
        if (until == null) return false;
        if (until < System.currentTimeMillis()) {
            fallGrace.remove(player);
            return false;
        }
        return true;
    }

    private void land(Active a) {
        if (a.task != null) a.task.cancel();
        a.animation.remove();
        try {
            strike(a);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Couldn't work out who the tree landed on", e);
        }
        active.remove(a.entry.id());
        try {
            Journal.Entry done = settle(a.world, a.entry, a.plan.minY(), a.leafDrops, null);
            landed.put(done.id(), done);
            for (Journal.Landed b : done.blocks()) landedAt.put(key(a.world, b.at()), done.id());
            regrowth.fallLanded(a.world, a.species, a.sprout, done.blocks().stream().map(Journal.Landed::at).toList());
            if (a.axe != null && a.axe.head() == com.extantape.paulbunyan.tools.Head.GLOWSTONE && perks != null)
                perks.glow(a.world, done.blocks().stream().map(Journal.Landed::at).toList());
        } finally {
            for (Journal.Log l : a.entry.logs()) busy.remove(key(a.world, l.origin()));
        }
    }

    /**
     * Replants, lands every log, drops the leaves' items and rewrites the journal as landed.
     * {@code onlyMissing}, during a replay, lists the logs that still need landing.
     */
    private Journal.Entry settle(World world, Journal.Entry e, int minY, List<LeafDrop> leafDrops, Set<Pos> onlyMissing) {
        Player player = Bukkit.getPlayer(e.player());
        String who = e.playerName();
        if (e.sapling() != null) replant(world, e, who);

        BukkitView view = new BukkitView(world, placed, protection, e.player());
        List<Journal.Log> order = new ArrayList<>(e.logs());
        if (onlyMissing != null) order.removeIf(l -> !onlyMissing.contains(l.origin()));
        for (Journal.Log l : order) world.getChunkAt(l.target().x() >> 4, l.target().z() >> 4); // loads it if it was unloaded mid-fall
        // The tree comes down in one piece and breaks only where it strikes something. Seeded by the fall, so a fall
        // finished after a crash breaks the same way.
        Map<Pos, OnePiece.Rest> rests = new HashMap<>();
        if (settings.onePiece()) {
            List<Pos> tipped = new ArrayList<>();
            for (Journal.Log l : order) tipped.add(l.target());
            rests = OnePiece.settle(view, tipped, alongX(order), e.id().getMostSignificantBits() ^ e.id().getLeastSignificantBits());
        }
        Map<Pos, OnePiece.Rest> rest = rests;
        java.util.function.Function<Journal.Log, Pos> restAt = l -> rest.containsKey(l.target()) ? rest.get(l.target()).at() : l.target();
        order.sort(Comparator.<Journal.Log>comparingInt(l -> restAt.apply(l).y())
            .thenComparingInt(l -> Math.abs(l.target().x() - l.origin().x()) + Math.abs(l.target().z() - l.origin().z())));
        List<Journal.Landed> blocks = new ArrayList<>(e.blocks());
        List<ItemStack> toPlayer = new ArrayList<>();
        Location stump = stump(world, e);
        List<Pos> landedAt = new ArrayList<>();
        List<BlockData> landedData = new ArrayList<>();
        for (Journal.Log l : order) {
            BlockData data = Bukkit.createBlockData(l.tippedData());
            OnePiece.Rest piece = rest.get(l.target());
            Landing.Result r = piece == null ? Landing.find(view, l.target(), minY, e.asItems(), settings.drops())
                // Held over air (across a gap, or sticking out past an edge): it stays where its piece holds it. Anything
                // else lands the usual way, which also deals with a flower or a slab where it lies.
                : piece.held() && view.isAir(piece.at()) && view.isAir(piece.at().below()) ? Landing.held(view, piece.at(), e.asItems(), settings.drops(), piece.dropped())
                : Landing.find(view, piece.at(), Math.min(minY, piece.at().y()), e.asItems(), settings.drops(), piece.dropped());
            ItemStack item = new ItemStack(data.getMaterial());
            switch (r.outcome()) {
                case BLOCK -> {
                    landedAt.add(r.at());
                    landedData.add(data);
                    Block b = view.block(r.at());
                    b.setBlockData(data, true);
                    fallen.mark(b);
                    blockLog.placed(who, b.getLocation(), data);
                    blocks.add(new Journal.Landed(l.origin(), r.at(), data.getAsString()));
                }
                case ITEM, CRUSHED -> {
                    landedAt.add(r.at());
                    landedData.add(data);
                    world.dropItem(center(world, r.at()), item, i -> i.setVelocity(new org.bukkit.util.Vector()));
                }
                case SPLINTERED -> {
                    // A long way down: the log splinters. Two sticks, a quarter of what the log would make.
                    landedAt.add(r.at());
                    landedData.add(data);
                    world.dropItem(center(world, r.at()), new ItemStack(org.bukkit.Material.STICK, 2), i -> i.setVelocity(new org.bukkit.util.Vector()));
                }
                case TO_PLAYER -> toPlayer.add(item);
            }
        }
        feedback(world, landedAt, landedData);
        if (leafDrops != null) {
            for (LeafDrop d : leafDrops) {
                if (d.items().isEmpty()) continue;
                Landing.Result r = Landing.find(view, d.target(), minY, true);
                Location at = r.outcome() != Landing.Outcome.TO_PLAYER ? center(world, r.at()) : stump;
                for (ItemStack i : d.items()) world.dropItem(at, i);
            }
        }
        if (!toPlayer.isEmpty()) {
            if (player != null && player.isOnline()) {
                for (ItemStack left : player.getInventory().addItem(toPlayer.toArray(ItemStack[]::new)).values())
                    player.getWorld().dropItem(player.getLocation(), left);
            } else {
                for (ItemStack i : toPlayer) world.dropItem(stump, i);
            }
        }
        Journal.Entry done = e.withLanded(System.currentTimeMillis(), blocks);
        try {
            journal.write(done);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Couldn't update the fall journal", ex);
        }
        return done;
    }

    /** True when the logs moved along x as they tipped, so the tree fell east or west. */
    private static boolean alongX(List<Journal.Log> logs) {
        for (Journal.Log l : logs) {
            if (l.target().x() != l.origin().x()) return true;
            if (l.target().z() != l.origin().z()) return false;
        }
        return true;
    }

    /** A thud where the trunk lands, and wood dust on each landed log (the first 64). */
    private static void feedback(World world, List<Pos> at, List<BlockData> data) {
        if (at.isEmpty()) return;
        double x = 0, y = 0, z = 0;
        for (Pos p : at) { x += p.x(); y += p.y(); z += p.z(); }
        int n = at.size();
        world.playSound(Sound.sound(Key.key("block.wood.place"), Sound.Source.BLOCK, 1.5f, 0.5f), x / n + 0.5, y / n + 0.5, z / n + 0.5);
        world.playSound(Sound.sound(Key.key("entity.generic.big_fall"), Sound.Source.BLOCK, 1.0f, 0.6f), x / n + 0.5, y / n + 0.5, z / n + 0.5);
        for (int i = 0; i < Math.min(64, n); i++) {
            Pos p = at.get(i);
            world.spawnParticle(Particle.BLOCK, p.x() + 0.5, p.y() + 0.2, p.z() + 0.5, 10, 0.4, 0.15, 0.4, 0, data.get(i));
        }
    }

    private static Location stump(World world, Journal.Entry e) {
        Pos p = e.replant().isEmpty() ? e.logs().getFirst().origin() : e.replant().getFirst();
        return center(world, p);
    }

    private static Location center(World w, Pos p) {
        return new Location(w, p.x() + 0.5, p.y() + 0.1, p.z() + 0.5);
    }

    private void replant(World world, Journal.Entry e, String who) {
        Species species = Species.ofLog(Bukkit.createBlockData(e.logs().isEmpty() ? "minecraft:air" : e.logs().getFirst().data()).getMaterial().name());
        Material sapling = Material.matchMaterial(e.sapling());
        if (sapling == null || species == null) return;
        BlockData data = sapling.createBlockData();
        List<List<Pos>> options = Replanter.options(species, e.replant());
        if (species == Species.MANGROVE) options = mangroveSpots(world, e.replant(), data);
        for (List<Pos> option : options) {
            List<BlockData> fits = new ArrayList<>();
            for (Pos p : option) {
                BlockData d = fit(block(world, p), data, species);
                if (d == null) break;
                fits.add(d);
            }
            if (fits.size() != option.size()) continue;
            for (int i = 0; i < option.size(); i++) {
                Block b = block(world, option.get(i));
                b.setBlockData(fits.get(i), true);
                blockLog.placed(who, b.getLocation(), fits.get(i));
                regrowth.planted(world, option.get(i), sapling.name());
            }
            return;
        }
    }

    /** The sapling as it would go in here, or null if the spot is taken or the sapling can't grow there. */
    private static BlockData fit(Block b, BlockData sapling, Species species) {
        BlockData d = sapling.clone();
        Material here = b.getType();
        if (here == Material.WATER && d instanceof Waterlogged w && b.getBlockData() instanceof org.bukkit.block.data.Levelled lv && lv.getLevel() == 0) {
            w.setWaterlogged(true);
        } else if (!here.isAir()) {
            return null;
        }
        if (!d.isSupported(b)) return null;
        if (species.nylium() != null && !b.getRelative(0, -1, 0).getType().name().equals(species.nylium())) return null;
        return d;
    }

    /**
     * A mangrove's trunk stands on its roots, where a propagule can't go. The nearest spot to the trunk
     * where one can, within ten blocks across and twelve down (a tall mangrove stands high on its roots), is used instead.
     */
    private static List<List<Pos>> mangroveSpots(World world, List<Pos> base, BlockData propagule) {
        List<Pos> spots = new ArrayList<>();
        Pos c = base.getFirst();
        for (int r = 0; r <= 10; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy = 1; dy >= -12; dy--) spots.add(c.add(dx, dy, dz));
                }
        List<List<Pos>> out = new ArrayList<>();
        for (Pos p : spots) out.add(List.of(p));
        return out;
    }

    /** A block was broken or changed at {@code b}: if a fall landed there, forget it. */
    public void landedBlockGone(Block b) {
        UUID id = landedAt.remove(key(b.getWorld(), pos(b)));
        if (id == null) return;
        Journal.Entry e = landed.get(id);
        if (e == null) return;
        Pos p = pos(b);
        List<Journal.Landed> blocks = new ArrayList<>(e.blocks());
        if (!blocks.removeIf(l -> l.at().equals(p))) return;
        Journal.Entry updated = e.withLanded(e.landedAt(), blocks);
        landed.put(id, updated);
        try {
            journal.write(updated);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Couldn't update the fall journal", ex);
        }
    }

    /** Deletes journals of falls that landed long enough ago for the world to have saved them. */
    public void forgetOldFalls() {
        long cutoff = System.currentTimeMillis() - KEEP_LANDED_MS;
        for (Journal.Entry e : List.copyOf(landed.values())) {
            if (e.landedAt() > cutoff) continue;
            landed.remove(e.id());
            World w = Bukkit.getWorld(e.world());
            if (w != null) for (Journal.Landed b : e.blocks()) landedAt.remove(key(w, b.at()));
            journal.delete(e.id());
        }
        fallGrace.values().removeIf(t -> t < System.currentTimeMillis());
    }

    /** Lands every fall still in the air, at once. Called when the plugin stops. */
    public void finishAll() {
        for (Active a : List.copyOf(active.values())) land(a);
        for (Runnable r : List.copyOf(pendingAfterFall)) {
            pendingAfterFall.remove(r);
            r.run();
        }
    }

    public int activeFalls() {
        return active.size();
    }

    /**
     * After a restart, puts right any fall the journal says wasn't finished, or landed so recently the
     * world may not have saved it. A log is landed again only if it's in neither place: not back at
     * its origin (the removal wasn't saved) and not where it landed.
     */
    public void replay() {
        List<Journal.Entry> entries;
        try {
            entries = journal.load();
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Couldn't read the fall journal", e);
            return;
        }
        for (Journal.Entry e : entries) {
            World world = Bukkit.getWorld(e.world());
            if (world == null) {
                plugin.getLogger().warning("A fall journal names a world that isn't loaded, " + e.world() + "; keeping it for later.");
                continue;
            }
            Set<Pos> missing = new HashSet<>();
            if (!e.landed()) {
                for (Journal.Log l : e.logs()) {
                    world.getChunkAt(l.origin().x() >> 4, l.origin().z() >> 4);
                    Material m = Bukkit.createBlockData(l.data()).getMaterial();
                    if (block(world, l.origin()).getType() != m) missing.add(l.origin()); // else the removal never reached the disk
                }
            } else {
                // Only logs that landed as blocks can be checked. Items and logs given to the player can't.
                for (Journal.Landed b : e.blocks()) {
                    world.getChunkAt(b.at().x() >> 4, b.at().z() >> 4);
                    world.getChunkAt(b.origin().x() >> 4, b.origin().z() >> 4);
                    if (block(world, b.at()).getBlockData().getAsString().equals(b.data())) continue;
                    Material m = Bukkit.createBlockData(b.data()).getMaterial();
                    if (block(world, b.origin()).getType() == m) continue;
                    missing.add(b.origin());
                }
            }
            if (!missing.isEmpty()) {
                plugin.getLogger().info("Finishing a fall the server stopped during: landing " + missing.size() + " log(s) in " + e.world());
                Journal.Entry redo = new Journal.Entry(e.id(), e.world(), e.player(), e.playerName(), e.asItems(), e.minY(),
                    e.landed() ? null : e.sapling(), e.replant(), e.logs(), false, 0, List.of());
                settle(world, redo, e.minY(), null, missing);
            }
            journal.delete(e.id());
        }
    }
}
