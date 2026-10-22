package ar.edu.utn.frc.tup.p4.common.integration;

/**
 * Supplies the Backoffice's own client_credentials token to call a peer
 * service through the Gateway. The caller's identity is never forwarded.
 */
public interface ServiceTokenProvider {

    /**
     * Returns a valid access token for the destination and operation.
     *
     * @param audience service the token is issued for, e.g. llm-service
     * @param scope operation the token allows
     * @return the raw access token, without the Bearer prefix
     */
    String tokenFor(String audience, String scope);

    /**
     * Returns a token carrying an optional signed actor claim.
     *
     * @param audience service the token is issued for
     * @param scope operation the token allows
     * @param onBehalfOf actor id to include in the token, or null for a service-only token
     * @return the raw access token, without the Bearer prefix
     */
    default String tokenFor(String audience, String scope, String onBehalfOf) {
        return tokenFor(audience, scope);
    }

    /**
     * Drops the cached token so the next call requests a new one.
     *
     * @param audience service the token was issued for
     * @param scope operation the token allows
     */
    void invalidate(String audience, String scope);

    /**
     * Invalidates the cache entry for the actor-specific token.
     *
     * @param audience service the token was issued for
     * @param scope operation the token allows
     * @param onBehalfOf actor id carried by the token, or null for a service-only token
     */
    default void invalidate(String audience, String scope, String onBehalfOf) {
        invalidate(audience, scope);
    }

    /**
     * Tells whether the client id and the secret were provisioned.
     *
     * @return true when a token can be requested
     */
    boolean isProvisioned();
}
