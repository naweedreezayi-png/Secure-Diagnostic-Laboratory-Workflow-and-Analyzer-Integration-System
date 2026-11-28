package com.kabul.labworkflow.config;

import com.kabul.labworkflow.domain.QcRule;
import com.kabul.labworkflow.domain.Role;
import com.kabul.labworkflow.domain.TestDefinition;
import com.kabul.labworkflow.domain.User;
import com.kabul.labworkflow.repository.QcRuleRepository;
import com.kabul.labworkflow.repository.TestDefinitionRepository;
import com.kabul.labworkflow.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Seeds the demo data (six demo accounts, one test, QC rules) so the full
 * workflow can be exercised right after the first start.
 * <p>
 * <b>No shared, published password.</b> Earlier versions gave every demo
 * account the same well-known password (written in the README), so anyone who
 * had read the project could log in as the administrator - which is the
 * first thing an attacker tries ("default credentials", OWASP A07). Now:
 * <ul>
 *   <li>If the environment variable {@code SEED_PASSWORD} is set (12+
 *       characters), all demo accounts use that password.</li>
 *   <li>Otherwise every account gets its own random 16-character password,
 *       printed ONCE in the console when the account is created and saved to
 *       {@code data/initial-credentials.txt} (delete that file after you have
 *       noted the passwords).</li>
 *   <li>A database created by an older version that still contains an account
 *       with the old default password gets that password replaced at startup.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    /** The password every demo account used in earlier versions - never accepted any more. */
    private static final String LEGACY_DEFAULT_PASSWORD = "Password123!";

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    // Only characters that are harmless in cmd/PowerShell/URLs/JSON.
    private static final String SYMBOLS = "-_.+";

    private final UserRepository userRepository;
    private final TestDefinitionRepository testDefinitionRepository;
    private final QcRuleRepository qcRuleRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed.password:}")
    private String configuredPassword;

    private final SecureRandom random = new SecureRandom();
    private final List<String[]> issued = new ArrayList<>(); // {username, role, password, note}

    @Override
    public void run(String... args) {
        if (configuredPassword != null && !configuredPassword.isBlank() && configuredPassword.trim().length() < 12) {
            throw new IllegalStateException("SEED_PASSWORD must be at least 12 characters long.");
        }

        seedUser("clinician1", Role.CLINICIAN);
        seedUser("tech1", Role.LAB_TECHNICIAN);
        seedUser("verifier1", Role.VERIFIER);
        seedUser("admin1", Role.ADMINISTRATOR);
        seedUser("auditor1", Role.SECURITY_AUDITOR);
        // Patient portal demo account. Link this username to an order's
        // patientUsername field (see README) to see it in "My Results".
        seedUser("patient1", Role.PATIENT);

        if (testDefinitionRepository.count() == 0) {
            TestDefinition glucose = new TestDefinition(
                    "GLU", "Blood Glucose", "SERUM", "70", "110", "mg/dL", 60);
            testDefinitionRepository.save(glucose);

            qcRuleRepository.save(new QcRule("GLU", "RANGE", 20.0, 600.0, null));
            qcRuleRepository.save(new QcRule("GLU", "DELTA", null, null, 150.0));
            // Statistical (z-score) outlier check - only starts applying once
            // at least 5 released GLU results exist (see QcService).
            qcRuleRepository.save(new QcRule("GLU", "STATISTICAL", 3.0));
        }

        announceCredentials();
    }

    private void seedUser(String username, Role role) {
        Optional<User> existing = userRepository.findByUsername(username);
        if (existing.isEmpty()) {
            String password = nextPassword();
            userRepository.save(new User(username, passwordEncoder.encode(password), role));
            issued.add(new String[]{username, role.name(), password, "created"});
        } else if (passwordEncoder.matches(LEGACY_DEFAULT_PASSWORD, existing.get().getPasswordHash())) {
            String password = nextPassword();
            User user = existing.get();
            user.setPasswordHash(passwordEncoder.encode(password));
            userRepository.save(user);
            issued.add(new String[]{username, role.name(), password, "old default password replaced"});
        }
    }

    private boolean usingSharedPassword() {
        return configuredPassword != null && !configuredPassword.isBlank();
    }

    private String nextPassword() {
        return usingSharedPassword() ? configuredPassword.trim() : randomPassword();
    }

    private String randomPassword() {
        String all = UPPER + LOWER + DIGITS + SYMBOLS;
        List<Character> chars = new ArrayList<>();
        chars.add(pick(UPPER));
        chars.add(pick(LOWER));
        chars.add(pick(DIGITS));
        chars.add(pick(SYMBOLS));
        while (chars.size() < 16) {
            chars.add(pick(all));
        }
        Collections.shuffle(chars, random);
        StringBuilder sb = new StringBuilder();
        for (char c : chars) {
            sb.append(c);
        }
        return sb.toString();
    }

    private char pick(String alphabet) {
        return alphabet.charAt(random.nextInt(alphabet.length()));
    }

    private void announceCredentials() {
        if (issued.isEmpty()) {
            return;
        }
        StringBuilder banner = new StringBuilder();
        banner.append("\n==================== DEMO ACCOUNTS ====================\n");
        if (usingSharedPassword()) {
            banner.append("All accounts below use the password from your SEED_PASSWORD setting.\n");
        } else {
            banner.append("Passwords are random and are shown ONLY NOW. Note them down.\n");
        }
        for (String[] row : issued) {
            banner.append(String.format("  %-12s %-17s %s  (%s)%n", row[0], row[1],
                    usingSharedPassword() ? "<SEED_PASSWORD>" : row[2], row[3]));
        }
        banner.append("========================================================");
        log.warn(banner.toString());

        if (usingSharedPassword()) {
            return; // the user already knows this password; never write it to disk
        }
        try {
            Path dir = Paths.get("data");
            Files.createDirectories(dir);
            StringBuilder file = new StringBuilder();
            file.append("# Demo account passwords created ").append(Instant.now())
                    .append(" - delete this file after noting them.\n");
            for (String[] row : issued) {
                file.append(row[0]).append("  ").append(row[2]).append("  ").append(row[1]).append('\n');
            }
            Files.writeString(dir.resolve("initial-credentials.txt"), file.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            log.warn("The same list was saved to data/initial-credentials.txt (delete it after use).");
        } catch (IOException | RuntimeException e) {
            log.warn("Could not save data/initial-credentials.txt ({}). Use the list printed above.", e.toString());
        }
    }
}
