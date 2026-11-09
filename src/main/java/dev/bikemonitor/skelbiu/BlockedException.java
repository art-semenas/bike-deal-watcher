package dev.bikemonitor.skelbiu;

import java.io.IOException;

/** The site answered 403 or 429: it does not want us here right now. Stop, do not retry harder. */
public class BlockedException extends IOException {

    public BlockedException(int status, String url) {
        super("HTTP " + status + " for " + url);
    }
}
