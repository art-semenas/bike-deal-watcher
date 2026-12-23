package dev.bikemonitor.listing;

import java.util.regex.Pattern;

/**
 * Takes phone numbers and email addresses out of ad texts before they are stored. Ads are full of other long numbers
 * (part codes, dates, mileage, ids in links), so a number needs the form of a phone number, not only the length.
 */
public final class Contacts {

    static final String PLACEHOLDER = "[kontaktas]";

    private static final String GAP = "[ \\t\\u00a0().\\u2010-\\u2015-]{0,3}";
    private static final String LOCAL_START = "(?<![\\p{L}0-9/=._+-])";
    private static final String END = "(?![0-9])";

    private static final Pattern EMAIL = Pattern.compile("[\\p{L}0-9._%+-]+@[\\p{L}0-9-]+(?:\\.[\\p{L}0-9-]+)+");
    private static final Pattern PHONE = Pattern.compile(
            // +370 600 00000 and other countries
            "(?<![0-9])(?:\\+|00(?=370))[1-9](?:" + GAP + "[0-9]){8,14}" + END
                    // the same without the plus, also in links such as wa.me
                    + "|(?<![0-9])370" + GAP + "[3-6](?:" + GAP + "[0-9]){7}" + END
                    // 8 600 00000 and 0 600 00000, also with the letter O instead of the zero
                    + "|" + LOCAL_START + "\\(?[80Oo]" + GAP + "6(?:" + GAP + "[0-9]){7}" + END
                    // (8 5) 200 0000
                    + "|\\([80][ -]?[3-5][0-9]{0,2}\\)(?:" + GAP + "[0-9]){5,7}" + END
                    // 600 00000 or 60000000
                    + "|" + LOCAL_START + "6[0-9]{2}[ \\u00a0-]?[0-9]{5}(?![\\p{L}0-9]|[/.,-][0-9])");
    /** Any other grouping is trusted only right after a word that announces a phone number. */
    private static final Pattern ANNOUNCED = Pattern.compile(
            "(?iu)((?<!\\p{L})(?:tel|mob|nr|numer|skamb|sms|whats\\s?app|viber|telegram)\\p{L}*[^0-9\\n]{0,15})6(?:" + GAP + "[0-9]){7}" + END);

    private Contacts() {
    }

    /** text may be null. */
    public static String remove(String text) {
        if (text == null) {
            return null;
        }
        String result = EMAIL.matcher(text).replaceAll(PLACEHOLDER);
        result = PHONE.matcher(result).replaceAll(PLACEHOLDER);
        return ANNOUNCED.matcher(result).replaceAll("$1" + PLACEHOLDER);
    }
}
