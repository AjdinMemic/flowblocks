package at.fhcampus.flowblocks.blocks.dunning;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Writes one dunning notice (Mahnschreiben) per dunning record. Each record needs:
 * partner, name, level (1-3) and items (the grouped open items); optional: email, fee, total.
 */
public final class DunningLettersBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("dunning.letters", "write dunning letters for {list} to {folder}", "dunning",
            "Creates one letter per business partner. Needs the fields partner, name, level and items.",
            ParamSpec.text("list", false, "dunnings", "dunning records, one per business partner").as(ParamRole.READS),
            ParamSpec.text("folder", false, "out/letters", "where the letters are written"),
            ParamSpec.text("date", false, "", "letter date (YYYY-MM-DD), empty = today"),
            ParamSpec.text("into", false, "letters", "variable for the list of letters").as(ParamRole.WRITES))
            .withDoc("Writes the dunning notices: level 1 = payment reminder, 2 = dunning notice, 3 = final notice. Each letter lists the overdue items, the dunning charge and the total to pay.",
                    List.of("dunning", "letter", "notice", "reminder", "mahnung", "mahnschreiben", "customer", "write", "print"),
                    "{partner: 1002, level: 2, items: [2 items], fee: 5}  ->  out/letters/1002_level2.txt (\"Mahnung\")",
                    List.of("dunning.send"));

    static final Map<Integer, String> TITLES = Map.of(1, "Zahlungserinnerung", 2, "Mahnung", 3, "Letzte Mahnung");

    private static final Map<Integer, String> INTRO = Map.of(
            1, "sicher haben Sie übersehen, dass die folgenden Posten bereits fällig sind.\nBitte überweisen Sie den offenen Betrag innerhalb von 14 Tagen.",
            2, "trotz unserer Zahlungserinnerung sind die folgenden Posten noch offen.\nBitte begleichen Sie den Betrag innerhalb von 10 Tagen.",
            3, "die folgenden Posten sind trotz mehrfacher Erinnerung weiterhin offen. Dies ist unsere letzte Mahnung.\n"
                    + "Begleichen Sie den Betrag innerhalb von 7 Tagen, andernfalls übergeben wir die Forderung an ein Inkassobüro.");

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public boolean hasSideEffects() {
        return true;
    }

    @Override
    public void execute(StepContext ctx) throws Exception {
        Path folder = ctx.resolvePath(ctx.text("folder"));
        Files.createDirectories(folder);
        String date = ctx.text("date") == null || ctx.text("date").isBlank() ? ctx.today().toString() : ctx.text("date");

        List<Map<String, Object>> letters = new ArrayList<>();
        List<Map<String, Object>> dunnings = ctx.records(ctx.text("list"));
        for (int i = 0; i < dunnings.size(); i++) {
            Map<String, Object> d = dunnings.get(i);
            for (String field : List.of("partner", "name", "level", "items")) {
                if (!d.containsKey(field)) {
                    throw new IllegalArgumentException("dunning record " + (i + 1) + " has no field '" + field
                            + "'. Group the items by partner and set 'level' with a rule first.");
                }
            }
            int level = new BigDecimal(String.valueOf(d.get("level"))).intValue();
            if (!TITLES.containsKey(level)) {
                throw new IllegalArgumentException("partner " + d.get("partner") + ": dunning level must be 1, 2 or 3, got " + level);
            }
            Path file = folder.resolve(d.get("partner") + "_level" + level + ".txt");
            Files.writeString(file, letter(d, level, date), StandardCharsets.UTF_8);

            Map<String, Object> letter = new LinkedHashMap<>();
            letter.put("partner", d.get("partner"));
            letter.put("name", d.get("name"));
            letter.put("email", d.getOrDefault("email", ""));
            letter.put("level", level);
            letter.put("title", TITLES.get(level));
            letter.put("total", total(d));
            letter.put("file", ctx.text("folder") + "/" + file.getFileName());
            letters.add(letter);
            ctx.log(TITLES.get(level) + " for " + d.get("name") + " (" + d.get("partner") + "): " + money(total(d)) + " EUR");
        }
        ctx.set(ctx.text("into"), letters);
    }

    @SuppressWarnings("unchecked")
    static String letter(Map<String, Object> d, int level, String date) {
        StringBuilder sb = new StringBuilder();
        sb.append("FlowBlocks GmbH · Forderungsmanagement\nMusterstraße 1, 1100 Wien\n\n");
        sb.append(d.get("name")).append("\nGeschäftspartner ").append(d.get("partner")).append("\n\n");
        sb.append("Wien, ").append(date).append("\n\n");
        sb.append(TITLES.get(level).toUpperCase(Locale.GERMAN)).append("\n\n");
        sb.append("Sehr geehrte Damen und Herren,\n\n").append(INTRO.get(level)).append("\n\n");
        sb.append(String.format("%-12s %-12s %8s %14s%n", "Beleg", "Fällig am", "Tage", "Betrag"));
        BigDecimal items = BigDecimal.ZERO;
        for (Map<String, Object> item : (List<Map<String, Object>>) d.get("items")) {
            BigDecimal amount = num(item.get("amount"));
            items = items.add(amount);
            sb.append(String.format("%-12s %-12s %8s %14s%n", item.getOrDefault("item", ""), item.getOrDefault("dueDate", ""),
                    plain(item.getOrDefault("daysOverdue", "")), money(amount) + " EUR"));
        }
        BigDecimal fee = num(d.getOrDefault("fee", 0));
        sb.append(String.format("%n%-34s %14s%n", "Offene Posten", money(items) + " EUR"));
        sb.append(String.format("%-34s %14s%n", "Mahngebühr", money(fee) + " EUR"));
        sb.append(String.format("%-34s %14s%n%n", "Zu zahlen", money(items.add(fee)) + " EUR"));
        sb.append("Sollten Sie inzwischen bezahlt haben, betrachten Sie dieses Schreiben bitte als gegenstandslos.\n\n");
        sb.append("Mit freundlichen Grüßen\nFlowBlocks GmbH\n");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static BigDecimal total(Map<String, Object> d) {
        if (d.get("total") != null) {
            return num(d.get("total"));
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> item : (List<Map<String, Object>>) d.get("items")) {
            sum = sum.add(num(item.get("amount")));
        }
        return sum.add(num(d.getOrDefault("fee", 0)));
    }

    private static BigDecimal num(Object v) {
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v).trim());
    }

    private static String plain(Object v) {
        return v instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : String.valueOf(v);
    }

    /** German number format: 1.234,50 */
    static String money(BigDecimal v) {
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.GERMANY));
        return f.format(v.setScale(2, RoundingMode.HALF_UP));
    }
}
