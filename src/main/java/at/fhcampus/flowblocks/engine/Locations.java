package at.fhcampus.flowblocks.engine;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses data locations like {@code csv:in/items.csv?delimiter=;}, {@code memory:dunnings} or {@code out/x.json}. */
public final class Locations {

    /** scheme = which source/sink, path = what it means for that scheme, options = after '?'. */
    public record Location(String scheme, String path, Map<String, String> options) {
    }

    // at least 2 letters, so Windows paths like C:\\data\\x.csv are not mistaken for a scheme
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]+):(.*)$");

    private Locations() {
    }

    public static Location parse(String location) {
        if (location == null || location.isBlank()) {
            throw new IllegalArgumentException("location is empty");
        }
        String rest = location.trim();
        Map<String, String> options = new LinkedHashMap<>();
        int q = rest.indexOf('?');
        if (q >= 0) {
            for (String pair : rest.substring(q + 1).split("&")) {
                if (pair.isBlank()) continue;
                int eq = pair.indexOf('=');
                options.put(eq < 0 ? pair : pair.substring(0, eq), eq < 0 ? "true" : pair.substring(eq + 1));
            }
            rest = rest.substring(0, q);
        }
        Matcher m = SCHEME.matcher(rest);
        if (m.matches()) {
            return new Location(m.group(1).toLowerCase(Locale.ROOT), m.group(2), options);
        }
        String lower = rest.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot < 0 || dot == lower.length() - 1) {
            throw new IllegalArgumentException("cannot tell the format of '" + location
                    + "': add a scheme like csv:, json: or memory:, or a file extension");
        }
        return new Location(lower.substring(dot + 1), rest, options);
    }
}
