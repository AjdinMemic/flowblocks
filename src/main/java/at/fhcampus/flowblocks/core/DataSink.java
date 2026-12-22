package at.fhcampus.flowblocks.core;

import java.util.Map;

/** Strategy for writing data (output plane), selected by scheme like {@link DataSource}. */
public interface DataSink {

    String scheme();

    /** Writes the value (usually a list of records); returns the number of items written. */
    int write(String location, Map<String, String> options, Object value, StepContext ctx) throws Exception;
}
