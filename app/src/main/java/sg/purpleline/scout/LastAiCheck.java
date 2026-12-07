package sg.purpleline.scout;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Reuses only the last successful AI result for an identical image, in memory. */
final class LastAiCheck {
    private static final long MAX_AGE_MS = 30_000;

    private byte[] digest;
    private long checkedAt;
    private Verdict verdict;

    Verdict find(byte[] fingerprint, long now) {
        return now - checkedAt < MAX_AGE_MS && Arrays.equals(fingerprint, digest) ? verdict : null;
    }

    void remember(byte[] fingerprint, Verdict result, long now) {
        digest = fingerprint;
        verdict = result;
        checkedAt = now;
    }

    static byte[] fingerprint(byte[] jpeg) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(jpeg);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }
}
