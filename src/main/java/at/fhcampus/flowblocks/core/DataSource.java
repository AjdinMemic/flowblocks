package at.fhcampus.flowblocks.core;

import java.util.List;
import java.util.Map;

/**
 * Strategy for reading records (input plane). Selected by the scheme of a location:
 * {@code csv:data/items.csv}, {@code json:in.json}, {@code memory:dunnings}. Without a scheme the file
 * extension decides. Options come after '?': {@code csv:items.csv?delimiter=;}
 */
public interface DataSource {

    String scheme();

    List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) throws Exception;
}
