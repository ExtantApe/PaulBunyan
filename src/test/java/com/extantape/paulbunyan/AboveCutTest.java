package com.extantape.paulbunyan;

import com.extantape.paulbunyan.tree.Pos;
import com.extantape.paulbunyan.tree.Species;
import com.extantape.paulbunyan.tree.Tree;
import com.extantape.paulbunyan.regrow.Regrowth;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Wherever you chop, everything below the cut stays standing as a stump, and everything from the cut up falls. */
class AboveCutTest {
    @Test void choppingHigherLeavesAStump() {
        List<Pos> logs = new ArrayList<>();
        for (int y = 64; y <= 70; y++) logs.add(new Pos(0, y, 0));
        List<Pos> leaves = List.of(new Pos(1, 66, 0), new Pos(1, 70, 0));
        Tree whole = new Tree(Species.OAK, logs, leaves, List.of(new Pos(0, 64, 0)), 64, 0);
        Tree falling = Feller.aboveCut(whole, 67);
        assertEquals(4, falling.logs().size());
        assertEquals(List.of(new Pos(0, 67, 0)), falling.base());
        assertEquals(67, falling.minY());
        assertEquals(List.of(new Pos(1, 70, 0)), falling.leaves());
        assertTrue(Feller.leavesStump(whole, 67));
    }

    @Test void highCutKeepsOnlyTheLogsBelowABend() {
        Pos root = new Pos(0, 64, 0);
        Pos belowBend = root.above();
        Pos elbow = belowBend.above();
        Pos cut = elbow.add(1, 0, 0);
        Pos crown = cut.above();
        Tree whole = new Tree(Species.OAK, List.of(root, belowBend, elbow, cut, crown),
            List.of(crown.above()), List.of(root), root.y(), 0);

        Tree falling = Feller.aboveCut(whole, cut.y());
        assertEquals(List.of(elbow, cut, crown), falling.logs());
        assertEquals(List.of(elbow, cut), falling.base());
        assertTrue(Feller.leavesStump(whole, cut.y()));
    }

    @Test void highCutRegistersStumpBelowASidewaysBend(@TempDir Path folder) throws Exception {
        Pos root = new Pos(0, 64, 0);
        Pos top = root.above();
        Pos cut = top.add(1, 1, 0);
        Tree whole = new Tree(Species.OAK, List.of(root, top, cut, cut.above()),
            List.of(), List.of(root), root.y(), 0);
        Block air = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[]{Block.class},
            (proxy, method, args) -> Material.AIR);
        Block oak = (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[]{Block.class},
            (proxy, method, args) -> Material.OAK_LOG);
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getName" -> "testworld";
                case "getGameTime" -> 0L;
                case "getBlockAt" -> new Pos((int) args[0], (int) args[1], (int) args[2]).equals(top) ? oak : air;
                default -> throw new AssertionError(method.getName());
            });
        var log = Logger.getAnonymousLogger();
        Settings settings = Settings.read(new YamlConfiguration(), log);
        Regrowth regrowth = new Regrowth(folder, log, null, () -> settings, null, null);
        Feller feller = new Feller(null, settings, null, null, null, null, null, regrowth);
        var stumpLeft = Feller.class.getDeclaredMethod("stumpLeft", World.class, Tree.class, Tree.class);
        stumpLeft.setAccessible(true);
        stumpLeft.invoke(feller, world, whole, Feller.aboveCut(whole, cut.y()));
        regrowth.flush();
        Path saved = folder.resolve("regrowth.txt");
        assertTrue(Files.exists(saved), "The standing stump was not saved for regrowth");
        assertTrue(Files.readString(saved).contains("0,65,0"));
    }

    @Test void choppingAtTheGroundFellsTheWholeTree() {
        List<Pos> logs = List.of(new Pos(0, 64, 0), new Pos(0, 65, 0));
        Tree whole = new Tree(Species.OAK, logs, List.of(), List.of(new Pos(0, 64, 0)), 64, 0);
        assertSame(whole, Feller.aboveCut(whole, 64));
        assertFalse(Feller.leavesStump(whole, 64));
    }
}
