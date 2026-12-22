package at.fhcampus.flowblocks.definition;

import java.util.List;
import java.util.stream.Collectors;

public class InvalidDefinitionException extends RuntimeException {

    private final List<ValidationError> errors;

    public InvalidDefinitionException(List<ValidationError> errors) {
        super("Invalid workflow definition:\n  " +
                errors.stream().map(ValidationError::toString).collect(Collectors.joining("\n  ")));
        this.errors = List.copyOf(errors);
    }

    public List<ValidationError> errors() {
        return errors;
    }
}
