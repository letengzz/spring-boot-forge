package io.github.letengzz.forge.wizard;

import java.util.UUID;
import org.springframework.stereotype.Component;

/** Process-scoped token: survives page reloads so a failed run can be retried in place. */
@Component
public class WizardSession {

    private final String token = UUID.randomUUID().toString();

    public String token() {
        return token;
    }
}
