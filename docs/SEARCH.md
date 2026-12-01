# Search discovery

The gateway generates `/robots.txt` and `/sitemap.xml` using `APP_PUBLIC_URL`, the same canonical public origin used for authentication. No domain is inferred from the request's Host header. Local development uses the dev profile's `http://localhost:3000` default.

`/sitemap.xml` is a sitemap index. `/sitemap-pages.xml` lists the homepage, welcome page, and community directory. `/sitemap-posts-{page}.xml`, `/sitemap-communities-{page}.xml`, and `/sitemap-users-{page}.xml` list public records in pages of at most 1,000 URLs. Page numbers start at zero. Each request reads current service data; no frontend rebuild or scheduled generation is needed when content changes. Removed posts, inactive communities, and deleted users are excluded according to the services' public visibility rules. Only identifiers are fetched, not private user fields or full post bodies.

Utility pages such as sign-in, account settings, notifications, administration, and post submission are omitted from the sitemap and render a `noindex` directive. Public content APIs and frontend assets remain crawlable so search engines can render the React application. `robots.txt` blocks authentication protocol endpoints and developer documentation; it does not replace authorization.

## Deployment

Deploy the backend services and gateway together with the frontend and the Terraform routing update. CloudFront must route `/robots.txt` and `/sitemap*.xml` to the gateway ALB, rather than the frontend S3 bucket. Local nginx and Vite proxy those same paths. Existing deployments without this routing change will not serve the generated files correctly.

After deployment, check anonymously:

1. `/robots.txt` returns plain text with the production `/sitemap.xml` URL.
2. `/sitemap.xml` and every listed child sitemap return XML, not the React HTML shell or a login page.
3. A known public post, community, and profile render their content without a session.
4. Removed/deleted records are absent, and utility pages render `noindex`.

Submit the production `/sitemap.xml` URL to Google Search Console once the deployment is live. A sitemap aids discovery; it does not guarantee indexing. The app still uses client-side rendering, so crawlers must execute JavaScript to see forum content. Unknown routes still receive the SPA HTML response from hosting; proper HTTP 404 responses or server rendering would require a separate hosting change.

Reference: [Google's sitemap guidance](https://developers.google.com/search/docs/crawling-indexing/sitemaps/build-sitemap).
