package at.fhcampus.flowblocks.assist;

import at.fhcampus.flowblocks.core.BlockDoc;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds blocks from a plain-language goal such as "remove double emails" or "do something 5 times".
 * Rule-based: words are mapped to canonical terms (synonyms, simple plural stemming) and matched
 * against each block's tags, label and summary. No network, fully deterministic and testable.
 */
public final class BlockFinder {

    /** A ranked search result. {@code matched} lists the query terms that matched, for transparency. */
    public record Match(String type, String label, String category, String summary, String example,
                        int score, List<String> matched) {
    }

    private static final Map<String, String> SYNONYMS = new HashMap<>();

    static {
        synonyms("duplicate", "double", "doubles", "duplicates", "dupe", "dupes", "dedupe", "twice", "unique", "distinct");
        synonyms("normalize", "normalise", "clean", "cleanup", "tidy", "standardize", "standardise");
        synonyms("lowercase", "lower", "small", "lowercased");
        synonyms("uppercase", "upper", "capital", "capitals");
        synonyms("validate", "verify", "validation", "valid");
        synonyms("read", "load", "import", "open", "input", "reading");
        synonyms("write", "save", "export", "store", "writing", "persist");
        synonyms("repeat", "loop", "loops", "iterate", "again", "times", "repeatedly");
        synonyms("if", "condition", "when", "whenever", "decide", "otherwise");
        synonyms("wait", "pause", "delay", "sleep");
        synonyms("log", "print", "show", "display", "say");
        synonyms("filter", "keep", "select", "where", "only");
        synonyms("email", "mail", "mails", "e-mail", "emails", "address");
        synonyms("count", "counter", "increase", "increment", "add", "plus", "sum", "total");
        synonyms("fail", "error", "errors", "crash", "exception", "failure");
        synonyms("variable", "var", "variables");
    }

    private static void synonyms(String canonical, String... words) {
        SYNONYMS.put(canonical, canonical);
        for (String w : words) {
            SYNONYMS.put(w, canonical);
        }
    }

    /** Words that carry no meaning for the search. */
    private static final Set<String> STOP = Set.of("a", "an", "the", "i", "want", "to", "do", "my", "of", "in", "and",
            "or", "it", "something", "some", "all", "every", "each", "for", "with", "from", "is", "are", "be",
            "how", "can", "please", "that", "this", "into", "out", "by", "on", "me", "need");

    private final BlockRegistry registry;

    public BlockFinder(BlockRegistry registry) {
        this.registry = registry;
    }

    public List<Match> search(String query, int limit) {
        Set<String> terms = terms(query);
        if (terms.isEmpty()) {
            return List.of();
        }
        List<Match> results = new ArrayList<>();
        for (BlockSpec spec : registry.specs()) {
            BlockDoc doc = spec.doc();
            Set<String> tags = new LinkedHashSet<>();
            if (doc != null) {
                doc.tags().forEach(t -> tags.addAll(terms(t)));
            }
            Set<String> label = terms(spec.label().replaceAll("\\{\\w+}", " ") + " " + spec.type().replace('.', ' '));
            Set<String> summary = terms((doc != null ? doc.summary() : "") + " " + spec.description());

            int score = 0;
            List<String> matched = new ArrayList<>();
            for (String term : terms) {
                int s = tags.contains(term) ? 3 : label.contains(term) ? 2 : summary.contains(term) ? 1 : 0;
                if (s > 0) {
                    score += s;
                    matched.add(term);
                }
            }
            if (score > 0) {
                results.add(new Match(spec.type(), spec.label(), spec.category(),
                        doc != null ? doc.summary() : spec.description(), doc != null ? doc.example() : null,
                        score, matched));
            }
        }
        results.sort(Comparator.comparingInt(Match::score).reversed());
        return results.subList(0, Math.min(limit, results.size()));
    }

    /** Lower-cased, stop-words removed, plural-stemmed and mapped to canonical synonyms. */
    public static Set<String> terms(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) {
            return out;
        }
        for (String raw : text.toLowerCase(Locale.ROOT).split("[^a-z0-9-]+")) {
            String w = raw.replaceAll("^-+|-+$", "");
            if (w.isEmpty() || STOP.contains(w)) {
                continue;
            }
            out.add(canonical(w));
        }
        return out;
    }

    /** Canonical form of one word, e.g. "dupes" -> "duplicate". */
    public static String canonical(String w) {
        if (SYNONYMS.containsKey(w)) {
            return SYNONYMS.get(w);
        }
        String stem = w;
        if (w.length() > 4 && w.endsWith("ies")) {
            stem = w.substring(0, w.length() - 3) + "y";
        } else if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) {
            stem = w.substring(0, w.length() - 1);
        }
        return SYNONYMS.getOrDefault(stem, stem);
    }
}
