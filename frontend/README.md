# Levddit frontend

React, TypeScript, Vite, React Router and Tailwind v4.

```bash
npm ci
npm run dev     # http://localhost:5173
npm run lint
npm test        # unit tests (Vitest)
npm run build   # type check + production build into dist/
```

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

## Data (mocked for now)

`src/shared/api/` is the only place that knows about the backend:

- `contracts/`: the request and response types, copied field for field from the Java DTOs
  (`*Response.java`, `*Request.java`). A field marked "contract gap" is a proposal the backend does not
  send yet; it changes once the team decides.
- `communities.ts`, `posts.ts`, `users.ts`: one async function per endpoint, named after what it does
  (`listPosts`, `votePost`, `joinCommunity`), with the method and path in its comment. Pages call only these.
- `http.ts`: the one `fetch` wrapper real requests go through: cookies, the `X-XSRF-TOKEN` header on writes,
  errors turned into `ApiError`.
- `errors.ts`: every failure is an `ApiError` with the backend's problem details (`status`, `errorType`, `errors`,
  and `retryAfter` when the server says to wait).
- `queryKeys.ts`: the TanStack Query keys. Screens read server data through `useQuery` hooks in `src/features`;
  the client in `src/app/queryClient.ts` decides what is retried (never a 4xx; a 503 waits for `Retry-After`)
  and asks "who's logged in" again after a session 401 (a wrong-password `INVALID_CREDENTIALS` is a field error).
- `mock/`: for now the functions answer from in-memory data with the services' rules (401 without a login,
  403 for a non-member, 404 for a removed post, 409 for a taken name, 422 for voting on your own post)
  after a fake 150 to 400 ms delay, so every screen gets a loading state from the start.
  The mock starts logged in as `demo_user`; `mockSignInAs('admin')` or `mockSignInAs(null)` switches.

When the backend is ready, each function body becomes a request; the signatures and the pages stay.
`auth.ts` is already real: who is logged in (`GET /api/me`), log out, and the sign-in and sign-up calls with
auth-service's own CSRF token. "Log in" is a page load to `routes.login` (the gateway's OAuth start), which
comes back through `/signin`.

The owner's profile links to `/profile/change-password` and `/profile/delete-account`. These use the real
password and deletion endpoints in `users.ts`. Password changes keep the current session. Deletion clears
cached account data and follows the existing logout flow; if logout fails, only that step is retried.

## Administration

The admin area at `/admin` includes community management, user ban/unban, and post moderation.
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
