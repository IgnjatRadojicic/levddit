import { readAdminApiPrefix } from './scripts/admin-api-config.mjs'
import { resolve } from 'node:path'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv, type Plugin, type ProxyOptions } from 'vite'
import { publicOrigin } from './src/shared/seo/origin.ts'

/** `/welcome` (no slash) would fall back to the app's index.html; send it to the welcome document. */
const welcomeSlash: Plugin = {
  name: 'welcome-slash',
  configureServer(server) {
    server.middlewares.use((req, _res, next) => {
      if (req.url === '/welcome' || req.url?.startsWith('/welcome?')) req.url = req.url.replace('/welcome', '/welcome/')
      next()
    })
  },
  configurePreviewServer(server) {
    server.middlewares.use((req, _res, next) => {
      if (req.url === '/welcome' || req.url?.startsWith('/welcome?')) req.url = req.url.replace('/welcome', '/welcome/')
      next()
    })
  },
}

/** Source files that belong only to the protected admin build. */
const adminSource = /\/src\/(?:pages\/admin\/|shared\/api\/admin|app\/admin-(?:main|routes))/

// Development is local-only: keep ordinary requests for admin source out of the
// public Vite server. Protected admin assets are served by the gateway instead.
const privateAdminSource: Plugin = {
  name: 'private-admin-source',
  configureServer(server) {
    server.middlewares.use((req, res, next) => {
      let path: string
      try { path = decodeURIComponent((req.url ?? '').split('?')[0] ?? '').replaceAll('\\', '/') }
      catch { res.statusCode = 400; res.end(); return }
      if (adminSource.test(path) || path.includes('/dist-admin/') || path.endsWith('/dist-admin') ||
          path.endsWith('/admin.html') || path.endsWith('/scripts/finish-build.mjs') || /\.test\.[^/]+$/.test(path)) {
        res.statusCode = 404
        res.end()
        return
      }
      next()
    })
  },
}

/**
 * The public build compiles __ADMIN_API_PREFIX__ as '', so a prefix search of dist/ cannot catch admin code that slips
 * in through an import. Fail the build instead when any admin module ends up in a public chunk.
 */
const publicBuildExcludesAdmin: Plugin = {
  name: 'public-build-excludes-admin',
  apply: (_config, { command, mode }) => command === 'build' && mode !== 'admin',
  generateBundle(_options, bundle) {
    for (const output of Object.values(bundle)) {
      if (output.type !== 'chunk') continue
      const leaked = Object.entries(output.modules)
        .filter(([id, module]) => module.renderedLength > 0 && adminSource.test(id.replaceAll('\\', '/')))
        .map(([id]) => id)
      if (leaked.length) this.error(`Public chunk ${output.fileName} contains admin modules: ${leaked.join(', ')}`)
    }
  },
}

/**
 * The gateway's paths, the same list as nginx.conf. '/api' covers '/api-docs' too; the logout key is a regex so it
 * matches /logout exactly. Everything else, /signin and /signup included, is the React app.
 */
const gatewayPaths = [
  '/api', '/admin', '/oauth2', '/login/oauth2', '^/logout$', '/connect', '/.well-known', '/swagger-ui', '/v3/api-docs',
  '^/robots\\.txt$', '^/sitemap(?:-[a-z]+(?:-[0-9]+)?)?\\.xml$',
]
/**
 * The same headers nginx.conf sends: Host stays localhost:3000 (no changeOrigin), plus X-Forwarded-For and -Proto.
 * Not `xfwd: true`: it also adds X-Forwarded-Host and -Port, and with those the gateway hands auth-service a host
 * it builds its own address from, so "Log in" redirected the browser to http://auth-service/signin.
 */
const toGateway: ProxyOptions = {
  target: 'http://localhost:8080',
  configure: proxy => {
    proxy.on('proxyReq', (request, incoming) => {
      request.setHeader('X-Forwarded-For', incoming.socket.remoteAddress ?? '')
      request.setHeader('X-Forwarded-Proto', 'http')
    })
  },
}

// Two documents: the forum app at / (index.html) and the welcome page at /welcome (welcome/index.html).
// Both load src/shared/styles/index.css; motion, section grounds and three.js load on the welcome page only.
export default defineConfig(({ command, mode }) => {
  const env = loadEnv(mode, import.meta.dirname, 'APP_PUBLIC_URL')
  const origin = publicOrigin(env.APP_PUBLIC_URL, command === 'serve')
  const welcomeMetadata: Plugin = {
    name: 'welcome-metadata',
    transformIndexHtml(_html, context) {
      if (context.filename !== resolve(import.meta.dirname, 'welcome/index.html')) return
      return [
        { tag: 'link', attrs: { rel: 'canonical', href: `${origin}/welcome/` }, injectTo: 'head' },
        ...Object.entries({
          'og:url': `${origin}/welcome/`,
          'og:site_name': 'Levddit',
          'og:image': `${origin}/brand/levi9-mark.png`,
          'og:image:alt': 'Levi9 logo, the Levddit community brand',
        }).map(([property, content]) => ({ tag: 'meta', attrs: { property, content }, injectTo: 'head' as const })),
      ]
    },
  }
  return {
    plugins: [privateAdminSource, publicBuildExcludesAdmin, react(), tailwindcss(), welcomeSlash, welcomeMetadata],
    define: { 'import.meta.env.VITE_PUBLIC_ORIGIN': JSON.stringify(origin), __ADMIN_API_PREFIX__: JSON.stringify(mode === 'admin' || mode === 'test' ? readAdminApiPrefix(resolve(import.meta.dirname, '../config/admin-api.properties')) : '') },
    base: mode === 'admin' ? '/admin-app/' : '/',
    publicDir: mode === 'admin' ? false : 'public',
    resolve: { alias: { '@': resolve(import.meta.dirname, 'src') } },
    // Port 3000 is the public origin (the issuer, and where logins come back to), so the dev server must run there.
    // Compose's frontend container uses it too: run one or the other (docker compose stop frontend).
    server: {
      port: 3000,
      strictPort: true,
      proxy: Object.fromEntries(gatewayPaths.map(path => [path, toGateway])),
    },
    build: {
      outDir: mode === 'admin' ? 'dist-admin' : 'dist',
      rollupOptions: {
        input: mode === 'admin' ? resolve(import.meta.dirname, 'admin.html') : {
          app: resolve(import.meta.dirname, 'index.html'),
          welcome: resolve(import.meta.dirname, 'welcome/index.html'),
        },
      },
    },
  }
})
