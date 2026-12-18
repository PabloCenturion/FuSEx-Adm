package GestaoFuSEx.DTO;

import java.time.LocalDateTime;

public record StatusSessaoSicafDTO(
        boolean sessaoAtiva,
        String userAgent,
        LocalDateTime atualizadoEm
) {
}