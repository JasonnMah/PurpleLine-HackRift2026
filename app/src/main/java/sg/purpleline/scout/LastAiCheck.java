package sg.purpleline.scout;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;

/** Reuses the last successful AI result for an identical sequence of images, in memory. */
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

    static byte[] fingerprint(List<byte[]> screens) {
        try {
            MessageDigest screenDigest = MessageDigest.getInstance("SHA-256");
            MessageDigest checkDigest = MessageDigest.getInstance("SHA-256");
            for (byte[] screen : screens) checkDigest.update(screenDigest.digest(screen));
            return checkDigest.digest();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }
}
