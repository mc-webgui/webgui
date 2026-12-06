package land.webgui.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The integrations' settings in server.json, as an operator writes them. */
class IntegrationSettingsTest {

    @TempDir
    Path dir;

    private PaperConfig load(String json) throws Exception {
        Path file = dir.resolve("server.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        PaperConfig config = new PaperConfig(file, Logger.getLogger("test"));
        config.load();
        return config;
    }

    @Test
    void productsAsWritten() throws Exception {
        PaperConfig config = load("""
                {"tokenSecretBase64": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                 "products": {
                   "vip_kit": {"price": 500, "name": "VIP kit", "permission": " shop.vip ",
                               "commands": ["kit vip {player_name}", " ", "/say thanks"]},
                   "free_map": {"price": 0, "commands": ["give {player_name} map"]}
                 }}
                """);
        assertEquals(List.of("vip_kit", "free_map"), List.copyOf(config.products().keySet()));
        PaperConfig.Product vip = config.products().get("vip_kit");
        assertEquals(500, vip.price);
        assertEquals("shop.vip", vip.permission);
        assertEquals(List.of("kit vip {player_name}", "/say thanks"), vip.commands);
        assertEquals("", config.products().get("free_map").name);
    }

    @Test
    void aNegativePriceKeepsThePreviousSettings() throws Exception {
        PaperConfig config = load("""
                {"tokenSecretBase64": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                 "products": {"ok": {"price": 1}}}
                """);
        Files.writeString(dir.resolve("server.json"), """
                {"tokenSecretBase64": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                 "products": {"bad": {"price": -5}}}
                """, StandardCharsets.UTF_8);
        config.load();
        assertEquals(List.of("ok"), List.copyOf(config.products().keySet()));
    }

    @Test
    void integrationDefaults() throws Exception {
        PaperConfig config = load("{\"tokenSecretBase64\": \"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=\"}");
        assertEquals("webgui://login.html", config.loginPageUrl());
        assertTrue(config.proxyServers().isEmpty());
        assertTrue(config.products().isEmpty());
        assertTrue(config.pageMetaKeys().isEmpty());
    }

    @Test
    void proxyServersAPageMaySendTo() {
        assertTrue(ProxyRequests.allowed(List.of("lobby", "Survival"), "survival"));
        assertFalse(ProxyRequests.allowed(List.of("lobby"), "survival"));
        assertTrue(ProxyRequests.allowed(List.of("*"), "anything"));
        assertFalse(ProxyRequests.allowed(List.of("*"), " "));
        assertFalse(ProxyRequests.allowed(List.of(), "lobby"));
    }
}
