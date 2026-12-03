# Levddit frontend

React, TypeScript, Vite, React Router and Tailwind v4.

```bash
npm ci
npm run dev     # http://localhost:3000; gateway required for /admin
npm run lint
npm test        # unit tests (Vitest)
APP_PUBLIC_URL=https://forum.example npm run build # public dist/ and protected dist-admin/
```

## Public metadata

`APP_PUBLIC_URL` configures the frontend's canonical and Open Graph origin at build time. Use the same HTTP(S) origin as the backend's `APP_PUBLIC_URL`, without a path, credentials, query, or fragment. Set it in the build environment or `frontend/.env.local`. Development defaults to `http://localhost:3000`; production builds require an explicit value. Only this public origin is embedded in the frontend; other backend environment settings are not exposed.

Frontend CI reads the GitHub repository variable `APP_PUBLIC_URL`. Set it to the deployed backend's public origin before merging to `main`: a main build fails if it is missing. Pull-request and develop checks use localhost if the variable is unavailable. This setting changes metadata URLs; routing, API calls, and authentication continue using their existing configuration. Updating it requires rebuilding the frontend.

`src/shared/seo/PageMetadata.tsx` renders one metadata set per active page using data already fetched by that page. Descriptions normalize whitespace and shorten at word boundaries to at most 160 characters. Meaningful view, search, sort, and pagination parameters are retained in canonical URLs; tracking parameters, fragments, and default page numbers are omitted. Loading/error states replace content metadata, and existing `noindex` directives remain independent. The default sharing image is the existing square Levi9 brand mark.

The welcome document retains its existing static title, description, and Open Graph tags; Vite adds its canonical URL and missing sharing tags using the same configured origin. Forum metadata is generated in JavaScript. Crawlers that do not run JavaScript still need a separately scoped initial-HTML solution for reliable post/community/profile previews.

References: [React metadata](https://react.dev/reference/react-dom/components/meta), [Vite environment configuration](https://vite.dev/guide/env-and-mode).

## Layout

- `src/app/`: entry point, router and layouts. `app/shell/` is the forum frame (top bar, sidebar, search)
  every forum screen renders in; sign-in and sign-up (`pages/auth`) render outside it.
- `src/pages/`: one folder per route (`home`, `community`, `auth`, `not-found`).
- `src/pages/welcome/` + `welcome/index.html`: the welcome page at `/welcome/`. It is a separate document,
  not a React Router route, so links to it reload the page. The 3D globe (three.js) loads lazily and only there.
  Its own building blocks live in `src/pages/welcome/ui/`: the hero and its entrance (`hero/`), the marketing
  nav, closing band and page shell (`layout/`), the made-up sample posts, replies and community chips
  (`samples/`), and the one-screen `Section`. Forum screens do not use them.
- `src/features/`: feature code shared by several pages, such as posts and communities.
- `src/shared/`: the theme, the primitives every screen uses (`Button`, `AppLink`, `Brand`), the API layer, config
  and helpers. Nothing here imports from `pages` or `features`.

Import from `src` with the `@/` alias, for example `import { routes } from '@/shared/config/routes'`.
All paths live in `src/shared/config/routes.ts`.

## Data

`src/shared/api/` is the only place that knows about the backend:

- `contracts/`: the request and response types, copied field for field from the Java DTOs
  (`*Response.java`, `*Request.java`). A field marked "contract gap" is a proposal the backend does not
  send yet; it changes once the team decides.
- `communities.ts`, `profile.ts`, `users.ts`, `admin.ts`, and `posts.ts` provide API functions for the screens.
- `http.ts`: the one `fetch` wrapper real requests go through: cookies, the `X-XSRF-TOKEN` header on writes,
  errors turned into `ApiError`.
- `errors.ts`: every failure is an `ApiError` with the backend's problem details (`status`, `errorType`, `errors`,
  and `retryAfter` when the server says to wait).
- `queryKeys.ts`: the TanStack Query keys. Screens read server data through `useQuery` hooks in `src/features`;
  the client in `src/app/queryClient.ts` decides what is retried (never a 4xx; a 503 waits for `Retry-After`)
  and asks "who's logged in" again after a session 401 (a wrong-password `INVALID_CREDENTIALS` is a field error).
- `mock/`: in-memory data still supports top posts and comment writes and votes. Post reads and post
  creation, editing, removal, and voting use the backend.

`auth.ts` uses real requests for the session, logout, sign-in, and sign-up. The gateway manages tokens
and CSRF protection for the browser session.

The owner's profile links to `/profile/change-password` and `/profile/delete-account`. These use the real
password and deletion endpoints in `users.ts`. Password changes keep the current session. Deletion clears
cached account data and follows the existing logout flow; if logout fails, only that step is retried.

## Administration

The admin area at `/admin` includes community management, user ban/unban, and post moderation.
The gateway serves the separately built `dist-admin` HTML and assets only to verified administrators.
Never publish `dist-admin` to the public frontend bucket. The Vite development server is for local use,
not a security boundary; `/admin` is proxied to the gateway and uses its installed admin build.

For IntelliJ or Maven runs, activate the gateway's `dev` profile and build the frontend once from `frontend/`:

```bash
APP_PUBLIC_URL=http://localhost:3000 npm run build
```

The gateway finds `frontend/dist-admin` automatically when its working directory is the project root, `gateway/`,
or a directory below either. Rebuild after changing the admin UI; `npm run dev` does not rebuild it. For a
different location, set `ADMIN_UI_LOCATION` to a directory resource URI with a trailing slash. Docker Compose
sets this to its mounted admin build.

See [the admin flow and backend coverage](docs/ADMIN.md) for supported operations and current API gaps.

## Styling

Visual decisions and their reasons are recorded in `docs/DESIGN.md`; anything it doesn't cover is asked
before it is built.


Tailwind v4 utilities, written on the elements. The stylesheets in `src/shared/styles/`:

- `theme.css`: the Levddit tokens (colours, fonts, type scale, radii, page rhythm) and their Tailwind names.
  Tailwind's own palette, fonts, sizes and radii are switched off, so only these exist:
  `bg-surface`, `text-ink`, `text-muted`, `text-accent`, `border-line`, `font-display`, `text-h2`,
  `rounded-btn`, `px-gut`, `h-nav`, `wrap` (the page column). `text-p-*` / `bg-p-*` are the fixed palette
  for pieces that look the same on any ground band (post cards). Spacing and breakpoints are Tailwind's
  (sm 640, md 768, lg 1024, xl 1280).
- Ground bands: a section with `ground-surface`, `ground-inverse` or `ground-brand` flips the colour roles,
  so `text-ink` is white on the blue band without any extra class.
- `base.css`: element defaults only (body, headings, paragraphs, focus ring).
- `src/pages/welcome/ui/hero/hero-enter.css`: the hero's entrance animation, the one choreographed piece kept as CSS.
- `features/offices/office-globe.css`: the globe's labels, which three-globe creates outside React.

Rules of thumb:
- Class strings go through `cn` (`src/shared/lib/cn.ts`: clsx + tailwind-merge). When two classes set the same
  thing, the later one wins, so a `className` passed to a component overrides the component's own class
  (`<PostCard className="p-3" />`). A token added to `theme.css` must also be added to `cn.ts`, or tailwind-merge
  guesses its group and may drop it; `npm test` checks the groups.
- A look that repeats is a component with its classes inside (`Button`, `Section`, `PostCard`),
  not a CSS class and not `@apply`. Variants are a prop that picks a class string (see `Button.tsx`).
- No colour or size outside the theme: Tailwind's `bg-white` or `text-gray-500` produce nothing here.
  A one-off value can be arbitrary (`text-[15px]`), a value that repeats belongs in `theme.css`.
- States that span components have named variants in `theme.css`: `sheet:` (phone menu open),
  `item-open:` (a desktop nav menu shown), `expanded:`, `menu-instant:`, and `current:` (a link with
  `aria-current`, any value).
- Layout helpers live in `src/pages/welcome/ui/layout/screen.ts`: `screenSection`, `screenWrap` (one screen per
  section) and `grid12` (the 12-column grid; children use `col-span-*` from `lg`).

## Docker

The image builds the static site and serves it with nginx. `nginx.conf` sends every unknown path to
`index.html`, so refreshing a route such as `/signin` works, and
`/welcome` redirects to `/welcome/` (`absolute_redirect off` keeps the host and port).
nginx also forwards the gateway's paths (`/api/`, `/oauth2/`, `/login/oauth2/`, `/logout`, `/connect/`,
`/.well-known/`, Swagger) to the gateway, so the app and the API share one origin and every call is relative.
`npm run dev` does the same on port 3000 (`server.proxy` in `vite.config.ts`), against a gateway on `localhost:8080`.
In AWS the load balancer (or CloudFront) does this routing instead.

The Docker build defaults `APP_PUBLIC_URL` to localhost for Docker Compose. For another origin, pass `--build-arg APP_PUBLIC_URL=https://your-public-origin` when building the image; an environment variable set only when starting the nginx container cannot change already-built metadata.
