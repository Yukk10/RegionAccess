package dev.yukio.regionaccess.region;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import dev.yukio.regionaccess.storage.RegionData;
import dev.yukio.regionaccess.storage.RegionDataStore;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Сравнивает снимки WorldGuard, где нет события создания региона или поля с датой. */
public final class RegionCreationDates implements Runnable {

    private record Snapshot(RegionManager manager, Set<String> ids) {}

    private final RegionDataStore store;
    private final Map<String, Snapshot> snapshots = new HashMap<>();

    public RegionCreationDates(RegionDataStore store) {
        this.store = store;
    }

    @Override
    public void run() {
        var container = WorldGuard.getInstance().getPlatform().getRegionContainer();
        Set<String> loadedWorlds = new HashSet<>();
        boolean changed = false;
        for (World world : Bukkit.getWorlds()) {
            RegionManager manager = container.get(BukkitAdapter.adapt(world));
            if (manager != null) {
                loadedWorlds.add(world.getName());
                changed |= update(world.getName(), manager);
            }
        }
        snapshots.keySet().retainAll(loadedWorlds);
        if (changed) {
            store.save();
        }
    }

    public LocalDate get(World world, String regionId) {
        var container = WorldGuard.getInstance().getPlatform().getRegionContainer();
        RegionManager manager = container.get(BukkitAdapter.adapt(world));
        Snapshot previous = snapshots.get(world.getName());
        if (manager != null && (previous == null || previous.manager() != manager
                || !previous.ids().contains(regionId)) && update(world.getName(), manager)) {
            store.save();
        }
        RegionData data = store.get(world.getName(), regionId);
        return data == null ? null : data.creationDate();
    }

    private boolean update(String world, RegionManager manager) {
        Set<String> ids = manager.getRegions().keySet();
        Snapshot previous = snapshots.put(world, new Snapshot(manager, ids));
        if (previous != null && previous.manager() == manager && previous.ids().equals(ids)) {
            return false;
        }

        boolean changed = store.clearDatesForMissingRegions(world, ids);
        // При первом чтении менеджера дата уже существующих регионов неизвестна.
        if (previous == null || previous.manager() != manager) {
            return changed;
        }

        LocalDate today = LocalDate.now();
        for (String id : ids) {
            if (!previous.ids().contains(id)) {
                store.getOrCreate(world, id).setCreationDate(today);
                changed = true;
            }
        }
        return changed;
    }
}
