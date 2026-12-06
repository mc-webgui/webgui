package land.webgui.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code webgui:economy}: the player's balance, and the products in {@code server.json} a page may
 * sell, through Vault.
 *
 * <p>The page only names a product. Its price, who may buy it and what buying it does are the
 * server's, so a page cannot charge less or hand out anything that is not listed. Taking the money
 * and running the commands happen here, on the main thread, one purchase after another.
 */
final class EconomyRequests implements PageRequests.Handler {

    static final String CHANNEL = "webgui:economy";

    private final WebGUIPaper plugin;

    EconomyRequests(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    @Override
    public void handle(Player player, JsonObject request, Consumer<JsonObject> reply) {
        Vault.Bank bank = Vault.bank();
        if (bank == null) {
            reply.accept(PageRequests.error("economy_unavailable"));
            return;
        }
        String op = PageRequests.string(request, "op");
        if ("products".equals(op)) {
            reply.accept(products(player, bank));
        } else if ("buy".equals(op)) {
            reply.accept(buy(player, bank, PageRequests.string(request, "product")));
        } else {
            reply.accept(balance(player, bank, PageRequests.ok()));
        }
    }

    private JsonObject products(Player player, Vault.Bank bank) {
        JsonArray list = new JsonArray();
        for (Map.Entry<String, PaperConfig.Product> e : plugin.config().products().entrySet()) {
            PaperConfig.Product p = e.getValue();
            JsonObject o = new JsonObject();
            o.addProperty("id", e.getKey());
            o.addProperty("name", p.name.isEmpty() ? e.getKey() : p.name);
            o.addProperty("description", p.description);
            o.addProperty("price", p.price);
            o.addProperty("formatted", bank.format(p.price));
            o.addProperty("allowed", p.permission.isEmpty() || player.hasPermission(p.permission));
            list.add(o);
        }
        JsonObject out = balance(player, bank, PageRequests.ok());
        out.add("products", list);
        return out;
    }

    private JsonObject buy(Player player, Vault.Bank bank, String id) {
        PaperConfig.Product product = id == null ? null : plugin.config().products().get(id);
        if (product == null) {
            return PageRequests.error("unknown_product");
        }
        if (!product.permission.isEmpty() && !player.hasPermission(product.permission)) {
            return PageRequests.error("no_permission");
        }
        if (!bank.has(player, product.price)) {
            return balance(player, bank, PageRequests.error("insufficient_funds"));
        }
        // A command no plugin provides would take the money and give nothing: refuse before paying.
        for (String command : product.commands) {
            String label = label(command);
            if (Bukkit.getCommandMap().getCommand(label) == null) {
                plugin.getLogger().warning("Product " + id + " runs /" + label + ", which no plugin provides; nothing was sold");
                return balance(player, bank, PageRequests.error("delivery_failed"));
            }
        }
        // A free product takes nothing: some economies refuse a withdrawal of zero.
        String failed = product.price > 0 ? bank.withdraw(player, product.price) : null;
        if (failed != null) {
            plugin.getLogger().warning("Could not take " + bank.format(product.price) + " from " + player.getName()
                    + " for " + id + ": " + failed);
            return balance(player, bank, PageRequests.error("payment_failed"));
        }
        int ran = 0;
        try {
            for (String command : product.commands) {
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), fill(player, command))) {
                    throw new IllegalStateException("/" + label(command) + " was not run");
                }
                ran++;
            }
        } catch (RuntimeException e) {
            if (ran == 0) {
                // Paid for and nothing delivered: the money goes back, and the operator hears why.
                if (product.price > 0) {
                    bank.deposit(player, product.price);
                }
                plugin.getLogger().warning("Refunded " + player.getName() + " for " + id + ": a command failed: " + e);
                return balance(player, bank, PageRequests.error("delivery_failed"));
            }
            // Part of it was delivered, and giving the money back would let it be bought again
            // for free: the purchase stands, and the operator has to finish it.
            plugin.getLogger().severe(player.getName() + " paid " + bank.format(product.price) + " for " + id
                    + " but only " + ran + " of its " + product.commands.size() + " commands ran: " + e
                    + ". Deliver the rest by hand.");
            JsonObject partial = balance(player, bank, PageRequests.error("delivery_failed"));
            partial.addProperty("partial", true);
            return partial;
        }
        plugin.getLogger().info(player.getName() + " bought " + id + " for " + bank.format(product.price));
        JsonObject out = balance(player, bank, PageRequests.ok());
        out.addProperty("product", id);
        // Any other page of the player's showing the balance hears it changed.
        JsonObject push = balance(player, bank, new JsonObject());
        push.addProperty("op", "balance");
        plugin.pages().emit(player, CHANNEL, push.toString());
        return out;
    }

    /** The command's name, as the command map knows it: the first word, without a slash. */
    static String label(String command) {
        String c = command.strip();
        if (c.startsWith("/")) {
            c = c.substring(1);
        }
        int space = c.indexOf(' ');
        return (space < 0 ? c : c.substring(0, space)).toLowerCase(java.util.Locale.ROOT);
    }

    private String fill(Player player, String command) {
        String c = command.replace("{player_name}", player.getName())
                .replace("{player_uuid}", player.getUniqueId().toString());
        c = plugin.placeholders().expandText(player, c);
        return c.startsWith("/") ? c.substring(1) : c;
    }

    private static JsonObject balance(Player player, Vault.Bank bank, JsonObject into) {
        double balance = bank.balance(player);
        into.addProperty("balance", balance);
        into.addProperty("formatted", bank.format(balance));
        into.addProperty("currency", bank.currency());
        return into;
    }

    /** The only place Vault's classes are named, so nothing loads them unless it is installed. */
    static final class Vault {
        private Vault() {
        }

        /** The server's economy, or null when Vault has none registered. */
        static Bank bank() {
            if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
                return null;
            }
            return Hook.bank();
        }

        /** What this needs of an economy, so the rest of the class names no Vault type. */
        interface Bank {
            double balance(Player player);

            boolean has(Player player, double amount);

            /** Null when it worked, otherwise why not. */
            String withdraw(Player player, double amount);

            void deposit(Player player, double amount);

            String format(double amount);

            String currency();
        }

        private static final class Hook {
            static Bank bank() {
                var registration = Bukkit.getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
                if (registration == null) {
                    return null;
                }
                net.milkbowl.vault.economy.Economy economy = registration.getProvider();
                return new Bank() {
                    @Override
                    public double balance(Player player) {
                        return economy.getBalance(player);
                    }

                    @Override
                    public boolean has(Player player, double amount) {
                        return economy.has(player, amount);
                    }

                    @Override
                    public String withdraw(Player player, double amount) {
                        var r = economy.withdrawPlayer(player, amount);
                        return r.transactionSuccess() ? null : String.valueOf(r.errorMessage);
                    }

                    @Override
                    public void deposit(Player player, double amount) {
                        economy.depositPlayer(player, amount);
                    }

                    @Override
                    public String format(double amount) {
                        return economy.format(amount);
                    }

                    @Override
                    public String currency() {
                        String plural = economy.currencyNamePlural();
                        return plural == null ? "" : plural;
                    }
                };
            }
        }
    }
}
