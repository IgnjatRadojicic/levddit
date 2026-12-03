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
- Dedicated admin APIs use the stable demo prefix in `config/admin-api.properties`.
  The old `/api/admin` prefix has no route. This 128-bit random suffix is an obscurity layer, not a credential.
  CSRF runs first: protected writes without a valid token return `403`, just like writes to unknown API paths.
  With valid CSRF (or a safe method), anonymous callers and non-admins receive the gateway's normal `404`.
  This includes unknown paths in the namespace. Admins must log in through the existing login flow first.
- The admin frontend is a separate build (`frontend/dist-admin/`), uploaded only to the private admin S3
  bucket under `admin-app/`. `/admin` and the known `/admin/users`, `/admin/communities`, `/admin/posts`
  entry routes authorize the existing gateway session, issue five-minute CloudFront signed cookies, and redirect
  to `/admin-app/` and its child routes. Query strings survive this redirect. The gateway JAR/image contains no
  admin frontend. The public `frontend/dist/` must never include the protected build; `npm run build` checks
  that the public output does not contain the admin API prefix.
- CloudFront's restricted `/admin-app/*` behavior must precede `/admin*`. It uses its own S3 origin, OAC, trusted
  key group and SPA rewrite. HTML, JavaScript, CSS and other files all require a valid signed policy, including
  cache hits. The signed policy grants only `https://<APP_PUBLIC_URL host>/admin-app/*`; cookies are host-only,
  Secure, HttpOnly, SameSite=Lax and scoped to `/admin-app/`. The gateway authorization/redirect and renewal
  responses are never cached. Direct unauthorized CDN requests return 403; gateway entry requests remain 404.
- The app renews through CSRF-protected `POST /admin/access`, before expiry and when a tab resumes. The response
  contains `expiresAt` in epoch milliseconds. Renewal uses the same session/access-token ADMIN check as entry;
  CDN cookies never authorize API calls. An already-issued grant may survive logout/demotion until expiry,
  and downloaded code cannot be revoked. Existing role freshness follows the access-token lifetime, not the
  five-minute CDN grant. If a full document reload encounters an expired grant, reopen `/admin` (or its known
  child entry path) to authorize again.
- Local IDE/Maven runs use the `dev` profile only: build the frontend first and set
  `ADMIN_UI_LOCATION=file:/absolute/path/to/frontend/dist-admin/` (include the trailing slash). The gateway
  serves those files at `/admin-app/` after checking ADMIN; no CloudFront key or signed cookie is needed locally.
  Docker Compose builds the `admin-artifacts` frontend target into a shared volume before the gateway starts.
  Run `docker compose up --build`; the gateway mounts the files read-only, separate from its image/JAR.
  Gateway, auth-service and frontend Docker builds use repository-root contexts so they can read shared
  `config/admin-api.properties`. Only frontend builds need `APP_PUBLIC_URL` for SEO metadata.
- Demo Swagger/OpenAPI remains available wherever the `dev` profile is enabled and reveals the demo prefix.
  The checked-in prefix is also visible to repository readers. Before actual use, close documentation and
  rotate `app.admin-api-prefix` in that file;
  rebuild and deploy these components together. Rotation does not replace server-side ADMIN authorization.
- The gate resolves (and when necessary refreshes) the session's access token, validates its signature, issuer,
  timestamps and subject, and checks its `roles` claim. It does not use the login-time ID-token roles returned
  by `/api/me`. An admin request relays exactly the checked token to auth-service; downstream JWT checks remain.
- Access-token validation fetches public keys from `${AUTH_SERVICE_URL}/oauth2/jwks` and caches them. The masking check needs no database lookup of user roles or separate session store. The CDN signer uses its
  own Secrets Manager key, separate from auth-service token signing. Keep this endpoint internally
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

### Admin CDN signing keys and rollout

Provisioning is explicit: no private signing key is generated by Terraform or committed to Git. Before production
rollout, generate a dedicated 2048-bit RSA key pair on a secure machine (PKCS#8 private PEM):

```sh
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out admin-cdn-private.pem
openssl pkey -in admin-cdn-private.pem -pubout -out admin-cdn-public.pem
```

1. Set Terraform `admin_cdn_public_keys` to a map whose `initial` entry contains the public PEM text
   and `admin_cdn_active_key = "initial"`. CI reads repository variables `ADMIN_CDN_PUBLIC_KEYS` (the same map
   encoded as JSON, PEM newlines escaped as `\n`) and `ADMIN_CDN_ACTIVE_KEY`. These public values are not secrets.
   Existing AWS plan/apply roles must allow the new CloudFront public-key/key-group and S3/Secrets Manager resources.
2. Create the secret, with its value, outside Terraform before the first apply (the apply also updates the running
   ECS gateway service, so a missing or empty secret would prevent replacement tasks from starting):
   `aws secretsmanager create-secret --name levddit/admin-cdn-private-key --secret-string file://admin-cdn-private.pem`
   (replace `levddit` if the project prefix differs). `infra/imports.tf` then adopts it into Terraform on the next
   apply; delete that file once the apply has succeeded. Plans fail until the secret exists. Keep the private key
   out of Terraform inputs/state and GitHub variables. (Done for the current environment, key `initial`.)
3. Set repository `ADMIN_FRONTEND_BUCKET` from Terraform output `admin_frontend_bucket_name`; existing
   `AWS_FRONTEND_DEPLOY_ROLE_ARN`, `FRONTEND_BUCKET`, `CLOUDFRONT_DISTRIBUTION_ID`, and `APP_PUBLIC_URL` remain required.
   Run Frontend CI manually on main to publish both builds after configuring the bucket (it also runs
   automatically on frontend/config/workflow changes). Deploy the new gateway image/task definition after the matching
   private key is present and the admin build has been uploaded. Merely applying Terraform does not upload assets.
4. Smoke-test anonymous/user entry (404), admin entry (three scoped cookies and redirect), direct CDN denial (403),
   a deep-link refresh, CSRF rejection on renewal, successful renewal, logout, and independent API authorization.
   Repeat the direct asset request after warming its edge cache to confirm the access restriction still applies.

For rotation, add the new public key alongside the old key and apply first, keeping the old active key.
Then update the private-key secret to the new PEM, switch `admin_cdn_active_key`, and apply to replace the
gateway tasks. Do not restart old task definitions between updating the secret and applying the new key ID. ECS injects the public-key ID and
private PEM at startup; replace tasks after changing either value. Keep both public keys trusted while any old
signer tasks run and for at least five minutes after the last old grant; remove the old key only afterward.
A mismatch fails closed. The signing key is independent of auth-service's JWT signing key.

The deploy job uploads assets before HTML and retains old hashed chunks for open tabs. Admin browser caches
revalidate (`max-age=0`), while CloudFront may cache assets for one day (`s-maxage=86400`); HTML uses `no-store`.
Avoid deleting old current asset objects during deploys. A separate maintenance cleanup may delete sufficiently
old, unreferenced chunks after the supported open-tab/rollback window; S3's noncurrent-version expiry alone does
not delete retained current chunks.

### One origin: who routes the gateway's paths
- The browser only ever talks to `APP_PUBLIC_URL`. Locally that's the frontend's nginx (`frontend/nginx.conf`) or
  the Vite dev server, which forward `/api/`, `/oauth2/`, `/login/oauth2/`, `/logout`, `/connect/` and
  `/.well-known/` to the gateway and serve React for everything else.
- **AWS:** CloudFront is the front door and routes by path: the paths above go to the ALB, everything else to the
  public-app S3 bucket, except `/admin-app/*`, which uses the restricted admin S3 origin. The ALB does not route by path; its listener forwards only requests carrying the secret
  `X-Origin-Verify` header to the gateway's target group (everything else gets 403). nginx's proxying is never used
  there. Swagger's paths stay out: it is off in production.

### Trusted proxies
- **Base config:** `trusted-proxies` trusts only loopback. **Local:** the dev profile also trusts Docker's private
  ranges, because the frontend's nginx sits in front of the gateway. The gateway drops an untrusted caller's own
  `X-Forwarded-For` and sends the address it saw.
- **AWS (Fargate behind an ALB):** the gateway sees the ALB's private addresses for every request, so without this
  every user would share one login rate limit. Set `SPRING_CLOUD_GATEWAY_SERVER_WEBMVC_TRUSTEDPROXIES` to the VPC's
  CIDR (for example `10\.0\..*`). That is safe because the gateway's security group only lets the ALB in. The ALB
  appends the client's address to `X-Forwarded-For` itself.
- **With CloudFront in front of the ALB:** the ALB sees CloudFront's address, not the user's. CloudFront adds
  `CloudFront-Viewer-Address` (the API behavior's `AllViewerExceptHostHeader` policy forwards it). The gateway's
  `CloudFrontViewerAddressFilter` trusts that header only when the immediate peer is one of the `trusted-proxies`
  addresses (the ALB in AWS), substitutes the viewer's IP for the request's remote address, and lets the normal
  `X-Forwarded-For` handling carry it to auth-service. A viewer cannot choose the value: CloudFront overwrites a
  viewer-supplied header, and the gateway ignores the header from any other peer.
- Either way, check with a real request through the whole chain which address reaches auth-service before relying
  on it.

### CloudFront: the public origin
- **Local:** nginx or the Vite dev server serves React and proxies the gateway paths above to it.
- **AWS:** one CloudFront distribution is the only public endpoint. Its behaviors send the paths above to the ALB
  (with the `X-Origin-Verify` header the listener requires) and everything else to a private S3 bucket via OAC.
- `APP_PUBLIC_URL` on all five services is set by Terraform to `https://<cloudfront-domain>` (the
  `cloudfront_domain_name` output), or to `https://<custom_domain>` when one is configured. It is also the JWT issuer
  and the base of the OAuth redirect URI, so keep it stable once tokens have been issued.
- **Custom domain:** set `custom_domain` and `acm_certificate_arn` (the certificate must be in `us-east-1`, where
  CloudFront looks for certificates), point a DNS CNAME or Route 53 alias for that domain at
  `cloudfront_domain_name`, and apply. Terraform adds the alias and the certificate to the distribution, and
  `APP_PUBLIC_URL` follows automatically. This stack does no hosted-zone lookup: create the DNS record yourself.
- The API is uncached, except `GET /api/posts/*/images/*`: CloudFront caches those bytes by URL for up to a day,
  using the `Cache-Control` header post-service already returns.
- The build has two HTML entry points. A viewer-request function maps `/welcome` and `/welcome/` to
  `/welcome/index.html` and other extensionless paths to `/index.html`.
- Deploys: push to `main` runs `frontend.yml`, which uploads the tested `dist/` to the frontend bucket and
  invalidates `/*`. Set the repository variables `AWS_FRONTEND_DEPLOY_ROLE_ARN`, `FRONTEND_BUCKET` and
  `CLOUDFRONT_DISTRIBUTION_ID` from the Terraform outputs.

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

## community-service, post-service and notification-service

### Access tokens
- These services check auth-service's access tokens themselves (`security-convention.md`): the signature with the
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
- **Local:** `APP_S3_ENDPOINT=http://moto:5000` points post-service at Moto, a fake S3.
- **Production:** remove `APP_S3_ENDPOINT` so the AWS SDK uses real S3. Terraform already sets `S3_BUCKET`
  to the `media_bucket_name` output. The `levddit-post-images` default in `application.yml` is only for Moto:
  real bucket names include the account ID. `AWS_REGION` defaults to `eu-central-1`. The post-service task
  uses the per-service ECS task role (`ecs_task_role_arns["post-service"]`), which grants read/write/delete
  on that bucket.
- **Deleting images:** the media bucket is versioned. Deleting an image adds a delete marker and leaves the previous
  bytes as a noncurrent version until the 30-day lifecycle rule removes them; the rule then removes the leftover
  delete marker. CloudFront can also serve a cached copy for up to 24 hours. If an image must disappear immediately,
  that needs a separate change: delete all object versions and invalidate the URL.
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

## notification-service

- Runs internally on port `8084`; the gateway reserves `/api/notifications/**` and uses
  `NOTIFICATION_SERVICE_URL=http://notification-service:8084` in Compose and ECS.
- Uses the shared database credentials with its own `notification` schema, managed by Flyway.
- Requires `AUTH_JWKS_URI` and `APP_PUBLIC_URL` in production, like the other resource servers.
- `/actuator/health` is public for ECS health checks; application routes require a valid access token.
  Swagger is available through `/api-docs/notification` at the gateway only in the dev profile.
- This is infrastructure integration only: notification APIs, recipient ownership checks, event delivery
  and frontend behavior still need implementation.

## Notifications (SQS and SES)

### Event queue
- post-service and auth-service report events (comments, removals, upvote milestones, bans, registrations) to one SQS
  queue that notification-service reads. A message that fails 5 times moves to a dead-letter queue, kept 14 days.
- **Production:** Terraform sets `NOTIFICATION_QUEUE_NAME` on both producers and on notification-service. No endpoint
  and no keys: the producers' task roles may only send to that queue; notification-service's may only receive,
  change visibility and delete on it. The dead-letter queue is handled by hand. The queue URLs are the
  `notification_queue_url` and `notification_dlq_url` outputs.
- notification-service also gets `AUTH_SERVICE_URL` (user email and username lookups over `/internal`, no token, so
  it must stay on the private network) and `AWS_REGION`.

### Email (SES)
- Emails are sent from one Gmail address, verified in SES by email, with no DNS (`notification_sender_email`).
  Without a verified domain, receivers apply the sender domain's DMARC policy, so `@levi9.com` mail would be
  quarantined; Gmail's policy lets it through, though it can still land in spam.
- **Production:** Terraform sets `NOTIFICATION_SENDER_EMAIL` on notification-service. Its task role may call
  `ses:SendEmail` only with that address as the sender.
- The account is in the SES sandbox: it delivers only to addresses listed in `ses_verified_recipients`, at most 200
  emails a day. An email to anyone else is rejected, so notification-service must treat that as a permanent failure,
  not retry it. The set currently includes the project test recipients; each owner must click SES's verification link
  after Terraform creates the identity. Production access removes the recipient allowlist restriction.
- `ivanovic.marina.003@gmail.com` is included as a sandbox test recipient in Terraform. After apply, its owner must
  use AWS's 24-hour identity confirmation link before SES can deliver to it.
- **After an apply that adds an address:** AWS emails it a confirmation link, valid for 24 hours. Its owner clicks it
  once. Until then SES won't send from or to that address.
- Public registration sends a six-digit verification code, valid for 15 minutes. Auth-service stores only its BCrypt
  hash and blocks password login until verification. Local Compose routes SMTP to Mailpit (`http://localhost:8025`),
  so codes are visible in the local inbox; production continues to use SES.
