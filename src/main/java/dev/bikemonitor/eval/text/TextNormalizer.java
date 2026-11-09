package dev.bikemonitor.eval.text;

import java.text.Normalizer;

public final class TextNormalizer {

    private TextNormalizer() {
    }

    public static NormalizedText normalize(String raw) {
        String nfc = Normalizer.normalize(raw == null ? "" : raw, Normalizer.Form.NFC);
        StringBuilder lower = new StringBuilder(nfc.length());
        StringBuilder plain = new StringBuilder(nfc.length());
        for (int i = 0; i < nfc.length(); i++) {
            char c = nfc.charAt(i);
            if (c == '\n') {
                lower.append('\n');
                plain.append('\n');
                continue;
            }
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                lower.append(' ');
                plain.append(' ');
                continue;
            }
            char l = Character.toLowerCase(c);
            lower.append(l);
            plain.append(fold(l));
        }
        return new NormalizedText(nfc, lower.toString(), plain.toString());
    }

    /** Cuts the text to at most max characters without splitting a surrogate pair. */
    public static String limit(String s, int max) {
        if (s == null || s.length() <= max) {
            return s == null ? "" : s;
        }
        int end = max;
        if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(0, end);
    }

    /** Rough language guess: lt, ru, en or unknown. */
    public static String detectLanguage(String s) {
        if (s == null || s.isBlank()) {
            return "unknown";
        }
        int letters = 0;
        int cyrillic = 0;
        boolean ltLetters = false;
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            if (Character.isLetter(c)) {
                letters++;
                if (c >= 0x0400 && c <= 0x04FF) {
                    cyrillic++;
                }
                if ("ąčęėįšųūž".indexOf(c) >= 0) {
                    ltLetters = true;
                }
            }
        }
        if (letters == 0) {
            return "unknown";
        }
        if (cyrillic * 100 / letters >= 30) {
            return "ru";
        }
        String plain = normalize(s).plain();
        int lt = count(plain, "dviratis", "parduod", "stabdz", "naudot", "remas", "pavar", "kaina", "padang",
                "aliumin", "ratai", "geros", "bukles");
        int en = count(plain, " bike", "for sale", "frame", "brakes", "selling", "condition", "wheels", "tires",
                "tyres", "good ");
        if (ltLetters || (lt > 0 && lt >= en)) {
            return "lt";
        }
        return en > 0 ? "en" : "unknown";
    }

    private static int count(String text, String... needles) {
        int n = 0;
        for (String needle : needles) {
            if (text.contains(needle)) {
                n++;
            }
        }
        return n;
    }

    private static char fold(char c) {
        switch (c) {
            case 'ą': case 'á': case 'à': case 'â': case 'ä': case 'ã': case 'å':
                return 'a';
            case 'č': case 'ć': case 'ç':
                return 'c';
            case 'ę': case 'ė': case 'é': case 'è': case 'ê': case 'ë':
                return 'e';
            case 'į': case 'í': case 'ì': case 'î': case 'ï':
                return 'i';
            case 'ł':
                return 'l';
            case 'ń': case 'ñ':
                return 'n';
            case 'ó': case 'ò': case 'ô': case 'ö': case 'õ':
                return 'o';
            case 'š': case 'ś': case 'ß':
                return 's';
            case 'ų': case 'ū': case 'ú': case 'ù': case 'û': case 'ü':
                return 'u';
            case 'ž': case 'ź': case 'ż':
                return 'z';
            case '\u2033': case '\u201D': case '\u201C': case '\u201E':
                return '"';
            case '\u2032': case '\u2019': case '\u2018':
                return '\'';
            case '\u2013': case '\u2014': case '\u2011':
                return '-';
            case '\u00D7':
                return 'x';
            default:
                return c;
        }
    }
}
