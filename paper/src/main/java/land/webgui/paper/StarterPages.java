package land.webgui.paper;

/**
 * The pages a fresh server starts with, so the first thing an operator sees is a page that
 * works and tells them where it lives, rather than an empty folder.
 */
final class StarterPages {

    private StarterPages() {
    }

    static final String INDEX = """
            <!doctype html>
            <meta charset="utf-8">
            <title>WebGUI</title>
            <style>
              body { margin:0; height:100vh; display:grid; place-items:center;
                     font-family: system-ui, sans-serif; background:#111318; color:#e8e8ea; }
              code { background:#1e2129; padding:2px 6px; border-radius:5px; }
            </style>
            <div>
              <h1>It works.</h1>
              <p>This page came from <code>plugins/WebGUI/web/index.html</code> on the server.</p>
              <p><code>mainMenuUrl</code> already points here. Edit this file and run <code>/webgui reload</code>.</p>
              <p id="who"></p>
            </div>
            <script>
              addEventListener('webgui:client', e => {
                document.getElementById('who').textContent = 'Hello, ' + e.detail.username + '.';
              });
            </script>
            """;

    // An overlay, not a screen: it is drawn over the world, so it paints no background of its
    // own and keeps to a corner. A background on html or body would hide the game.
    static final String HUD = """
            <!doctype html>
            <meta charset="utf-8">
            <title>WebGUI HUD</title>
            <style>
              html, body { margin:0; background:transparent;
                           font-family: system-ui, -apple-system, "Segoe UI", sans-serif; }
              .card { position:fixed; top:10px; left:10px; max-width:330px;
                      background:rgba(17,19,24,.72); color:#e8e8ea;
                      border:1px solid rgba(255,255,255,.12); border-radius:8px;
                      padding:10px 12px; font-size:13px; line-height:1.6; }
              .card b { display:block; margin-bottom:4px; }
              .dim { color:#99a1b3; }
              a { color:#7aa2f7; }
              kbd { background:#1e2129; border:1px solid rgba(255,255,255,.18);
                    border-radius:4px; padding:1px 5px; font-size:12px;
                    font-family: ui-monospace, Consolas, monospace; }
              code { color:#99a1b3; font-family: ui-monospace, Consolas, monospace; }
            </style>
            <div class="card">
              <b>WebGUI</b>
              <div><kbd>F6</kbd> main menu &middot; <kbd>`</kbd> interact with this overlay
                   &middot; <kbd>F12</kbd> developer tools</div>
              <div class="dim" style="margin-top:6px">
                This overlay is <code>plugins/WebGUI/web/hud.html</code> on the server.
                Guides at <a href="https://webgui.space">webgui.space</a>.
              </div>
            </div>
            """;
}
