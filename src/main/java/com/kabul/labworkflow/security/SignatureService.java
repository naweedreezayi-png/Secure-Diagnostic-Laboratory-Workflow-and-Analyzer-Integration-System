package com.kabul.labworkflow.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.*;
import java.util.Base64;

/**
 * Provides non-repudiation for the two most consequential actions in the
 * system - verifying and releasing a result - by signing a canonical
 * string representation of the action with an RSA private key generated
 * once at application startup, and exposing the matching public key so
 * any signature can be independently verified later (e.g. by an auditor
 * or in a dispute).
 * <p>
 * For the course demo the keypair is generated in memory and is therefore
 * new on every restart; a real deployment would load a persistent keypair
 * from a secrets manager / HSM instead. This is called out in the README.
 */
@Service
@Slf4j
public class SignatureService {

    private final KeyPair keyPair;

    public SignatureService() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            this.keyPair = generator.generateKeyPair();
            log.info("Generated an in-memory RSA keypair for result verify/release signatures "
                    + "(demo only - not persisted across restarts).");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("RSA algorithm not available", e);
        }
    }

    /** Signs {@code payload} and returns a Base64-encoded signature. */
    public String sign(String payload) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(keyPair.getPrivate());
            signature.update(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign payload", e);
        }
    }

    public boolean verify(String payload, String base64Signature) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(keyPair.getPublic());
            signature.update(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return signature.verify(Base64.getDecoder().decode(base64Signature));
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    /** Base64-encoded SPKI-format public key, so a client can verify independently. */
    public String publicKeyBase64() {
        return Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
    }

    /** Builds the canonical string that is signed for a verify/release/correct action. */
    public static String canonicalPayload(String action, Long resultId, String value, String actor, String timestamp) {
        return action + "|" + resultId + "|" + value + "|" + actor + "|" + timestamp;
    }
}
