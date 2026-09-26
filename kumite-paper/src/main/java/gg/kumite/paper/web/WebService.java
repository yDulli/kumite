package gg.kumite.paper.web;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.config.WebSettings;
import java.io.IOException;

/**
 * Starts and stops the web server as config.yml says; a changed {@code web} section restarts it on reload.
 */
public final class WebService {

    private final PaperWebData data;
    private final WebTexts texts;
    private final KumiteLogger log;
    private WebServer server;

    public WebService(PaperWebData data, WebTexts texts, KumiteLogger log) {
        this.data = data;
        this.texts = texts;
        this.log = log;
    }

    /** Starts, restarts or stops the server to match the settings. Main thread. */
    public void apply(WebSettings settings) {
        data.refresh();
        if (server != null && server.settings().equals(settings)) {
            return;
        }
        stop();
        if (!settings.enabled()) {
            return;
        }
        WebServer next = new WebServer(settings, data, texts, log);
        try {
            next.start();
            server = next;
            log.info("Web pages on " + settings.baseUrl() + (settings.publicUrl().isEmpty()
                    ? " – set web.public-url for match links in the chat and Discord previews" : ""));
        } catch (IOException | RuntimeException e) {
            log.warn("The web pages could not start on " + settings.bind() + ":" + settings.port() + ": " + e.getMessage());
        }
    }

    /** Copies the kits again (main thread), e.g. after admins changed one. */
    public void refresh() {
        data.refresh();
    }

    public void stop() {
        if (server != null) {
            server.stop();
            server = null;
        }
    }
}
