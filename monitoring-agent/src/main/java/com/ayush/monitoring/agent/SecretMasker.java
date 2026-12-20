package com.ayush.monitoring.agent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hides passwords, tokens and card numbers in log text. Only catches the usual ways to write them. */
final class SecretMasker {

    private static final String MASK = "***";

    /** Such as password=abc, "accessToken": "abc" and Authorization: Bearer abc. */
    private static final Pattern NAMED = Pattern.compile("(?i)("
            + "\\b[\\w-]{0,30}(?:password|passwd|pwd|secret|token|api[-_]?key|authorization|credential)[\\w-]{0,30}"
            + "|\\b(?:m?pin|otp|cvv)\\b)"
            + "(\\\\?[\"']?\\s{0,3}[=:]\\s{0,3})"
            + "(?:\\\\?\"[^\"]*\"?|'[^']*'?|(?:Bearer\\s|Basic\\s)?[^\\s,;&\"'})\\]]+)");

    private static final Pattern BEARER = Pattern.compile("(?i)\\bBearer\\s+[\\w.~+/=-]{8,}");

    /** 13 to 19 digits, possibly in groups. Cards start with 2 to 6, unlike times in milliseconds. */
    private static final Pattern CARD = Pattern.compile("(?<![\\w.-])[2-6](?:[ -]?\\d){12,18}(?![\\w-])");

    private SecretMasker() {}

    static String mask(String text) {
        String masked = NAMED.matcher(text).replaceAll("$1$2" + MASK);
        masked = BEARER.matcher(masked).replaceAll("Bearer " + MASK);
        return CARD.matcher(masked).replaceAll(match ->
                Matcher.quoteReplacement(isCard(match.group()) ? maskCard(match.group()) : match.group()));
    }

    private static String maskCard(String number) {
        return MASK + number.substring(number.length() - 4);
    }

    /** The last digit of a card number is a checksum of the others (Luhn). */
    private static boolean isCard(String number) {
        String digits = number.replaceAll("\\D", "");
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(digits.length() - 1 - i) - '0';
            if (i % 2 == 1) {
                digit = digit * 2 > 9 ? digit * 2 - 9 : digit * 2;
            }
            sum += digit;
        }
        return sum % 10 == 0;
    }
}
