# Search discovery

The gateway generates `/robots.txt` and `/sitemap.xml` using `APP_PUBLIC_URL`, the same canonical public origin used for authentication. No domain is inferred from the request's Host header. Local development uses the dev profile's `http://localhost:3000` default.

On an index cache miss, the gateway reads only eligible record counts from `/api/posts/sitemap/count`, `/api/communities/sitemap/count`, and `/api/users/sitemap/count`. Each returns `{ "count": number }` from a database scalar count using the same eligibility predicate as its identifier query. The gateway rounds each count up into 1,000-entry child pages; zero records produce no child sitemap for that type. Child sitemap generation continues using the existing paginated identifier endpoints. Counts that are unavailable or invalid fail the index request rather than publishing a partial index. These calls do not change feed queries or normal app endpoints.

`/sitemap.xml` is a sitemap index. `/sitemap-pages.xml` lists the homepage, welcome page, and community directory. `/sitemap-posts-{page}.xml`, `/sitemap-communities-{page}.xml`, and `/sitemap-users-{page}.xml` list public records in pages of at most 1,000 URLs. Page numbers start at zero. Generation reads current service data; no frontend rebuild or scheduled generation is needed when content changes. Removed posts, inactive communities, and deleted users are excluded according to the services' public visibility rules. Only identifiers are fetched, not private user fields or full post bodies.

Utility pages such as sign-in, account settings, notifications, administration, and post submission are omitted from the sitemap and render a `noindex` directive. Public content APIs and frontend assets remain crawlable so search engines can render the React application. `robots.txt` blocks authentication protocol endpoints and developer documentation; it does not replace authorization.

## Gateway sitemap cache

Each gateway instance caches successfully generated XML documents in memory using Caffeine. Documents are loaded on demand, and concurrent requests for the same document share generation. Entries expire after five minutes from generation; reads do not extend their lifetime. Weighted eviction limits retained XML to approximately 20 MiB, measured as UTF-8 bytes. This weight excludes JVM object and cache bookkeeping overhead.

The gateway configuration accepts these overrides:

| Property | Environment variable | Default | Purpose |
| --- | --- | --- | --- |
| `app.sitemap.cache.ttl` | `SITEMAP_CACHE_TTL` | `5m` | Maximum document age; use a positive duration. |
| `app.sitemap.cache.maximum-weight-bytes` | `SITEMAP_CACHE_MAXIMUM_WEIGHT_BYTES` | `20971520` | Maximum retained XML weight; use a positive byte count. |

Failures and invalid page requests are not cached. Responses remain `Cache-Control: no-store`: only XML strings are reused, never response objects, cookies, sessions, or request data. `robots.txt` is generated separately without caching. There is no shared cache or Redis dependency.

A deleted record may remain listed until the cached document expires. Public content endpoints continue enforcing removal immediately. A gateway restart clears that instance's cache. The index and child documents expire independently, so discovery reflects changes as their cached copies expire.

## Deployment

Deploy the backend services and gateway together with the frontend and the Terraform routing update. CloudFront must route `/robots.txt` and `/sitemap*.xml` to the gateway ALB, rather than the frontend S3 bucket. Local nginx and Vite proxy those same paths. Existing deployments without this routing change will not serve the generated files correctly.

For the count-only update, deploy service count endpoints before or together with the updated gateway. A gateway running the count-only implementation against older services returns an error after its cached index expires. The update requires no additional infrastructure or frontend changes.

After deployment, check anonymously:

1. `/robots.txt` returns plain text with the production `/sitemap.xml` URL.
2. `/sitemap.xml` and every listed child sitemap return XML, not the React HTML shell or a login page.
3. A known public post, community, and profile render their content without a session.
4. Removed/deleted records disappear from newly generated sitemaps (allow the configured cache TTL), and utility pages render `noindex`.

Submit the production `/sitemap.xml` URL to Google Search Console once the deployment is live. A sitemap aids discovery; it does not guarantee indexing. The app still uses client-side rendering, so crawlers must execute JavaScript to see forum content. Unknown routes still receive the SPA HTML response from hosting; proper HTTP 404 responses or server rendering would require a separate hosting change.

Reference: [Google's sitemap guidance](https://developers.google.com/search/docs/crawling-indexing/sitemaps/build-sitemap).
