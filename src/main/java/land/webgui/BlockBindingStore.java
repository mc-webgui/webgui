package land.webgui;

import land.webgui.server.BlockLocation;
import land.webgui.server.EntityBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pages bound to blocks: which page a right click on a given block opens.
 *
 * <p>Keyed by dimension and position, not by the block that stands there. A lectern that is
 * broken and placed again is still the rules board, and one that is moved is not.
 */
public final class BlockBindingStore {
    private static final String FILE = "block_bindings.json";
    private static final Map<BlockLocation, EntityBinding> bindings = new ConcurrentHashMap<>();

    private BlockBindingStore() {}

    private static class BindingsFile {
        List<BindingEntry> bindings = new ArrayList<>();
    }

    private static class BindingEntry {
        String dimension;
        int x;
        int y;
        int z;
        String urlTemplate;
        boolean cancelInteraction;
    }

    public static void bind(BlockLocation at, EntityBinding binding) {
        bindings.put(at, binding);
        save();
    }

    public static boolean unbind(BlockLocation at) {
        boolean removed = bindings.remove(at) != null;
        if (removed) save();
        return removed;
    }

    public static Optional<EntityBinding> get(BlockLocation at) {
        return Optional.ofNullable(bindings.get(at));
    }

    public static int size() {
        return bindings.size();
    }

    public static void load() {
        bindings.clear();
        BindingsFile file = BindingFiles.read(FILE, BindingsFile.class);
        if (file == null || file.bindings == null) return;
        for (BindingEntry e : file.bindings) {
            if (e == null || e.dimension == null || e.dimension.isBlank() || e.urlTemplate == null) continue;
            bindings.put(new BlockLocation(e.dimension, e.x, e.y, e.z), new EntityBinding(e.urlTemplate, e.cancelInteraction));
        }
        WebGUIMod.LOGGER.info("webgui: loaded {} block binding(s) from {}", bindings.size(), FILE);
    }

    private static void save() {
        BindingsFile file = new BindingsFile();
        for (Map.Entry<BlockLocation, EntityBinding> entry : bindings.entrySet()) {
            BindingEntry e = new BindingEntry();
            e.dimension = entry.getKey().dimension();
            e.x = entry.getKey().x();
            e.y = entry.getKey().y();
            e.z = entry.getKey().z();
            e.urlTemplate = entry.getValue().urlTemplate();
            e.cancelInteraction = entry.getValue().cancelInteraction();
            file.bindings.add(e);
        }
        BindingFiles.write(FILE, file);
    }
}
