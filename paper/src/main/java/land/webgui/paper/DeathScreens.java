package land.webgui.paper;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

/**
 * Reports a player's death to the page that replaces the death screen, in the mod's shape:
 * {@code { cause, deathMessage, hardcore, canRespawn, killer: { type, name, uuid, entityType? } }}.
 *
 * <p>Runs only when {@code deathScreenUrl} is set. Respawning is the client's: the page calls
 * {@code webgui.respawn()} and the mod sends the vanilla respawn request.
 */
final class DeathScreens implements Listener {

    private final WebGUIPaper plugin;

    DeathScreens(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    // Monitor: after every other plugin has had its say about the death message.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        String url = plugin.config().deathScreenUrl();
        if (url.isEmpty()) {
            return;
        }
        Player player = event.getEntity();
        plugin.pages().deathScreen(player, url, describe(event, player).toString());
    }

    private static JsonObject describe(PlayerDeathEvent event, Player player) {
        EntityDamageEvent last = player.getLastDamageCause();
        JsonObject o = new JsonObject();
        o.addProperty("cause", cause(event, last));
        Component message = event.deathMessage();
        o.addProperty("deathMessage", message == null ? "" : PlainTextComponentSerializer.plainText().serialize(message));
        boolean hardcore = player.getWorld().isHardcore();
        o.addProperty("hardcore", hardcore);
        // Hardcore has no respawn button, so the page must not offer one either.
        o.addProperty("canRespawn", !hardcore);
        o.add("killer", killer(last));
        return o;
    }

    /**
     * The game's own id for the kind of death, as the mod reports it ({@code mob}, {@code fall},
     * {@code lava}...). Read from the damage type on servers that expose it (1.20.4 and later),
     * and mapped from Bukkit's cause before that.
     */
    private static String cause(PlayerDeathEvent event, EntityDamageEvent last) {
        try {
            Method source = event.getClass().getMethod("getDamageSource");
            Object damageSource = source.invoke(event);
            Object type = damageSource.getClass().getMethod("getDamageType").invoke(damageSource);
            Object key = type.getClass().getMethod("getTranslationKey").invoke(type);
            if (key instanceof String s && !s.isEmpty()) {
                return s;
            }
        } catch (ReflectiveOperationException | RuntimeException older) {
            // 1.20.1 - 1.20.3: no damage types in the API; fall through to the cause.
        }
        if (last == null) {
            return "generic";
        }
        boolean byPlayer = last instanceof EntityDamageByEntityEvent e && causing(e) instanceof Player;
        return switch (last.getCause().name()) {
            case "ENTITY_ATTACK", "ENTITY_SWEEP_ATTACK" -> byPlayer ? "player" : "mob";
            case "PROJECTILE" -> "arrow";
            case "FALL" -> "fall";
            case "DROWNING" -> "drown";
            case "LAVA" -> "lava";
            case "FIRE" -> "inFire";
            case "FIRE_TICK" -> "onFire";
            case "VOID" -> "outOfWorld";
            case "SUFFOCATION" -> "inWall";
            case "STARVATION" -> "starve";
            case "MAGIC", "POISON" -> "magic";
            case "WITHER" -> "wither";
            case "LIGHTNING" -> "lightningBolt";
            case "BLOCK_EXPLOSION", "ENTITY_EXPLOSION" -> byPlayer ? "explosion.player" : "explosion";
            case "CONTACT" -> "cactus";
            case "FREEZE" -> "freeze";
            case "HOT_FLOOR" -> "hotFloor";
            case "CRAMMING" -> "cramming";
            case "FALLING_BLOCK" -> "fallingBlock";
            case "FLY_INTO_WALL" -> "flyIntoWall";
            case "THORNS" -> "thorns";
            case "DRAGON_BREATH" -> "dragonBreath";
            case "SONIC_BOOM" -> "sonic_boom";
            default -> last.getCause().name().toLowerCase(Locale.ROOT);
        };
    }

    private static JsonObject killer(EntityDamageEvent last) {
        JsonObject k = new JsonObject();
        Entity attacker = last instanceof EntityDamageByEntityEvent e ? causing(e) : null;
        if (attacker == null) {
            // Fell, drowned, burned: no entity to name.
            k.addProperty("type", "environment");
            k.add("name", JsonNull.INSTANCE);
            k.add("uuid", JsonNull.INSTANCE);
            return k;
        }
        boolean isPlayer = attacker instanceof Player;
        k.addProperty("type", isPlayer ? "player" : "mob");
        k.addProperty("name", attacker.getName());
        k.addProperty("uuid", attacker.getUniqueId().toString());
        if (!isPlayer) {
            // The registry id (minecraft:zombie), as on the mod.
            k.addProperty("entityType", attacker.getType().getKey().toString());
        }
        return k;
    }

    /** Whoever is to blame: the shooter of an arrow, not the arrow. */
    private static Entity causing(EntityDamageByEntityEvent e) {
        Entity damager = e.getDamager();
        if (damager instanceof Projectile p && p.getShooter() instanceof Entity shooter) {
            return shooter;
        }
        return damager;
    }
}
