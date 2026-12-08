package com.seogeo.cms;

import com.seogeo.auth.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
public class CmsController {

    private final CmsService cms;
    private final CurrentUser currentUser;

    public CmsController(CmsService cms, CurrentUser currentUser) {
        this.cms = cms;
        this.currentUser = currentUser;
    }

    public record ConnectRequest(@NotBlank @Size(max = 2048) String baseUrl, @NotBlank @Size(max = 200) String username,
                                 @NotBlank @Size(max = 200) String applicationPassword) {
    }

    /** The password is write-only: never returned. */
    public record ConnectionResponse(UUID id, String type, String baseUrl, String username, Instant verifiedAt) {
        static ConnectionResponse from(CmsConnection c) {
            return new ConnectionResponse(c.getId(), c.getType(), c.getBaseUrl(), c.getUsername(), c.getVerifiedAt());
        }
    }

    @PutMapping("/api/sites/{siteId}/cms")
    public ConnectionResponse connect(@PathVariable UUID siteId, @Valid @RequestBody ConnectRequest req) {
        return ConnectionResponse.from(cms.connect(currentUser.tenantId(), siteId, req.baseUrl(), req.username(),
                req.applicationPassword()));
    }

    @GetMapping("/api/sites/{siteId}/cms")
    public ConnectionResponse get(@PathVariable UUID siteId) {
        return ConnectionResponse.from(cms.get(currentUser.tenantId(), siteId));
    }

    @DeleteMapping("/api/sites/{siteId}/cms")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@PathVariable UUID siteId) {
        cms.disconnect(currentUser.tenantId(), siteId);
    }
}
