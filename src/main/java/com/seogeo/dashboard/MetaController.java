package com.seogeo.dashboard;

import com.seogeo.llm.LlmProperties;
import com.seogeo.llm.LlmProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public facts the UI needs before login, such as whether AI answers are simulated. */
@RestController
public class MetaController {

    public record Meta(String llmProvider, boolean simulatedAi, String model, boolean demo, boolean registrationEnabled) {
    }

    private final Meta meta;

    public MetaController(LlmProvider provider, LlmProperties props, @Value("${app.demo.enabled:false}") boolean demo,
                          @Value("${app.auth.registration-enabled:true}") boolean registration) {
        this.meta = new Meta(provider.name(), provider.name().equals("mock"), props.model(), demo, registration);
    }

    @GetMapping("/api/meta")
    public Meta meta() {
        return meta;
    }
}
