/**
 * Every path in one place. `/` and everything under it is the forum (src/app, React Router);
 * `/welcome/` is a separate document (src/pages/welcome), so a link to it must reload the page.
 * Hosting: serve welcome/index.html for /welcome/ (redirect /welcome to it) and index.html for every other path.
 */
const communitiesPath = '/communities'

export const routes = {
  home: '/',
  /**
   * "Log in": the gateway's OAuth start, so always a full page load. It sends the browser to `signIn`
   * and, once the password is in, back here logged in.
   */
  login: '/oauth2/authorization/levddit',
  /** The sign-in form (email, then password). The backend sends the browser here; links say `login`. */
  signIn: '/signin',
  /** "Join now": the registration form. `?email=` fills in the email. */
  signUp: '/signup',
  welcome: '/welcome/',
  /**
   * The search/discovery page. The URL stays `/communities` so old links keep working, but it now shows
   * post results first, communities second, and falls back to discovery when nothing matches.
   */
  
  /** Administrator overview. */
  admin: '/admin',
  adminApp: '/admin-app/',
  adminCommunities: '/admin-app/communities',
  adminUsers: '/admin-app/users',
  adminPosts: '/admin-app/posts',

  /** The searchable community directory. */
  communities: communitiesPath,
  /** The "Joined" view of the directory: only the communities the caller is a member of. */
  communitiesJoined: `${communitiesPath}?view=joined`,
  /** Where the header search lands: post titles and community names matching the trimmed query, or discovery if empty. */
  communitiesSearch: (name: string) => {
    const q = name.trim()
    return q ? `${communitiesPath}?q=${encodeURIComponent(q)}` : communitiesPath
  },
  /** A community's page: `/l/frontend`. */
  community: (name: string) => `/l/${encodeURIComponent(name)}`,
  /** The logged-in user's own profile. */
  profile: '/profile',
  notifications: '/notifications',
  notificationPreferences: '/profile/notifications',
  changePassword: '/profile/change-password',
  deleteAccount: '/profile/delete-account',
  /** A user's public profile. */
  user: (username: string) => `/u/${encodeURIComponent(username)}`,
  /** A new post in a community: `/l/frontend/submit`. */
  submit: (communityName: string) => `/l/${encodeURIComponent(communityName)}/submit`,
  /** A post with its comments: `/posts/42`. `#comments` jumps to the comments. */
  post: (id: number) => `/posts/${id}`,
} as const

/** The route pattern for `routes.community`, for the router. */
export const COMMUNITY_PATTERN = '/l/:name'
export const USER_PATTERN = '/u/:username'
/** The route pattern for `routes.post`, for the router. */
export const POST_PATTERN = '/posts/:id'
/** The route pattern for `routes.submit`, for the router. */
export const SUBMIT_PATTERN = '/l/:name/submit'

/** Paths that leave the forum app and load another document (or a chain of redirects). */
export const externalDocuments: readonly string[] = [routes.welcome, routes.login, routes.admin]
