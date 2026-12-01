package land.webgui.server;

import land.webgui.protocol.UrlBuilder;

/** The mod's entry point to {@link UrlBuilder}, shared with the Paper plugin. */
public final class WebviewUrlBuilder {
    private WebviewUrlBuilder() {}

    /**
     * Appends a query parameter; if the URL has a {@code #} fragment, the parameter is inserted before it.
     */
    public static String appendQueryParam(String url, String name, String value) {
        return UrlBuilder.appendQueryParam(url, name, value);
    }
}
