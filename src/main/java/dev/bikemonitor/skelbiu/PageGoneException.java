package dev.bikemonitor.skelbiu;

import java.io.IOException;

/** The site answered 404 or 410 (e.g. a pagination page past its limit), or a listing page says it is no longer for sale. */
public class PageGoneException extends IOException {

    private final int status;

    public PageGoneException(int status, String url) {
        super("HTTP " + status + " for " + url);
        this.status = status;
    }

    /** The page opened normally (HTTP 200) but says that the listing is no longer for sale. */
    public PageGoneException(String message) {
        super(message);
        this.status = 200;
    }

    public int getStatus() {
        return status;
    }
}
