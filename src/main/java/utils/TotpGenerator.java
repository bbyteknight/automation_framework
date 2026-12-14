package utils;

import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.DefaultCodeVerifier;
import dev.samstevens.totp.exceptions.CodeGenerationException;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.secret.SecretGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import dev.samstevens.totp.time.TimeProvider;
import exceptions.FrameworkException;

/**
 * Generates and verifies TOTP (RFC 6238) codes for automating a 2FA login step, the same
 * algorithm a real authenticator app (Google Authenticator, Authy, etc.) implements — given the
 * same Base32 shared secret the app under test shows during 2FA enrollment, this produces the
 * exact 6-digit code that app would be showing right now.
 */
public final class TotpGenerator {

    private static final int TIME_PERIOD_SECONDS = 30;
    private static final CodeGenerator CODE_GENERATOR = new DefaultCodeGenerator();
    private static final TimeProvider TIME_PROVIDER = new SystemTimeProvider();
    private static final CodeVerifier CODE_VERIFIER = new DefaultCodeVerifier(CODE_GENERATOR, TIME_PROVIDER);

    private TotpGenerator() {
    }

    /** A fresh Base32 shared secret — the same kind a real app would encode into a 2FA enrollment QR code. */
    public static String generateSecret() {
        SecretGenerator secretGenerator = new DefaultSecretGenerator();
        return secretGenerator.generate();
    }

    /** The current 6-digit TOTP code for the given Base32 secret. */
    public static String currentCode(String base32Secret) {
        try {
            long counter = TIME_PROVIDER.getTime() / TIME_PERIOD_SECONDS;
            return CODE_GENERATOR.generate(base32Secret, counter);
        } catch (CodeGenerationException e) {
            throw new FrameworkException("❌ Could not generate a TOTP code", e);
        }
    }

    /** True if the given code is currently valid for the given secret (allowing DefaultCodeVerifier's small clock-drift window). */
    public static boolean isValid(String base32Secret, String code) {
        return CODE_VERIFIER.isValidCode(base32Secret, code);
    }
}
