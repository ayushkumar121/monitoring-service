package com.ayush.monitoring.demo.server.traffic;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a User-Agent header says about the client. It can say anything, so a bot that pretends to be
 * Chrome counts as Chrome.
 */
record UserAgent(String client, String device, boolean bot) {

    private static final String OTHER = "Other";
    private static final String UNKNOWN = "Unknown";

    /** Anything with "bot", "crawler" or "spider" in its name, except Cubot, which makes phones. */
    private static final Pattern BOT = Pattern.compile(
            "(?i)(?<![a-z0-9._-])(?!cubot)([a-z0-9._-]{0,30}(?:bot|crawler|spider)(?![a-z])[a-z0-9_-]{0,15})");

    private static final Pattern OTHER_BOT = Pattern.compile(
            "(?i)(Slurp|facebookexternalhit|meta-externalagent|BingPreview|HeadlessChrome|PhantomJS|Pingdom|StatusCake"
                    + "|Site24x7|kube-probe|ELB-HealthChecker|GoogleHC|sqlmap|Nikto|Nmap|masscan|zgrab|Nuclei"
                    + "|gobuster|dirbuster|WPScan|CensysInspect|Expanse)");

    /** In this order, since most browsers also name the ones they are based on. */
    private static final List<Browser> BROWSERS = List.of(
            new Browser("Edge", "Edg/|EdgA/|EdgiOS/|Edge/"),
            new Browser("Opera", "OPR/|Opera"),
            new Browser("Samsung Internet", "SamsungBrowser/"),
            new Browser("Firefox", "Firefox/|FxiOS/"),
            new Browser("Internet Explorer", "MSIE |Trident/"),
            new Browser("Chrome", "Chrome/|CriOS/"),
            new Browser("Safari", "Version/.*Safari/"));

    /** The name before the version, such as "curl" in "curl/8.7.1". */
    private static final Pattern PRODUCT = Pattern.compile("^([A-Za-z][A-Za-z0-9 ._-]{0,49})(?:/|$)");

    private record Browser(String name, Pattern pattern) {
        Browser(String name, String regex) {
            this(name, Pattern.compile(regex));
        }
    }

    static UserAgent parse(String header) {
        if (header.isBlank()) {
            return new UserAgent(UNKNOWN, UNKNOWN, false);
        }
        for (Pattern pattern : List.of(BOT, OTHER_BOT)) {
            Matcher bot = pattern.matcher(header);
            if (bot.find()) {
                return new UserAgent(bot.group(1), "Bot", true);
            }
        }
        for (Browser browser : BROWSERS) {
            if (browser.pattern().matcher(header).find()) {
                return new UserAgent(browser.name(), device(header), false);
            }
        }
        if (header.startsWith("Mozilla/")) {
            return new UserAgent(OTHER, device(header), false);
        }
        Matcher product = PRODUCT.matcher(header);
        return product.find()
                ? new UserAgent(product.group(1).strip(), "App or script", false)
                : new UserAgent(OTHER, UNKNOWN, false);
    }

    private static String device(String header) {
        boolean android = header.contains("Android");
        boolean mobile = header.contains("Mobi");
        if (header.contains("iPad") || header.contains("Tablet") || android && !mobile) {
            return "Tablet";
        }
        return mobile ? "Mobile" : "Desktop";
    }
}
