package io.github.letengzz.forge.platform.core;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Probe that makes the virtual-thread setting observable at runtime in any
 * delivery application that includes platform-core.
 */
@RestController
@RequestMapping("/api/system")
public class RuntimeController {

    @GetMapping("/thread")
    public Map<String, String> thread() {
        return Map.of("thread", Thread.currentThread().toString());
    }
}
