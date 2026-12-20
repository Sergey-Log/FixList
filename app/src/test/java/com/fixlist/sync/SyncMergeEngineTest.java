package com.fixlist.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.fixlist.sync.SyncMergeEngine.Action;
import com.fixlist.sync.SyncMergeEngine.MergeDecision;
import com.fixlist.sync.SyncMergeEngine.Movement;
import com.fixlist.sync.SyncMergeEngine.StockMergeResult;
import com.fixlist.sync.SyncMergeEngine.Versioned;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SyncMergeEngineTest {

    @Test
    public void newerLocalWinsOverOlderRemote() {
        MergeDecision<String> d = SyncMergeEngine.mergeOne(
                "u1",
                new Versioned<>("u1", 200L, "local"),
                new Versioned<>("u1", 100L, "remote"),
                null, null
        );
        assertEquals(Action.USE_LOCAL, d.action);
        assertEquals("local", d.winner);
        assertNull(d.effectiveDeletedAt);
    }

    @Test
    public void newerRemoteWinsOverOlderLocal() {
        MergeDecision<String> d = SyncMergeEngine.mergeOne(
                "u1",
                new Versioned<>("u1", 100L, "local"),
                new Versioned<>("u1", 250L, "remote"),
                null, null
        );
        assertEquals(Action.USE_REMOTE, d.action);
        assertEquals("remote", d.winner);
    }

    @Test
    public void tieOnUpdatedAtConvergesDeterministicallyToRemote() {
        MergeDecision<String> d = SyncMergeEngine.mergeOne(
                "u1",
                new Versioned<>("u1", 500L, "local"),
                new Versioned<>("u1", 500L, "remote"),
                null, null
        );
        assertEquals(Action.USE_REMOTE, d.action);
        assertEquals("remote", d.winner);
    }

    @Test
    public void remoteTombstoneNewerThanLocalRecordDeletesRecord() {
        MergeDecision<String> d = SyncMergeEngine.mergeOne(
                "u1",
                new Versioned<>("u1", 100L, "local"),
                null,
                null, 200L
        );
        assertEquals(Action.DELETE, d.action);
        assertNull(d.winner);
        assertEquals(Long.valueOf(200L), d.effectiveDeletedAt);
    }

    @Test
    public void localTombstoneNewerThanRemoteRecordDeletesRecord() {
        MergeDecision<String> d = SyncMergeEngine.mergeOne(
                "u1",
                null,
                new Versioned<>("u1", 100L, "remote"),
                150L, null
        );
        assertEquals(Action.DELETE, d.action);
        assertEquals(Long.valueOf(150L), d.effectiveDeletedAt);
    }

    @Test
    public void newerUpdateAfterTombstoneWins() {
        MergeDecision<String> d = SyncMergeEngine.mergeOne(
                "u1",
                new Versioned<>("u1", 300L, "restored"),
                null,
                null, 200L
        );
        assertEquals(Action.USE_LOCAL, d.action);
        assertEquals("restored", d.winner);
        assertNull(d.effectiveDeletedAt);
    }

    @Test
    public void collectionMergeCombinesLocalNewRemoteNewAndDeletions() {
        Map<String, Versioned<String>> local = new LinkedHashMap<>();
        local.put("only-local", new Versioned<>("only-local", 10L, "L"));
        local.put("both", new Versioned<>("both", 10L, "L-old"));
        local.put("del-remote", new Versioned<>("del-remote", 10L, "L-del"));

        Map<String, Versioned<String>> remote = new LinkedHashMap<>();
        remote.put("both", new Versioned<>("both", 20L, "R-new"));
        remote.put("only-remote", new Versioned<>("only-remote", 15L, "R"));

        Map<String, Long> localTombs = Collections.emptyMap();
        Map<String, Long> remoteTombs = Collections.singletonMap("del-remote", 50L);

        List<MergeDecision<String>> decisions = SyncMergeEngine.mergeCollection(local, remote, localTombs, remoteTombs);
        Map<String, MergeDecision<String>> byId = new HashMap<>();
        for (MergeDecision<String> d : decisions) byId.put(d.uuid, d);

        assertEquals(4, decisions.size());
        assertEquals(Action.USE_LOCAL, byId.get("only-local").action);
        assertEquals(Action.USE_REMOTE, byId.get("both").action);
        assertEquals("R-new", byId.get("both").winner);
        assertEquals(Action.DELETE, byId.get("del-remote").action);
        assertEquals(Action.USE_REMOTE, byId.get("only-remote").action);
    }

    @Test
    public void twoDevicesOfflineStockMovementsConvergeAndAreIdempotent() {
        // Оба телефона стартовали с остатком 10.
        // Телефон 1 списал -2 (m1) -> локально 8. Телефон 2 списал -3 (m2) -> локально 7.
        Movement m1 = new Movement("m1", "part-A", -2);
        Movement m2 = new Movement("m2", "part-A", -3);
        List<Movement> cloudMovements = Arrays.asList(m1, m2);

        // Телефон 1 синхронизируется: знает m1, получает m2 -> 8 - 3 = 5
        Set<String> phone1Known = new HashSet<>(Collections.singletonList("m1"));
        StockMergeResult p1 = SyncMergeEngine.applyUnseenStockMovements(8, phone1Known, cloudMovements);
        assertEquals(5, p1.newQuantity);
        assertEquals(-3, p1.appliedDelta);
        assertEquals(1, p1.unseenMovements.size());
        assertEquals("m2", p1.unseenMovements.get(0).uuid);

        // Телефон 2 синхронизируется: знает m2, получает m1 -> 7 - 2 = 5
        Set<String> phone2Known = new HashSet<>(Collections.singletonList("m2"));
        StockMergeResult p2 = SyncMergeEngine.applyUnseenStockMovements(7, phone2Known, cloudMovements);
        assertEquals(5, p2.newQuantity);
        assertEquals(-2, p2.appliedDelta);

        // Повторная синхронизация на телефоне 1 (знает уже m1 и m2): остаток не меняется!
        phone1Known.add("m2");
        StockMergeResult p1Repeat = SyncMergeEngine.applyUnseenStockMovements(p1.newQuantity, phone1Known, cloudMovements);
        assertEquals(5, p1Repeat.newQuantity);
        assertEquals(0, p1Repeat.appliedDelta);
        assertEquals(0, p1Repeat.unseenMovements.size());
    }

    @Test
    public void stockMovementsNeverProduceNegativeQuantity() {
        StockMergeResult res = SyncMergeEngine.applyUnseenStockMovements(
                2,
                Collections.emptySet(),
                Collections.singletonList(new Movement("m1", "part-A", -5))
        );
        assertEquals(0, res.newQuantity);
    }

    @Test
    public void appendOnlyMergeDeduplicatesByUuid() {
        Map<String, String> local = new LinkedHashMap<>();
        local.put("h1", "event1");
        local.put("h2", "event2");
        Map<String, String> remote = new LinkedHashMap<>();
        remote.put("h2", "event2-dup");
        remote.put("h3", "event3");

        Map<String, String> merged = SyncMergeEngine.mergeAppendOnly(local, remote);
        assertEquals(3, merged.size());
        assertEquals("event1", merged.get("h1"));
        assertEquals("event2", merged.get("h2"));
        assertEquals("event3", merged.get("h3"));
    }
}
