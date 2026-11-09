package dev.bikemonitor.skelbiu;

import java.io.IOException;

/** The site answered 404 or 410 for a page, e.g. a pagination page past its limit. */
public class PageGoneException extends IOException {

    private final int status;

    public PageGoneException(int status, String url) {
        super("HTTP " + status + " for " + url);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
