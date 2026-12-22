package com.example.flowdemo;

import at.fhcampus.flowblocks.core.DataSource;
import at.fhcampus.flowblocks.core.StepContext;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * New data format "sample:" - generates reproducible test data (same seed, same data).
 * sample:people?count=10   sample:orders?count=20&seed=7
 */
public final class SampleDataSource implements DataSource {

    private static final String[] FIRST = {"Anna", "Ben", "Clara", "David", "Eva", "Felix", "Gina", "Hannes", "Iris", "Jakob"};
    private static final String[] LAST = {"Huber", "Gruber", "Wagner", "Bauer", "Moser", "Pichler", "Steiner", "Berger"};
    private static final String[] CITIES = {"Wien", "Graz", "Linz", "Salzburg", "Innsbruck"};

    @Override
    public String scheme() {
        return "sample";
    }

    @Override
    public List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) {
        int count = Integer.parseInt(options.getOrDefault("count", "10"));
        Random random = new Random(Long.parseLong(options.getOrDefault("seed", "42")));
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Map<String, Object> r = new LinkedHashMap<>();
            switch (location) {
                case "people" -> {
                    String first = FIRST[random.nextInt(FIRST.length)], last = LAST[random.nextInt(LAST.length)];
                    r.put("id", "P" + i);
                    r.put("name", first + " " + last);
                    r.put("email", (first + "." + last).toLowerCase() + "@example.at");
                    r.put("city", CITIES[random.nextInt(CITIES.length)]);
                    r.put("age", 18 + random.nextInt(50));
                }
                case "orders" -> {
                    r.put("order", "O" + (1000 + i));
                    r.put("customer", FIRST[random.nextInt(FIRST.length)] + " " + LAST[random.nextInt(LAST.length)]);
                    r.put("city", CITIES[random.nextInt(CITIES.length)]);
                    r.put("amount", BigDecimal.valueOf(5 + random.nextDouble() * 500).setScale(2, RoundingMode.HALF_UP));
                }
                default -> throw new IllegalArgumentException("unknown sample '" + location + "', use sample:people or sample:orders");
            }
            out.add(r);
        }
        return out;
    }
}
