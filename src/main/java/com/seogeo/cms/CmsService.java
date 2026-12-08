package com.seogeo.cms;

import com.seogeo.common.NotFoundException;
import com.seogeo.site.Site;
import com.seogeo.site.SiteService;
import com.seogeo.site.UrlNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class CmsService {

    private final CmsConnectionRepository connections;
    private final SiteService siteService;
    private final WordPressClient wordPress;
    private final SecretCipher cipher;

    public CmsService(CmsConnectionRepository connections, SiteService siteService, WordPressClient wordPress,
                      SecretCipher cipher) {
        this.connections = connections;
        this.siteService = siteService;
        this.wordPress = wordPress;
        this.cipher = cipher;
    }

    /** Verifies the credentials against WordPress first; nothing is stored if they do not work. */
    @Transactional
    public CmsConnection connect(UUID tenantId, UUID siteId, String baseUrl, String username, String password) {
        Site site = siteService.get(tenantId, siteId);
        String root = UrlNormalizer.siteRoot(baseUrl).toString().replaceAll("/$", "");
        try {
            wordPress.verify(new WordPressClient.Credentials(root, username, password));
        } catch (CmsException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        connections.findBySiteIdAndTenantId(site.getId(), tenantId).ifPresent(connections::delete);
        connections.flush();
        return connections.save(new CmsConnection(tenantId, site.getId(), root, username, cipher.encrypt(password)));
    }

    @Transactional(readOnly = true)
    public Optional<CmsConnection> find(UUID tenantId, UUID siteId) {
        return connections.findBySiteIdAndTenantId(siteId, tenantId);
    }

    @Transactional(readOnly = true)
    public CmsConnection get(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return find(tenantId, siteId).orElseThrow(() -> new NotFoundException("No CMS connected to this site"));
    }

    @Transactional
    public void disconnect(UUID tenantId, UUID siteId) {
        connections.delete(get(tenantId, siteId));
    }

    public WordPressClient.Credentials credentials(CmsConnection c) {
        return new WordPressClient.Credentials(c.getBaseUrl(), c.getUsername(), cipher.decrypt(c.getSecretEncrypted()));
    }
}
