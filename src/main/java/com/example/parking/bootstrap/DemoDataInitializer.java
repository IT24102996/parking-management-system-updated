package com.example.parking.bootstrap;

import com.example.parking.entity.Level;
import com.example.parking.entity.Lot;
import com.example.parking.entity.Slot;
import com.example.parking.repository.LevelRepository;
import com.example.parking.repository.LotRepository;
import com.example.parking.repository.SlotRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class DemoDataInitializer implements CommandLineRunner {

    private final LotRepository lotRepo;
    private final LevelRepository levelRepo;
    private final SlotRepository slotRepo;

    public DemoDataInitializer(LotRepository lotRepo, LevelRepository levelRepo, SlotRepository slotRepo) {
        this.lotRepo = lotRepo;
        this.levelRepo = levelRepo;
        this.slotRepo = slotRepo;
    }

    @Override
    @Transactional
    public void run(String... args) {
        seedLot("Lot A");
        seedLot("Lot B");
        seedLot("Lot C");
    }

    private void seedLot(String lotName) {
        Lot lot = findLotByName(lotName);
        if (lot == null) {
            lot = new Lot();
            setIfExists(lot, "setName", String.class, lotName);
            setIfExists(lot, "setCode", String.class, lotName);
            lot = lotRepo.save(lot);
        }

        for (int i = 1; i <= 3; i++) {
            String levelName = "L" + i;
            Level level = findLevel(lot, levelName);
            if (level == null) {
                level = new Level();
                setIfExists(level, "setName", String.class, levelName);
                setIfExists(level, "setCode", String.class, levelName);
                setIfExists(level, "setLot", Lot.class, lot);
                level = levelRepo.save(level);
            }
            // Seed exactly N slots per (lot,level) without creating duplicates
            ensureSlots(level, lot, 10);
        }
    }

    /**
     * Ensure there are exactly desiredCount slots for (lot, level) using your slotNumber scheme:
     *     {lotName}-{levelName}-S{nn}
     * This method is idempotent: re-running it will not violate unique constraints.
     */
    private void ensureSlots(Level level, Lot lot, int desiredCount) {
        final String levelName = getString(level, "getName", "getCode", "toString");
        final String lotName   = getString(lot, "getName", "getCode", "toString");

        final String prefix = lotName + "-" + levelName + "-S";

        // Find all existing slotNumbers that match this (lot, level) scheme
        Set<Integer> usedIndices = slotRepo.findAll().stream()
                .map(s -> getString(s, "getSlotNumber", "getSlot_number", "getCode", "getName", "toString"))
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(sn -> sn.startsWith(prefix))
                .map(sn -> sn.substring(prefix.length()))   // e.g. "08"
                .map(suf -> {
                    try {
                        // allow leading zeros, blank safety
                        if (suf.isBlank()) return null;
                        return Integer.parseInt(suf.replaceFirst("^0+", ""));
                    } catch (Exception e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(TreeSet::new));

        int have = usedIndices.size();
        int need = Math.max(0, desiredCount - have);
        if (need == 0) return; // already satisfied

        // We will fill missing indices starting from 1 upwards until we reach desiredCount
        int created = 0;
        int runningOrderBase = have; // for grid positions

        for (int n = 1; created < need; n++) {
            if (usedIndices.contains(n)) continue;

            String slotNumber = prefix + String.format("%02d", n);

            // compute a simple grid position for the "new" item order
            int idx = runningOrderBase + created + 1; // 1-based order among existing + new
            int colIndex = (idx - 1) % 5;
            int rowIndex = (idx - 1) / 5;

            Slot slot = new Slot();

            // ---- Strings for level ----
            setIfExists(slot, "setLevel", String.class, levelName);
            setIfExists(slot, "setLevelName", String.class, levelName);
            setIfExists(slot, "setLevelCode", String.class, levelName);

            // ---- Strings for lot ----
            setIfExists(slot, "setLot", String.class, lotName);
            setIfExists(slot, "setLotName", String.class, lotName);

            // ---- Slot number (unique natural key) ----
            setIfExists(slot, "setSlotNumber", String.class, slotNumber);
            setIfExists(slot, "setSlot_number", String.class, slotNumber);

            // ---- Optional relations if mapped ----
            setIfExists(slot, "setLevel", Level.class, level);
            setIfExists(slot, "setLot",   Lot.class, lot);

            // ---- Labels / misc ----
            setIfExists(slot, "setLabel", String.class, slotNumber);
            setIfExists(slot, "setCode",  String.class, slotNumber);
            setIfExists(slot, "setName",  String.class, slotNumber);
            setIfExists(slot, "setNumber", Integer.class, n);

            setIfExists(slot, "setStatus", String.class, "AVAILABLE");
            setIfExists(slot, "setType",   String.class, "CAR");

            // ---- Grid/position fields ----
            setIfExists(slot, "setMapCol", Integer.class, colIndex);
            setIfExists(slot, "setMap_col", Integer.class, colIndex);
            setIfExists(slot, "setMapRow", Integer.class, rowIndex);
            setIfExists(slot, "setMap_row", Integer.class, rowIndex);

            setIfExists(slot, "setColIndex", Integer.class, colIndex);
            setIfExists(slot, "setCol_index", Integer.class, colIndex);
            setIfExists(slot, "setColumnIndex", Integer.class, colIndex);

            setIfExists(slot, "setRowIndex", Integer.class, rowIndex);
            setIfExists(slot, "setRow_index", Integer.class, rowIndex);
            setIfExists(slot, "setLineIndex", Integer.class, rowIndex);

            // Final save guarded by DB unique index; if another seed thread raced, ignore duplicate
            try {
                slotRepo.save(slot);
                created++;
            } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
                // someone inserted it already; treat as created and continue
                created++;
            }
        }
    }

    // ---------- helpers ----------
    private static boolean eq(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    private static Object callGetter(Object obj, String... names) {
        if (obj == null) return null;
        for (String n : names) {
            try {
                Method m = obj.getClass().getMethod(n);
                return m.invoke(obj);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static Long getLong(Object obj, String... getters) {
        Object v = callGetter(obj, getters);
        if (v == null) return null;
        if (v instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(v)); } catch (Exception e) { return null; }
    }

    private static String getString(Object obj, String... getters) {
        Object v = callGetter(obj, getters);
        return v == null ? null : String.valueOf(v);
    }

    private static void setIfExists(Object obj, String method, Class<?> type, Object value) {
        try {
            Method m = obj.getClass().getMethod(method, type);
            m.invoke(obj, value);
        } catch (Exception ignored) {}
    }

    private Lot findLotByName(String name) {
        return lotRepo.findAll().stream()
                .filter(l -> eq(name, getString(l, "getName", "getCode", "toString")))
                .findFirst().orElse(null);
    }

    private Level findLevel(Lot lot, String levelName) {
        Long lotId = getLong(lot, "getId");
        return levelRepo.findAll().stream()
                .filter(v -> {
                    String n = getString(v, "getName", "getCode", "toString");
                    if (!eq(n, levelName)) return false;
                    Long vLotId = getLong(callGetter(v, "getLot"), "getId");
                    return Objects.equals(vLotId, lotId);
                })
                .findFirst().orElse(null);
    }
}
