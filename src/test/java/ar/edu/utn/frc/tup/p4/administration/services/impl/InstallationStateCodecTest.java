package ar.edu.utn.frc.tup.p4.administration.services.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests of the state generation and hashing.
 */
@Tag("unit")
@DisplayName("Unit tests for InstallationStateCodec")
class InstallationStateCodecTest {

    /** Codec under test. */
    private final InstallationStateCodec codec = new InstallationStateCodec();

    @Test
    @DisplayName("generate returns a URL-safe state of 256 bits that never repeats")
    void generate_twoInvocations_returnsUrlSafeUniqueStates() {
        // GIVEN
        // A codec with no prior state

        // WHEN
        String first = codec.generate();
        String second = codec.generate();

        // THEN
        assertTrue(first.matches("[A-Za-z0-9_-]{43}"), "32 bytes in unpadded base64url are 43 characters");
        assertNotEquals(first, second);
    }

    @Test
    @DisplayName("hash is a deterministic SHA-256 hex that does not contain the input")
    void hash_knownVector_matchesSha256() {
        // GIVEN
        String input = "abc";

        // WHEN
        String hashed = codec.hash(input);

        // THEN
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hashed);
        assertEquals(hashed, codec.hash(input));
        assertNotEquals(hashed, codec.hash("abd"));
    }
}
