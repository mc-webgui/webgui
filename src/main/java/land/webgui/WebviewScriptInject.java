package land.webgui;

public final class WebviewScriptInject {
    private static final com.google.gson.Gson GSON = new com.google.gson.Gson();

    private WebviewScriptInject() {}

    /**
     * The bridge a page talks to the game through.
     *
     * Every definition is guarded, and nothing here touches the DOM, so this can run
     * before the document's own scripts and again after them without doing any harm —
     * which it has to, because an inline script is parsed and run long before a page
     * finishes loading.
     *
     * @param assetsBase where the server's own pages are served from, or empty when the
     *                   server ships none
     */
    /**
     * The bridge for a page on a screen in the world: the same as any page's, plus which
     * screen it is on.
     *
     * @param screenJson {@code {"id":..,"width":..,"height":..}}, width and height in blocks
     */
    public static String screenBridgeSetup(String assetsBase, String screenJson) {
        return bridgeSetup(assetsBase, false) + """
                (function () {
                  // The screen in the world this page is on. Present only there, so a page
                  // can tell a wall display from a window the player opened.
                  window.webgui.screen = %s;
                })();
                """.formatted(screenJson);
    }

    public static String bridgeSetup(String assetsBase, boolean hudMode) {
        return bridgeSetup(assetsBase, hudMode, hudMode ? land.webgui.protocol.Protocol.MAIN_HUD_LAYER : null);
    }

    /**
     * @param hudLayer the HUD layer the page is in, {@code main} or a named one; null for a page
     *                 that is not a HUD
     */
    public static String bridgeSetup(String assetsBase, boolean hudMode, String hudLayer) {
        // Encoded rather than interpolated: it is a URL built at runtime, and a quote in
        // it would turn this whole script into a syntax error at the worst moment.
        String base = GSON.toJson(assetsBase == null ? "" : assetsBase);
        String gameAssets = GSON.toJson(WebGUIAssetServer.gameAssetsBase());
        String gameFont = GSON.toJson(WebGUIAssetServer.gameFontStylesheet());
        return """
                (function () {
                  if (typeof window.webgui === 'undefined') window.webgui = {};
                  // Where this server's own files live, so a page can build a URL to one
                  // without knowing which port the local page server ended up on.
                  window.webgui.assetsBase = %s;
                  // Whether this page is the HUD overlay rather than a full screen. A HUD
                  // is sized for glanceable content, so a page worth writing for both
                  // needs to know which one it is in. The first injection into a document
                  // knows which browser it is in; a later one, from the page server, can only
                  // guess, so it does not overwrite it.
                  if (typeof window.webgui.isHud !== 'boolean') window.webgui.isHud = %s;
                  // Which HUD layer: "main", or the name the server gave it. Null outside a HUD.
                  if (!('hudLayer' in window.webgui)) window.webgui.hudLayer = %s;
                  // The game's own resources, as the player's resource packs have them:
                  // gameAssets + 'minecraft/textures/item/diamond.png'.
                  window.webgui.gameAssets = %s;
                  // A stylesheet declaring the game's own font as "Minecraft":
                  // <link rel="stylesheet" href="..."> and font-family: Minecraft.
                  window.webgui.gameFont = %s;""".formatted(base, hudMode, GSON.toJson(hudLayer), gameAssets, gameFont) + """

                  // webgui://whatever.html, as a link a page can actually click.
                  //
                  // The scheme is this mod's shorthand for "a file this server ships"; the
                  // browser knows nothing about it, so written in an href it would simply
                  // fail to navigate. Resolved here to the address the local page server
                  // ended up on, which a page cannot know by itself — the port is chosen at
                  // runtime and the path carries a per-session token.
                  if (typeof window.webgui.resolve !== 'function') {
                    window.webgui.resolve = function (url) {
                      if (typeof url !== 'string') return url;
                      var trimmed = url.trim();
                      if (!/^webgui:[/][/]/i.test(trimmed)) return trimmed;
                      var base = window.webgui.assetsBase || '';
                      if (!base) return trimmed;
                      var rest = trimmed.slice(9);
                      if (rest === '' || rest.charAt(0) === '?') rest = 'index.html' + rest;
                      while (base.charAt(base.length - 1) === '/') base = base.slice(0, -1);
                      return base + '/' + rest;
                    };
                  }
                  // Once, however often this script is injected: it runs before the document's
                  // own scripts and again after them.
                  if (!window.webgui._links) {
                    window.webgui._links = true;
                    document.addEventListener('click', function (ev) {
                      if (ev.defaultPrevented || ev.button !== 0 || ev.metaKey || ev.ctrlKey) return;
                      var node = ev.target;
                      while (node && node.nodeType === 1 && node.tagName !== 'A') node = node.parentNode;
                      if (!node || node.nodeType !== 1) return;
                      var href = node.getAttribute('href');
                      if (!href || !/^webgui:[/][/]/i.test(href)) return;
                      var resolved = window.webgui.resolve(href);
                      if (resolved === href) return;
                      ev.preventDefault();
                      window.location.href = resolved;
                    }, true);
                  }
                  if (typeof window.webgui.postToGame !== 'function') {
                    window.webgui.postToGame = function (payload) {
                      var msg = typeof payload === 'string' ? payload : JSON.stringify(payload);
                      if (typeof window.cefQuery !== 'function') {
                        console.warn('[webgui] cefQuery unavailable');
                        return;
                      }
                      window.cefQuery({
                        request: msg,
                        persistent: false,
                        onSuccess: function () {},
                        onFailure: function (code, err) { console.error('[webgui]', code, err); }
                      });
                    };
                  }
                  if (typeof window.webgui.closeGui !== 'function') {
                    window.webgui.closeGui = function () {
                      window.webgui.postToGame({ channel: 'close' });
                    };
                  }
                  if (typeof window.webgui.showToast !== 'function') {
                    // A toast of the game's own, which outlives this page.
                    window.webgui.showToast = function (toast) {
                      var t = toast || {};
                      window.webgui.postToGame({ channel: 'toast', title: t.title,
                        description: t.description, icon: t.icon, duration: t.duration });
                    };
                  }
                  if (typeof window.webgui.playSound !== 'function') {
                    // A game sound, under the player's own volume settings.
                    window.webgui.playSound = function (id, opts) {
                      var o = opts || {};
                      window.webgui.postToGame({ channel: 'sound', id: String(id),
                        volume: o.volume, pitch: o.pitch });
                    };
                  }
                  if (typeof window.webgui.hideVanilla !== 'function') {
                    // Vanilla HUD elements this page draws itself, hidden while it is on screen.
                    window.webgui.hideVanilla = function (elements) {
                      window.webgui.postToGame({ channel: 'vanilla', hud: !!window.webgui.isHud,
                        hide: Array.isArray(elements) ? elements.map(String) : [] });
                    };
                  }
                  if (typeof window.webgui.sendChat !== 'function') {
                    // Says something in chat as the player; trusted origins only.
                    window.webgui.sendChat = function (message) {
                      window.webgui.postToGame({ channel: 'chat', message: String(message) });
                    };
                  }
                  if (typeof window.webgui.resolvePlaceholders !== 'function') {
                    // Values of Text Placeholder API placeholders the server chose to share.
                    // Resolves to { 'player:playtime': '3h 12m', ... }; a key the server does
                    // not share comes back as null.
                    window.webgui.resolvePlaceholders = function (keys) {
                      var id = 'p' + Date.now().toString(36) + Math.random().toString(36).slice(2);
                      return new Promise(function (resolve, reject) {
                        var done = false;
                        function onReply(e) {
                          var r = e.detail || {};
                          if (r.id !== id) return;
                          done = true;
                          window.removeEventListener('webgui:webgui:placeholders', onReply);
                          if (r.error) reject(new Error(r.error)); else resolve(r.values || {});
                        }
                        window.addEventListener('webgui:webgui:placeholders', onReply);
                        window.webgui.postToGame({ channel: 'webgui:placeholders', id: id, keys: keys || [] });
                        setTimeout(function () {
                          if (done) return;
                          window.removeEventListener('webgui:webgui:placeholders', onReply);
                          reject(new Error('no answer from the server'));
                        }, 5000);
                      });
                    };
                  }
                  if (typeof window.webgui.registerHotkey !== 'function') {
                    // A key the HUD page hears while the player plays: webgui:hotkey when it
                    // goes down, webgui:hotkeyup when it comes up, both with { id }. Resolves
                    // to false when the key was not given: unknown, already the game's, page
                    // hotkeys switched off, or this page is not the HUD.
                    window.webgui.registerHotkey = function (spec) {
                      var s = spec || {};
                      return new Promise(function (resolve) {
                        if (typeof window.cefQuery !== 'function') { resolve(false); return; }
                        window.cefQuery({
                          request: JSON.stringify({ channel: 'hotkey', op: 'register', id: String(s.id),
                            key: String(s.key), description: s.description == null ? undefined : String(s.description) }),
                          persistent: false,
                          onSuccess: function (answer) { resolve(answer === 'true'); },
                          onFailure: function () { resolve(false); }
                        });
                      });
                    };
                    window.webgui.unregisterHotkey = function (id) {
                      window.webgui.postToGame({ channel: 'hotkey', op: 'unregister', id: String(id) });
                    };
                  }
                  if (typeof window.webgui.respawn !== 'function') {
                    window.webgui.respawn = function () {
                      window.webgui.postToGame({ channel: 'respawn' });
                    };
                  }
                  if (typeof window.webgui.on !== 'function') {
                    window.webgui._hs = window.webgui._hs || {};
                    window.webgui.on = function (name, fn) {
                      var wrapped = function (e) { fn(e.detail); };
                      (window.webgui._hs[name] = window.webgui._hs[name] || []).push({ f: fn, w: wrapped });
                      window.addEventListener('webgui:' + name, wrapped);
                    };
                    window.webgui.off = function (name, fn) {
                      var arr = window.webgui._hs[name];
                      if (!arr) return;
                      for (var i = arr.length - 1; i >= 0; i--) {
                        if (arr[i].f === fn) {
                          window.removeEventListener('webgui:' + name, arr[i].w);
                          arr.splice(i, 1);
                          break;
                        }
                      }
                    };
                  }
                })();
                """;
    }
}
