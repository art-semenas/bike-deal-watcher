package dev.bikemonitor.eval.text;

/**
 * original is the NFC form of the source text. lower and plain have exactly the same length as original,
 * so a match position in plain can be turned back into a verbatim fragment of the original (evidence).
 * plain is lowercase with Lithuanian and other diacritics removed; whitespace is not collapsed.
 */
public record NormalizedText(String original, String lower, String plain) {

    /** The matched fragment, verbatim from the original text. */
    public String span(int start, int end) {
        return original.substring(start, end).strip();
    }

    /** The match with up to pad characters around it, limited to one line, verbatim from the original. */
    public String snippet(int start, int end, int pad) {
        int s = Math.max(0, start - pad);
        int e = Math.min(original.length(), end + pad);
        int nl = start == 0 ? -1 : original.lastIndexOf('\n', start - 1);
        if (nl >= s) {
            s = nl + 1;
        }
        int nr = original.indexOf('\n', end);
        if (nr != -1 && nr < e) {
            e = nr;
        }
        return original.substring(s, e).strip();
    }

    public int length() {
        return original.length();
    }
}
