package sgab.sgab.dtos.request;

import jakarta.validation.constraints.NotNull;
import sgab.sgab.entities.Enum.StatusExemplar;

public record ExemplarStatusRequestDTO(
        @NotNull StatusExemplar status
) {
}
