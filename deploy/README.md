# Hosting the public demo

One small VM runs everything: Caddy (HTTPS) → web (nginx + React) → app (Spring Boot) → Postgres, plus the demo site
the demo workspace crawls. CI builds the images and rolls them out on every push to `main`.

**Size:** 2 vCPU / 4 GB RAM is enough (app is capped at 1 GB, Postgres at 512 MB). Any provider with Docker works.

## 1. Server (once)

```bash
# Ubuntu 24.04, as root
curl -fsSL https://get.docker.com | sh
adduser --disabled-password --gecos "" deploy && usermod -aG docker deploy
mkdir -p /opt/seogeo && chown deploy:deploy /opt/seogeo
ufw allow OpenSSH && ufw allow 80 && ufw allow 443 && ufw --force enable
```

Create `/opt/seogeo/.env` from [`.env.example`](.env.example) (as `deploy`, `chmod 600 .env`). The OpenAI key goes
only into this file. Without a domain, use the free `sslip.io` name of the server IP: `DOMAIN=203-0-113-7.sslip.io`.

## 2. GitHub (once)

1. Make the three packages public, or the server cannot pull them: GitHub → your profile → Packages →
   `seogeo-platform-app`, `-web`, `-demo-site` → Package settings → Change visibility. They appear after the first
   CI run on `main`. (Alternative: `docker login ghcr.io` on the server with a token that has `read:packages`.)
2. Create an SSH key for CI and allow it on the server:
   ```bash
   ssh-keygen -t ed25519 -f seogeo-deploy -N ""            # on your machine
   ssh-keyscan SERVER_IP                                     # output = DEPLOY_KNOWN_HOSTS
   ```
   The `deploy` user has no password, so add the public key on the server as root:
   ```bash
   install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
   echo "PASTE seogeo-deploy.pub HERE" >> /home/deploy/.ssh/authorized_keys
   chown deploy:deploy /home/deploy/.ssh/authorized_keys && chmod 600 /home/deploy/.ssh/authorized_keys
   ```
3. Repository → Settings → Environments → New environment `demo`, add secrets:
   `DEPLOY_HOST` (server IP), `DEPLOY_USER` (`deploy`), `DEPLOY_SSH_KEY` (content of `seogeo-deploy`),
   `DEPLOY_KNOWN_HOSTS` (ssh-keyscan output).
4. Repository → Settings → Secrets and variables → Actions → Variables: `DEPLOY_ENABLED=true`,
   `DEMO_DOMAIN=<the DOMAIN from .env>`.

Push to `main` (or re-run the workflow): tests → images → deploy → smoke test on `https://DOMAIN/api/meta`.

## Guard rails on the public demo

- Sign-up is off: visitors use the shared demo workspace only.
- `LLM_GLOBAL_DAILY_BUDGET_USD` caps AI spend for the whole server per UTC day (default $1); the demo workspace
  also has its own $2/day budget. Worst case with the default: about $30 per month.
- The demo workspace is rebuilt every Sunday 03:30 UTC (`DEMO_RESET_CRON`). With real OpenAI one rebuild costs
  about $0.30.
- The crawler's SSRF guard stays on; only the internal `demo-site` host is allowed.

## Operations

```bash
cd /opt/seogeo
docker compose ps
docker compose logs app --tail 100
docker compose exec postgres pg_dump -U seogeo seogeo | gzip > backup-$(date +%F).sql.gz
```

Roll back: re-run the CI deploy job of an older commit, or `IMAGE_TAG=<sha> docker compose up -d`.
