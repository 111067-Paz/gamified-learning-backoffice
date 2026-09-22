package ar.edu.utn.frc.tup.p4.configs;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Verificacion de origen de las peticiones del Gateway (US-03 T1).
 * Defensa en profundidad sobre el aislamiento de red: si el Gateway
 * envia un secreto compartido, el borde exige que coincida antes de
 * confiar en los headers de identidad. El mecanismo definitivo esta
 * pendiente de acordar con T01.
 */
@Data
@NoArgsConstructor
@ConfigurationProperties(prefix = "app.security.gateway")
public class GatewayTrustProperties {

    /** Header que transporta el secreto compartido del Gateway. */
    private String headerName = "X-Gateway-Auth";

    /** Secreto compartido; vacio desactiva la verificacion. */
    private String sharedSecret = "";
}
