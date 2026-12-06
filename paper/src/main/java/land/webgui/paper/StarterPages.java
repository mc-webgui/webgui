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

    // The page a player AuthMe has not logged in yet sees instead of the chat prompt. It has no
    // token and may only talk on webgui:auth; everything else waits until AuthMe says they are in.
    static final String LOGIN = """
            <!doctype html>
            <meta charset="utf-8">
            <title>Log in</title>
            <style>
              body { margin:0; height:100vh; display:grid; place-items:center;
                     font-family: system-ui, sans-serif; background:rgba(10,11,15,.88); color:#e8e8ea; }
              form { width:320px; background:#171a21; border:1px solid rgba(255,255,255,.1);
                     border-radius:10px; padding:22px 24px; }
              h1 { font-size:20px; margin:0 0 4px; }
              p { margin:0 0 14px; color:#99a1b3; font-size:13px; }
              label { display:block; font-size:12px; color:#99a1b3; margin:10px 0 4px; }
              input { box-sizing:border-box; width:100%; padding:9px 10px; border-radius:6px;
                      border:1px solid rgba(255,255,255,.16); background:#0f1116; color:#e8e8ea; font-size:14px; }
              button { margin-top:16px; width:100%; padding:10px; border:0; border-radius:6px;
                       background:#4f7cf0; color:#fff; font-size:14px; cursor:pointer; }
              button:disabled { opacity:.6; cursor:default; }
              .error { color:#f7768e; font-size:13px; min-height:18px; margin-top:10px; }
              [hidden] { display:none; }
            </style>
            <form id="form" hidden>
              <h1 id="title">Log in</h1>
              <p id="hint"></p>
              <label for="password">Password</label>
              <input id="password" type="password" autocomplete="current-password" autofocus>
              <div id="confirmRow" hidden>
                <label for="confirm">Repeat the password</label>
                <input id="confirm" type="password" autocomplete="new-password">
              </div>
              <div id="emailRow" hidden>
                <label for="email">Email</label>
                <input id="email" type="email" autocomplete="email">
              </div>
              <button id="submit" type="submit">Log in</button>
              <div class="error" id="error"></div>
            </form>
            <script>
              // Edit freely: this file is plugins/WebGUI/web/login.html on the server.
              const messages = {
                wrong_password: 'Wrong password.',
                invalid_password: 'The password has characters the server does not accept.',
                password_too_short: 'The password is too short.',
                password_too_long: 'The password is too long.',
                email_required: 'Enter your email address.',
                already_logged_in: 'You are already logged in.',
                refused: 'The server did not accept it. Check the chat for why.',
                no_answer: 'The server did not answer.'
              };
              let status = null, counter = 0;
              const $ = id => document.getElementById(id);
              function ask(data) {
                const id = 'a' + Date.now() + (counter++);
                return new Promise(resolve => {
                  const done = e => {
                    if (!e.detail || e.detail.id !== id) return;
                    removeEventListener('webgui:webgui:auth', done);
                    resolve(e.detail);
                  };
                  addEventListener('webgui:webgui:auth', done);
                  window.webgui.postToGame(Object.assign({ channel: 'webgui:auth', id }, data));
                  setTimeout(() => resolve({ ok: false, error: 'no_answer' }), 8000);
                });
              }
              function show(s) {
                status = s;
                const register = !s.registered;
                $('title').textContent = register ? 'Create an account' : 'Log in';
                $('submit').textContent = register ? 'Register' : 'Log in';
                $('hint').textContent = register
                  ? 'Choose a password for this server, ' + s.minPasswordLength + ' to ' + s.maxPasswordLength + ' characters.'
                  : 'Welcome back. Enter your password.';
                $('confirmRow').hidden = !register;
                $('emailRow').hidden = !(register && (s.emailRequired || s.emailOptional));
                $('password').autocomplete = register ? 'new-password' : 'current-password';
                $('form').hidden = false;
                $('password').focus();
              }
              $('form').addEventListener('submit', async e => {
                e.preventDefault();
                $('error').textContent = '';
                const password = $('password').value;
                const register = status && !status.registered;
                if (register && password !== $('confirm').value) {
                  $('error').textContent = 'The passwords do not match.';
                  return;
                }
                $('submit').disabled = true;
                const r = await ask(register
                  ? { op: 'register', password, email: $('email').value }
                  : { op: 'login', password });
                $('submit').disabled = false;
                if (r.ok) {
                  // Registered without being logged in: the server wants a login as well.
                  if (r.registered) { show(Object.assign({}, status, { registered: true })); return; }
                  window.webgui.closeGui();
                } else {
                  $('error').textContent = messages[r.error] || r.error;
                  $('password').select();
                }
              });
              // On a logged-in player the server answers loggedIn: true; there is nothing to do here.
              ask({ op: 'status' }).then(s => s.ok === false ? $('error').textContent = messages[s.error] || s.error
                                                            : s.loggedIn ? window.webgui.closeGui() : show(s));
            </script>
            """;
}
