# Things to change in production

Local defaults that are fine for `docker compose up` on a laptop but must change before the AWS deploy.
Add an entry whenever you introduce a local-only shortcut. Each entry says what to change and why.

## Profiles
- Each service's base `application.yml` is the production configuration: no fallback secrets, cookies only over
  HTTPS. A missing required value stops startup instead of running with a local shortcut.
- Local shortcuts live in `application-dev.yml`. `docker-compose.yml` sets `SPRING_PROFILES_ACTIVE=dev`; in
  IntelliJ, put `dev` in the run configuration's Active profiles.
- **Production:** run with no profile (or `prod`), **never `dev`**. There is no `application-prod.yml` yet because
  nothing is production-only; add one when something is.

## auth-service

### JWT signing key
- **Local:** the dev profile sets `app.jwt.generate-key: true`, so auth-service generates a temporary key pair in
  memory at every start. Nothing secret is needed, but every restart invalidates issued access tokens.
- **Production:** without the dev profile the flag is `false`. Create one key pair and give auth-service:
  - `APP_JWT_PRIVATE_KEY`: the contents of `private.pem` (one line or several both work)
  - `APP_JWT_KEY_ID`: a name for the key, for example `2026-11`

  ```bash
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out private.pem
  ```
- Only auth-service gets the private key. The other services need nothing secret: they fetch the public key
  from auth-service's `/oauth2/jwks`.
- Never commit `private.pem`. Store it in the environment settings of the deploy target or a secret store.
- If neither a key nor the flag is set, auth-service refuses to start. That is on purpose.

### OAuth: public URL, gateway client secret, session cookie
- **Local:** the dev profile falls back to `http://localhost:3000` for the public URL (the issuer in every token,
  and the base of the gateway's redirect URI), `local-gateway-secret` for the client secret, and allows the session
  cookie over plain HTTP.
- **Production:**
  - `APP_PUBLIC_URL`: the site's own `https://` origin, exactly as the browser sees it, no trailing slash.
    auth-service refuses to start without it.
  - `APP_OAUTH_GATEWAY_CLIENT_SECRET`: a long random value (`openssl rand -base64 32`), given to auth-service and
    the gateway alike. auth-service refuses to start without it.
  - The login session cookie is HTTPS-only by default; nothing to set.

### Rate limits and the client IP
- Login (10 per minute) and register (10 per hour) are limited per client IP, in memory. One auth-service
  instance is assumed: with several, each counts on its own, so the real limit multiplies.
- The client IP comes from the gateway's `X-Forwarded-For` (`server.forward-headers-strategy: native`), which
  auth-service trusts from any private-network address. **auth-service must only be reachable through the
  gateway** (never publish its port or open it in a security group), or a caller could pick its own IP.

### Dev admin account
- **Local:** the dev profile creates one ADMIN account at startup if no account has its email
  (`admin@levddit.local` / `admin-password`, `app.dev-admin.*`, overridable with `APP_DEVADMIN_*`), so admin
  endpoints can be tried with a real token on a fresh database. An existing account is never changed.
- **Production:** nothing to set or remove: the code only exists in the dev profile. Because the password is in the
  repo, never run the dev profile anywhere others can reach. The first real admin is the bootstrap admin below.

### First admin account (bootstrap admin)
A fresh database has no admin, and only an admin can create another one. `BootstrapAdminAccount` creates the first
one at startup from `app.bootstrap-admin.username`, `.email` and `.password`. It does nothing while any ADMIN exists,
never promotes an existing account with that email or username, and stops startup if the values break the
registration rules. Locally the settings are unset, so it never runs.

On AWS the values come from the `levddit/bootstrap-admin` secret, which auth-service imports itself as `optional:`
(Terraform creates it empty). Once:
1. Put the value in: `aws secretsmanager put-secret-value --secret-id levddit/bootstrap-admin --secret-string file://admin.json`
   with `{"username": "...", "email": "...", "password": "..."}` (password at least 12 characters). Delete the local
   file afterwards.
2. Restart auth-service: `aws ecs update-service --cluster levddit --service auth-service --force-new-deployment`.
   Its log says `Created bootstrap admin account ...`.
3. Log in and change the password on the profile page, so the one in the secret no longer works.

Leave the secret in place afterwards. If you do delete it, force a new auth-service deployment right after: the
secret poller (every 30 s) fails on a secret that loaded at startup and is gone, and while it fails it also stops
picking up RDS password rotations.

## gateway

### Sessions and the OAuth client
- The gateway keeps each browser's session, and with it the user's tokens, in Postgres (schema `gateway`), so it
  needs the same `SPRING_DATASOURCE_*` settings as the services.
- **Production:**
  - `APP_PUBLIC_URL`: the same `https://` origin as auth-service's. The login and logout redirects are built on it.
    The gateway refuses to start without it.
  - `APP_OAUTH_GATEWAY_CLIENT_SECRET`: the same value auth-service has.
  - The session cookie is HTTPS-only by default; nothing to set.
- Sessions expire after 30 minutes without a request (Spring's default). Expired rows are deleted by Spring Session
  itself.

### Admin endpoint masking
- The gateway conceals `/api/admin` and `/api/admin/**` from anonymous callers and non-admins with its normal
  `404` error response, before CSRF validation or proxying. This includes unknown paths in that namespace.
  Admins must log in through the existing login flow first.
- The gate resolves (and when necessary refreshes) the session's access token, validates its signature, issuer,
  timestamps and subject, and checks its `roles` claim. It does not use the login-time ID-token roles returned
  by `/api/me`. An admin request relays exactly the checked token to auth-service; downstream JWT checks remain.
- Access-token validation fetches public keys from `${AUTH_SERVICE_URL}/oauth2/jwks` and caches them. No new secret,
  database lookup of user roles, session store, or deployment component is required. Keep this endpoint internally
  reachable from the gateway. The current shared JWT contract does not enforce service audiences.
- A rejected refresh ends the gateway session and returns `404` on admin paths. A token refresh or key-fetch
  infrastructure failure returns `503` with `Retry-After: 5`, keeping the session for retry.
- Role changes are visible to the mask when the access token refreshes (the existing 15-minute token lifetime,
  with Spring's refresh skew), or after a full logout/login. This is not immediate role revocation. `/api/me`
  still reads the session's OIDC principal and can display old roles until a new login.
- Masked errors use `sendError(404)`, letting Boot render the same JSON/HTML as an ordinary gateway missing route,
  including the original request path. Both paths keep the existing SPA CSRF-cookie behavior and security cache
  headers (`no-store`). Do not enable error-message/exception disclosure or add admin-only response headers.
- Scope is the dedicated admin API namespace. Community admin operations still share public resource paths and
  retain their existing behavior. Services must stay private and enforce permissions independently. Masking does
  not rate-limit probes, and no artificial delay or dummy database work is added.

### One origin: who routes the gateway's paths
- The browser only ever talks to `APP_PUBLIC_URL`. Locally that's the frontend's nginx (`frontend/nginx.conf`) or
  the Vite dev server, which forward `/api/`, `/oauth2/`, `/login/oauth2/`, `/logout`, `/connect/` and
  `/.well-known/` to the gateway and serve React for everything else.
- **AWS (Fargate behind an ALB):** the load balancer does this instead, with a listener rule sending those paths to
  the gateway's target group. If React is served from S3, CloudFront is the front door: those paths go to the ALB,
  everything else to S3. nginx's proxying is never used there. Swagger's paths stay out: it is off in production.

### Trusted proxies
- **Base config:** `trusted-proxies` trusts only loopback. **Local:** the dev profile also trusts Docker's private
  ranges, because the frontend's nginx sits in front of the gateway. The gateway drops an untrusted caller's own
  `X-Forwarded-For` and sends the address it saw.
- **AWS (Fargate behind an ALB):** the gateway sees the ALB's private addresses for every request, so without this
  every user would share one login rate limit. Set `SPRING_CLOUD_GATEWAY_SERVER_WEBMVC_TRUSTEDPROXIES` to the VPC's
  CIDR (for example `10\.0\..*`). That is safe because the gateway's security group only lets the ALB in. The ALB
  appends the client's address to `X-Forwarded-For` itself.
- **With CloudFront in front of the ALB:** the ALB sees CloudFront's address, not the user's. Take the client
  address from `CloudFront-Viewer-Address` or trust CloudFront's ranges, or users behind one edge share a rate limit.
- Either way, check with a real request through the whole chain which address reaches auth-service before relying
  on it.

## Database

### Credentials
- **Local:** `docker-compose.yml` falls back to `reddit` / `reddit_local` when `.env` does not override them.
- **Production:** RDS generates the master password and stores it in a Secrets Manager secret it owns; the
  username and password reach the apps through `SPRING_CONFIG_IMPORT` in the ECS environment. Secrets Manager's
  managed rotation runs every 7 days by default. Each app polls the secret every 30 s and updates its Hikari pool
  in place, so rotation needs no redeploy. Variables that do not come from a secret (service URLs, JWKS URI,
  bucket, region, trusted proxies) stay as plain ECS environment variables and change with a new task definition.
  Never rely on the compose defaults.

### Published port
- **Local:** Postgres is published on `5432` so you can connect from the host.
- **Production:** do not publish the database port. Only the services should reach it.

## community-service and post-service

### Access tokens
- Both services check auth-service's access tokens themselves (`security-convention.md`): the signature with the
  public key from auth-service's `/oauth2/jwks`, and the `iss` claim against the public URL.
- **Local:** the dev profile falls back to `http://localhost:8081/oauth2/jwks` and `http://localhost:3000`;
  `docker-compose.yml` sets `AUTH_JWKS_URI=http://auth-service:8081/oauth2/jwks`.
- **Production:**
  - `AUTH_JWKS_URI`: auth-service's internal address plus `/oauth2/jwks`. Nothing secret. The services refuse to
    start without it.
  - `APP_PUBLIC_URL`: the same `https://` origin as auth-service's, or every token is rejected (`iss` mismatch).
    The services refuse to start without it.

## community-service

### Internal endpoints
- Internal endpoints (`/internal/`) rely on network isolation; community-service must never be exposed publicly and gateway must never route `/internal/`.
- **Production:** keep community-service inside the private network only: do not publish its port and do not add a
  `/internal/**` route to the gateway. These calls carry no user token and no service secret, so the network boundary
  is the only control.

### post-service client
- Shutting a community down calls post-service's `POST /internal/posts/communities/{id}/remove` with the acting admin's
  id in `X-Actor-Id`. post-service soft-removes the community's posts, so they disappear from every feed. No answer,
  a timeout or a 5xx is a 503 `POST_SERVICE_UNAVAILABLE`: the shutdown rolls back and nothing is half-deleted.
- post-service persists a per-community barrier (`community_post_barriers`, Flyway `V4`) in the same transaction as the
  bulk removal. Post creation locks that row inside its own write transaction, so a request that passed the
  community checks before the shutdown either commits before the removal (and is removed with the rest) or is
  rejected with 422 `COMMUNITY_UNAVAILABLE`. No post can be inserted after the removal has committed.
- **Local:** `docker-compose.yml` sets `POST_SERVICE_URL=http://post-service:8083`; the dev profile falls back to
  `http://localhost:8083`. community-service does **not** depend on post-service at startup (that would be a cycle).
- **Production:**
  - `POST_SERVICE_URL`: post-service's internal address. The service refuses to start without it.
  - Timeouts default to 1 s to connect and 2 s to answer; `APP_POSTSERVICE_CONNECTTIMEOUT` and
    `APP_POSTSERVICE_READTIMEOUT` (e.g. `500ms`, `3s`) change them.
  - The call carries no token: community-service must reach post-service over the private network (see
    post-service, "Internal endpoints"). Keep both services off the public internet.

## post-service

### Internal endpoints
- Internal endpoints (`/internal/`) rely on network isolation; post-service must never be exposed publicly and
  gateway must never route `/internal/**`. These calls carry no user token and no service secret, so the network
  boundary is the only control.

### S3
- **Local:** the dev profile points post-service at Moto, a fake S3 (`localhost:5000`; compose sets
  `APP_S3_ENDPOINT=http://moto:5000`), with Moto's `test` key pair.
- **Production:** no endpoint and no keys, so the AWS SDK uses real S3 with the ECS task role. Set
  `S3_BUCKET` and `AWS_REGION` if they differ from the defaults (`levddit-post-images`, `eu-central-1`).
- **Upload size:** `POST /api/posts` accepts up to 3 images of 5 MB each (`spring.servlet.multipart.*`, 16 MB per
  request). Any proxy in front of the gateway (load balancer, ingress, nginx) must allow request bodies of at least
  16 MB, or uploads fail there with 413 before reaching the service.

### community-service client
- Creating a post asks community-service whether the community is active (`GET /internal/communities/{id}`) and
  whether the caller has joined it (`GET /internal/communities/{id}/members/{userId}`). 404 means no (422
  `COMMUNITY_UNAVAILABLE` or 403 `NOT_COMMUNITY_MEMBER`). No answer, a timeout or a 5xx is a 503
  `COMMUNITY_SERVICE_UNAVAILABLE`: the post is refused, never accepted unchecked.
- **Local:** `docker-compose.yml` sets `COMMUNITY_SERVICE_URL=http://community-service:8082`; the dev profile falls
  back to `http://localhost:8082` for runs from the IDE.
- **Production:**
  - `COMMUNITY_SERVICE_URL`: community-service's internal address. The service refuses to start without it.
  - Timeouts default to 1 s to connect and 2 s to answer; `APP_COMMUNITYSERVICE_CONNECTTIMEOUT` and
    `APP_COMMUNITYSERVICE_READTIMEOUT` (e.g. `500ms`, `3s`) change them.
  - The calls carry no token: post-service must reach community-service over the private network (see
    community-service, "Internal endpoints").
