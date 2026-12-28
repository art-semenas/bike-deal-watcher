package dev.bikemonitor.eval.text;

/**
 * Lithuanian, English and Russian-free stems for the rules. All patterns work on folded text
 * (lowercase, no diacritics), so "hidrauliniai" and "hidraulini\u0105" are found by the same stem.
 */
public final class Keywords {

    private Keywords() {
    }

    // brakes
    public static final KeywordRule HYDRAULIC = KeywordRule.negatable("hidraulin\\w*|hidraulik\\w*|hydraulic\\w*");
    /**
     * Mechanical brakes. "Mechaniniai" is said of brakes, "mechanine(s)" and "mechaninis" of the gears
     * ("pavaros: GRX 400 (mechanines)"), unless a brake word follows.
     */
    public static final KeywordRule MECHANICAL = KeywordRule.negatable(
            "mechanini?(?:ai|ais|us|u)(?![a-z])(?!\\s+(?:perjung|pavar|pazeid|defekt))"
                    + "|mechanin\\w*+(?=\\s+(?:diskin\\w*\\s+)?stabd(?:is|ziu))"
                    + "|mechanical\\w*+(?!\\s+(?:shift|group|gear|drivetrain|damage))");
    private static final String GRX = "(?:shimano +)?grx(?![a-z])";
    /**
     * Brakes named by a model that is always hydraulic: GRX and Tektro HD. GRX must be said of the brakes
     * ("stabdziai: Shimano GRX", "GRX stabdziai") and in the same line, because it is also the name of the gears.
     */
    public static final KeywordRule HYDRAULIC_MODEL = KeywordRule.negatable(
            "(?:stabdz\\w*+(?: +sistem\\w*+)?|brakes?) *(?:: *" + GRX + "|-? *" + GRX
                    + "(?!(?: *(?:rx)?-?\\d{3})?[, ]+(?:[12] ?x|\\d+ *beg|pavar|begi|komplekt|sistem|grup|permet|perjung)))"
                    + "|grx(?: *(?:rx)?-?\\d{3})? +(?:stabdz\\w*+|brakes?+)(?! *[:=-])(?! +(?:disk|mechan|hidraul|kaladel|tros))"
                    + "|hd-?[rm]\\d{3}");
    /** Brakes named by a model that is always a mechanical disc brake: TRP and Tektro Spyre, Tektro MD-C. */
    public static final KeywordRule MECHANICAL_MODEL = KeywordRule.negatable("spyre(?![a-z])|md-?c\\d{3}");
    public static final KeywordRule DISC = KeywordRule.negatable("diskin\\w*|disk\\w*|discs?(?![a-z0-9])");
    public static final KeywordRule RIM = KeywordRule.negatable("v[\\s-]?brake\\w*|ratlankin\\w*|rim\\s*brake\\w*");

    // handlebar
    public static final KeywordRule FLAT_BAR = KeywordRule.negatable(
            "flat\\s*-?\\s*bar\\w*|ties(?:us|iu|aus|u)\\s+vair\\w*|vair\\w*\\s*[:=-]?\\s*ties(?:us|iu)(?![a-z])");
    public static final KeywordRule DROP_BAR = KeywordRule.negatable("drop\\s*-?\\s*bar\\w*|lenkt\\w*\\s+vair\\w*");

    // condition signals
    public static final KeywordRule PARTS_ONLY = KeywordRule.plain(
            "dalims|dalimis|detalems|for\\s+parts|parts\\s+only|spare\\s+parts");
    private static final String BROKEN_WORDS = "(?:neveik\\w*|sugedes|sugedus\\w*|sugadint\\w*|broken|not\\s+working)";
    /** "Nera galiniu stabdziu": one of the brakes is missing or does not brake. */
    private static final String NO_BRAKE = "nera\\s+(?:galin|priekin)\\w*\\s+(?:diskin\\w*\\s+)?stabd\\w*"
            + "|(?:galin|priekin)\\w*\\s+(?:diskin\\w*\\s+)?stabd\\w*\\s+nera(?![a-z])";
    public static final KeywordRule BROKEN = KeywordRule.plain(BROKEN_WORDS + "|" + NO_BRAKE);
    /** The bike itself does not work: "dviratis neveikia", but not "dviracio pavaros neveikia". */
    public static final KeywordRule NOT_WORKING = KeywordRule.plain(
            "(?:dvirat(?:is|i)|bike|bicycle)\\s+(?:(?:yra|siuo\\s+metu|is)\\s+)?" + BROKEN_WORDS
                    + "|" + BROKEN_WORDS + "\\s+(?:dvirat(?:is|i)|bike|bicycle)(?![a-z0-9])");
    public static final KeywordRule CRASH = KeywordRule.negatable("avarij\\w*|accident\\w*|crash\\w*");
    public static final KeywordRule FALL = KeywordRule.negatable("nukrit\\w*|krito|parkrit\\w*|fell(?![a-z0-9])|fallen");
    public static final KeywordRule DENT = KeywordRule.negatable("ilenk\\w*|dent(?:ed|s)?(?![a-z0-9])");
    public static final KeywordRule CRACK = KeywordRule.negatable("itruk\\w*|crack\\w*");

    // documents, service, sale terms
    public static final KeywordRule RECEIPT = KeywordRule.negatable(
            "cek\\w*|receipt\\w*|invoice\\w*|pirkimo\\s+dokument\\w*");
    public static final KeywordRule WARRANTY = KeywordRule.negatable("garantij\\w*|warranty|guarantee");
    public static final KeywordRule MAINTENANCE = KeywordRule.negatable(
            "aptarnau\\w*|aptarnavim\\w*|servis\\w*|serviced(?![a-z0-9])");
    public static final KeywordRule NEGOTIABLE = KeywordRule.negatable("deryb\\w*|deret\\w*|negotiab\\w*");
    public static final KeywordRule PEDALS = KeywordRule.plain(
            "pedal\\w*\\s+pridesiu|pedal\\w*\\s+ikomplektuot\\w*|pedalus\\s+dedu|with\\s+pedals|pedals\\s+included");
    public static final KeywordRule DELIVERY = KeywordRule.negatable(
            "siunt\\w*|siunc\\w*|issiust\\w*|pristat\\w*|kurjer\\w*|shipping|deliver\\w*");
    public static final KeywordRule THRU_AXLE = KeywordRule.negatable(
            "stor\\w*\\s+as(?:y|i)\\w*|thru[\\s-]?axle\\w*|12\\s*mm\\s+as\\w*|15\\s*mm\\s+as\\w*|12\\s*x\\s*1(?:00|42)");

    // state
    public static final KeywordRule LIKE_NEW = KeywordRule.plain(
            "apynauj\\w*|like\\s+new|kaip\\s+nauj\\w*|beveik\\s+nauj\\w*");
    public static final KeywordRule USED = KeywordRule.negatable("naudot\\w*|used(?![a-z0-9])|b/u");
    public static final KeywordRule NEW_BIKE = KeywordRule.plain(
            "naujas\\s+dviratis|nauji\\s+dviratis|nauja\\s+dviratis|visiskai\\s+naujas|brand\\s*new");

    // not a bike for sale (title only)
    public static final KeywordRule WANTED = KeywordRule.plain(
            "(?:perku|perka|perkame|superku|pirkciau|pirksiu|ieskau|ieskome)(?![a-z0-9])"
                    // "Domina XXL gravelis" looks for a bike, "domina keitimas" sells one and offers a swap
                    + "|^\\s*domina(?![a-z0-9])(?!\\s+(?:keit|main))");
    public static final KeywordRule FRAMESET = KeywordRule.plain(
            "frame\\s?set\\w*|remo\\s+komplekt(?:as|ai)(?![a-z])");
    /** Only the frame, unless the title also says "dviratis": "gravel remas 56 cm", "dviracio remas". */
    public static final KeywordRule FRAME_ONLY = KeywordRule.plain("(?:gravel|dviraci[ou])\\s+rem(?:as|ai)(?![a-z])");

    // bike type
    public static final KeywordRule GRAVEL = KeywordRule.plain("gravel\\w*|cyclo-?cross\\w*|krosin\\w*|cx(?![a-z0-9])|cross\\s*bike");
    public static final KeywordRule KIDS = KeywordRule.plain(
            "vaikisk\\w*|vaikams|kids?(?![a-z0-9])|children\\w*|berniuk\\w*|mergait\\w*");
    public static final KeywordRule BMX = KeywordRule.plain("bmx");
    public static final KeywordRule FOLDING = KeywordRule.plain("sulankst\\w*|folding");
    public static final KeywordRule EBIKE = KeywordRule.plain(
            "elektrin\\w*\\s+dvirat\\w*|e-?bike\\w*|electric\\s+bike|pedelec");
    public static final KeywordRule MTB = KeywordRule.plain("mtb|kalnu\\s+dvirat\\w*|mountain\\s*bike|kalnine\\w*");
    public static final KeywordRule ROAD = KeywordRule.plain("plent\\w*|road\\s*bike|roadbike");
    public static final KeywordRule CITY = KeywordRule.plain(
            "miesto\\s+dvirat\\w*|city\\s*bike|hollandisk\\w*|moteris\\w*\\s+dvirat\\w*");
    public static final KeywordRule TRIKE = KeywordRule.plain("trirat\\w*|tricycle|trike");
}
