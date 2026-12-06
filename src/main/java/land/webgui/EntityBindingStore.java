package land.webgui;

import land.webgui.server.EntityBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class EntityBindingStore {
    private static final String FILE = "entity_bindings.json";
    private static final Map<UUID, EntityBinding> bindings = new ConcurrentHashMap<>();

    private EntityBindingStore() {}

    // DTO for JSON serialization
    private static class BindingsFile {
        List<BindingEntry> bindings = new ArrayList<>();
    }

    private static class BindingEntry {
        String entityUuid;
        String urlTemplate;
        boolean cancelInteraction;
    }

    public static void bind(UUID entityUuid, EntityBinding binding) {
        bindings.put(entityUuid, binding);
        save();
    }

    public static boolean unbind(UUID entityUuid) {
        boolean removed = bindings.remove(entityUuid) != null;
        if (removed) save();
        return removed;
    }

    public static Optional<EntityBinding> get(UUID entityUuid) {
        return Optional.ofNullable(bindings.get(entityUuid));
    }

    public static int size() {
        return bindings.size();
    }

    public static void load() {
        bindings.clear();
        BindingsFile file = BindingFiles.read(FILE, BindingsFile.class);
        if (file == null || file.bindings == null) return;
        for (BindingEntry e : file.bindings) {
            if (e == null || e.entityUuid == null || e.urlTemplate == null) continue;
            try {
                bindings.put(UUID.fromString(e.entityUuid), new EntityBinding(e.urlTemplate, e.cancelInteraction));
            } catch (IllegalArgumentException ignored) {
                WebGUIMod.LOGGER.warn("webgui: skipping invalid entity UUID in {}: {}", FILE, e.entityUuid);
            }
        }
        WebGUIMod.LOGGER.info("webgui: loaded {} entity binding(s) from {}", bindings.size(), FILE);
    }

    private static void save() {
        BindingsFile file = new BindingsFile();
        for (Map.Entry<UUID, EntityBinding> entry : bindings.entrySet()) {
            BindingEntry e = new BindingEntry();
            e.entityUuid = entry.getKey().toString();
            e.urlTemplate = entry.getValue().urlTemplate();
            e.cancelInteraction = entry.getValue().cancelInteraction();
            file.bindings.add(e);
        }
        BindingFiles.write(FILE, file);
    }
}
