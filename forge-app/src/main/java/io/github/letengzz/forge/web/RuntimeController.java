package io.github.letengzz.forge.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Small probe that makes the virtual-thread setting observable at runtime.
 */
@RestController
@RequestMapping("/api/system")
public class RuntimeController {

    @GetMapping("/thread")
    public Map<String, String> thread() {
        return Map.of("thread", Thread.currentThread().toString());
    }
}
