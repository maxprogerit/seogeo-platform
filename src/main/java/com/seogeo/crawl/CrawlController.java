package com.seogeo.crawl;

import com.seogeo.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class CrawlController {

    private final CrawlService crawlService;
    private final CurrentUser currentUser;

    public CrawlController(CrawlService crawlService, CurrentUser currentUser) {
        this.crawlService = crawlService;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/sites/{siteId}/crawls")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CrawlDtos.CrawlResponse start(@PathVariable UUID siteId,
                                         @Valid @RequestBody(required = false) CrawlDtos.StartCrawlRequest req) {
        Integer maxPages = req == null ? null : req.maxPages();
        return CrawlDtos.CrawlResponse.from(crawlService.start(currentUser.tenantId(), siteId, maxPages));
    }

    @GetMapping("/api/sites/{siteId}/crawls")
    public List<CrawlDtos.CrawlResponse> list(@PathVariable UUID siteId) {
        return crawlService.listForSite(currentUser.tenantId(), siteId).stream()
                .map(CrawlDtos.CrawlResponse::from).toList();
    }

    @GetMapping("/api/crawls/{crawlId}")
    public CrawlDtos.CrawlResponse get(@PathVariable UUID crawlId) {
        return CrawlDtos.CrawlResponse.from(crawlService.get(currentUser.tenantId(), crawlId));
    }

    @GetMapping("/api/crawls/{crawlId}/pages")
    public Map<String, Object> pages(@PathVariable UUID crawlId,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "50") int size) {
        var result = crawlService.pages(currentUser.tenantId(), crawlId,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 200)));
        return Map.of(
                "items", result.map(CrawlDtos.PageResponse::from).getContent(),
                "page", result.getNumber(),
                "totalItems", result.getTotalElements(),
                "totalPages", result.getTotalPages());
    }
}
