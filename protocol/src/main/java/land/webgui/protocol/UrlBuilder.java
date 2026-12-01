package land.webgui.protocol;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Adds the token to a page URL. */
public final class UrlBuilder {

    private UrlBuilder() {
    }

    /** Appends a query parameter; when the URL has a {@code #} fragment, the parameter goes before it. */
    public static String appendQueryParam(String url, String name, String value) {
        if (url == null) {
            url = "";
        }
        String pair = URLEncoder.encode(name, StandardCharsets.UTF_8) + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
        int hash = url.indexOf('#');
        String base = hash >= 0 ? url.substring(0, hash) : url;
        String fragment = hash >= 0 ? url.substring(hash) : "";
        return base + (base.contains("?") ? "&" : "?") + pair + fragment;
    }
}
