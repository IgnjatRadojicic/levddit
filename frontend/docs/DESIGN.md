# Levddit design decisions

The source of truth for how Levddit looks. Every visual choice that isn't obvious from `theme.css` is
recorded here with its date and reason; anything not covered is asked before it is built. The tokens
themselves live in `src/shared/styles/theme.css` (see the README's Styling section).

## Brand (from the welcome page, 2026-11)

- Colours from the Levi9 logo: ink `#141833`, accent `#2b3fa0` on white; the tint `surface` `#f1f3fa`.
- Type: Albert Sans for text and headings, DM Mono for numbers in cards.
- The forum document (`index.html`) uses the round radius scale (`data-radius="round"`), so `rounded-btn`
  is a pill there.

## Welcome page (2026-11-24)

| Decision | Value | Why |
|---|---|---|
| Closing footer | Content-sized with 48px vertical padding below 640px and 64px above; natural rows | Keeps the space below the final Join now button bounded instead of stretching to fill a viewport |
| Join anywhere band | Content-sized with 48px vertical padding below 640px and 64px above | Avoids empty viewport space above the heading and below the action |
| Globe camera fit | Fit the full atmosphere (1.16 globe radii) to the narrower field of view with a 4% margin, without a fixed minimum camera distance | Lets the globe fill its frame while retaining responsive framing |
| Hero sizing | Height follows content and section padding; natural grid rows stack below 1024px; the globe uses a square frame capped at 640px across seven desktop columns with clipped canvas and labels | Keeps the buttons in the document flow on tablets and short windows, and gives the globe stable proportions during resizing |
| Offices slideshow pause | A third round button after the two arrows, same look; pause and play icons | Anything that moves on its own needs a way to stop it (WCAG 2.2.2); placed where the other controls already are |

## Sign-in and sign-up (2026-11-24)

| Decision | Value | Why |
|---|---|---|
| Page | white (`bg-white`), the brand and one `max-w-form` (400px) column, centred in the window | A calm, single-task page, apart from the forum's frame |
| Illustrations | the two team scenes fixed to the window's bottom corners (`public/auth/`, background cut out), 220 to 460px and 220 to 450px wide with the window; the column is white and sits above them; left out under 768px wide or 600px tall | Brand warmth that stays put however long the form is; where they meet, the form stays readable; on a small screen the form needs all the room |
| Sign-in form | email and password together on one screen | Short and familiar; the backend never says whether an email has an account (it would let anyone list who is registered), so there is nothing to ask about the email on its own |
| Wrong password | "Invalid email or password" with "New here? Create an account", the email carried over | The same answer for an unknown email, with a way forward for someone new |
| Errors | the accent blue, with an icon, right under their field (or in a notice above the form), and the field marked invalid | Validation errors use brand blue; the icon and placement carry their meaning. Destructive actions use dedicated danger tokens |
| Password | a show/hide eye; on sign-up the 12-character rule ticks off as it is met, and a four-step blue bar fills with the strength (length counts most) | The backend's only rule is the length (no composition rules, OWASP); the bar is advice |
| Headings | `text-h3` | A 400px column: `text-h2` is too big for it |

## Forum app frame (2026-11-19)

| Decision | Value | Why |
|---|---|---|
| Page background | `bg-canvas`, `#f8f9fd` | A white with a whisper of the brand blue, lighter than `surface`, so the white cards and bars still stand out |
| Cards and bars | white (`bg-bg`) with a `border-line` hairline | Content sits on white; the frame stays quiet |
| Top bar height | `h-app-bar`: 104px below 640px (56px controls row, 40px search, 8px bottom spacing); 56px from 640px | Phone search gets the full width below the controls so its placeholder and queries stay readable; the shared token also offsets page content |
| Sidebar toggle | Desktop: a 28×40px tab attached to the right edge, 12px below the top, with directional chevrons; mobile: close button inside the drawer | Keeps the collapse/expand control visible outside the scrolling navigation in both desktop states |
| Sidebar | `w-sidebar` 272px, collapses to a `w-rail` 64px icon rail on desktop (remembered per browser); a drawer over the page under 1024px | Room for community names, and a way to give the page more width |
| Page column | `max-w-feed`, 720px, centred in the space beside the sidebar | A readable line length for posts and comments |
| Search box | `rounded-btn` (a pill on the forum), 40px tall, up to 560px wide, line border, accent ring on focus. From 1024px it is centred over the page column (it follows the sidebar when it collapses), with the brand and the account pinned to the bar's edges | The same radius as the buttons; centred on the content it searches, not on the window |
| Community icon | the first letter, white on the accent blue, in a circle | There are no community images yet |
| Account | the user's initials on the `surface` tint plus the username (initials only on phones) | Tinted, so a person never looks like a community |
| Icons | `lucide-react`, 16 to 20px, inheriting the text colour | One consistent icon set |
| Active link | `aria-current="page"` gets the `surface` tint and `ink` text | The state is in the markup, so it is announced as well as seen |

## Search and discovery (2026-11-26)

| Decision | Value | Why |
|---|---|---|
| Dropdown groups | Small muted `text-label` labels "Posts" then "Communities"; up to four of each, continuous arrow-key navigation across both | Matches the existing option metadata style, and posts come first as on the page |
| Page sections | `<h2>` "Posts" then "Communities", each with its own loading/error/empty state and pagination | The page mirrors the dropdown's order and keeps each list independently readable |
| Section filter | Three plain buttons "All / Posts / Communities" using theme tokens, active one `bg-surface`, state in `aria-pressed` | "All" restores the stacked default after filtering; no new component or palette needed |
| No matches | Keep `<h1>Discover</h1>` with a muted note naming the query and a Clear button, then show unfiltered posts and active communities | The user still gets a useful page instead of two empty lists; the URL stays shareable |
| Profile posts (2026-11-26) | The five newest own posts as `PostCard`s under "Recent posts", with skeletons, empty note and a section-level error + Try again | The user asked for cards instead of plain text rows; the posts are a separate request, so they can fail on their own without hiding the identity |
## Admin community filters (2026-11-26)

- Use visible, labelled radio segments for All / Active / Inactive and Newest / Most members, with Lucide icons alongside text. Native radio groups support arrow keys and a single tab stop per group.
- All is the default unfiltered status; Reset view clears search, status, sort and paging. Show the result count and selected status below the toolbar, and the actual status on every row.
- Groups sit side by side when space allows and stack on phones. Reuse the theme's surface, accent, border and pill tokens.
- Research: [eBay filtering](https://playbook.ebay.com/design-system/patterns/filtering-patterns) recommends visible quick filters and an Any/clear default for single-select status; [Visa filters](https://design.visa.com/patterns/filters/) distinguishes sorting from filtering and recommends visible selections and a clear reset.

## Admin editor and ban dialogs (2026-11-26)

- Community editing and user banning use the shared large modal (720px maximum), with an identity panel, clear field groups and a separated action footer.
- Ban presets and the editable reason sit side by side on desktop. On phones they stack; presets use a compact two-column grid and the reason field is shorter.
- Footer buttons stack at full width below 640px. Dialog content scrolls within the viewport on short screens.
- Community identifiers wrap inside their panel, and textarea/grid minimum widths allow shrinking without horizontal overflow.

## Destructive actions (2026-11-26)

- Use `danger-outline` for entry points to ban, shut down a community, or remove a post. Confirming the action uses solid `danger`.
- The semantic danger palette is red (#b42318), white text for filled controls, and a light red hover surface. Restore/reactivate/unban actions keep the regular button styling.
- Post-card actions place Moderate author on the left and Remove post on the right. Labels remain visible on phones with compact horizontal padding. The Review post control is removed; card navigation is deferred to a future change.

## Account management (2026-11-30)

- Change password and Delete account are separate routes under the owner's `/profile`, inside the forum frame. The profile navigation wraps on phones; public profiles have no account controls.
- Forms reuse the password fields, strength advice, notices and card tokens from the existing UI. Actions stack on phones. The delete screen is the confirmation step: it explains retained data, requires the current password and uses the solid danger button.
- A password change keeps this device signed in and clears the fields on success. Account deletion shows its completed state while logging out; a failed logout offers only a logout retry.

## Posts and comments (2026-11-30)

Recorded from what is built: the feed card, the post page, creating and editing a post, and the comment list.

| Decision | Value | Why |
|---|---|---|
| Feed card | White card with a hairline (`border-line`, `p-card-pad`): the meta line, the title, up to three lines of text, the images, then a footer with votes, comment count and Share. The border turns `line-strong` on hover | The same surface as the rest of the forum; a short preview keeps a feed easy to scan |
| Card title | The text font (`font-text`) at `--t-card`, semibold, not the display font | A feed full of display-font titles is loud |
| Whole card opens the post | A click anywhere on the card that isn't a link, a button or a text selection opens the post; a middle click or Ctrl/Cmd/Shift click opens it in a new tab. Keyboard users use the title link | A bigger target for the pointer, without nesting links inside links or breaking text selection |
| Meta line | `l/community · u/author · 3h ago (edited)` in muted `text-label`, the community with its letter avatar. Left out inside the community's own feed; a deleted author shows `[deleted]`; the exact time is in the tooltip | Where, who and when at a glance, without repeating what the page already says |
| Votes | Up arrow, score, down arrow. The chosen arrow is filled and the score turns accent blue. A click shows at once and goes back if the request fails, with "Couldn't vote, try again". Logged out, the arrows link to Log in; on your own post they are off, with a tooltip | Voting should feel instant; post-service refuses a vote on your own post (422) |
| Comment count and Share | Pill-shaped text buttons with an icon. "3 comments" links to the post's `#comments`. Share copies the post's address and says "Link copied" for 2 seconds (to screen readers too), or "Couldn't copy" | The clipboard can be refused: say so rather than pretend |
| One image | Card: full width, at most 400px tall, cropped (`object-cover`). Post page: the whole image, up to 80% of the window's height (`object-contain`). A click enlarges it | The feed stays even; the post page shows the picture as it was uploaded |
| Two or three images | A carousel: a sideways strip that snaps to each image (swipe, trackpad), arrows from 640px, dots below, an "n / total" badge, the arrow keys once it has focus. 360px tall on a card, `min(70vh, 560px)` on the post page; images are shown whole. Smooth scrolling unless the user prefers reduced motion | The scroll position is the one source of truth for every way of moving; works without a mouse |
| Enlarged image | A native `<dialog>` over the whole window on a 90% `ink` backdrop, with a close button. Escape or a click beside the image closes it; focus goes back to where it was; the page behind doesn't scroll | The native dialog brings focus handling and Escape with it |
| Post page | The post and its comments on one white card, split by a hairline; the title in `text-h3`, the full text, the actions in the footer. Opens at the top, unless the link asks for `#comments` | One reading surface; the app doesn't restore scroll positions, so a post opened from halfway down the feed would open halfway down |
| Missing post | "This post is gone" with a link back to Home, for a removed post and a mistyped link alike | post-service answers 404 for both, and the difference doesn't matter to the reader |
| Edit | The author edits the title and text in their place (the title stays as a hidden heading for screen readers); images stay as they are. Cancel, then Save as the solid action button, on the right | Editing is light; post-service can't change a post's images |
| Remove | The author or an admin. It asks in place ("Remove this post? It disappears for everyone.") with Cancel and Remove post, then goes to Home | One question needs no modal; the post no longer exists to go back to |
| Create a post | `/l/:name/submit`: one white panel with "Create a post" and the community, then Title (focused), optional Text and optional images; Cancel and Post on the right. Logged out, it asks for a login first. Not a member: "Join and post" joins and sends what is already typed | Nothing typed has to be entered again |
| Image picker | Up to 3 JPEG or PNG images, 5 MB each, as square previews in three columns, each with a button to take it out. A file that breaks a rule is left out, with the reason under the picker | The same limits as post-service, said before anything is uploaded |
| Lists | Posts and comments newest first, 20 a page, the page in the URL. Skeletons while loading, an error with Try again, a muted note when empty; a link past the last page moves to the last one | A page survives back/forward and can be shared |
| Comment | A row, not a box: a 32px avatar with a thin line running down beside the text to the next comment, then the username, OP in accent blue for the post's author, the time, "Edited …", the text and the score in points. Read-only for now | Light enough for long threads; post-service has no endpoints to write, remove or vote on comments yet |

- Open: on the post page, Remove and its Remove post confirmation still use the neutral and solid action styles, not
  `danger-outline` and `danger` from Destructive actions. The admin posts page already follows that section.

## Community creator (2026-11-30)

- The community header shows “Created by u/username” below the member count, linking to the public profile. A small skeleton holds the creator line while the separate lookup loads; deleted and unavailable identities have text fallbacks.
