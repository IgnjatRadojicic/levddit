import { readdir, readFile, rename } from 'node:fs/promises'
import { join } from 'node:path'
import { readAdminApiPrefix } from './admin-api-config.mjs'

await rename('dist-admin/admin.html', 'dist-admin/index.html')

async function texts(dir) {
  const entries = await readdir(dir, { withFileTypes: true })
  return (await Promise.all(entries.map(async entry => {
    const path = join(dir, entry.name)
    if (entry.isDirectory()) return texts(path)
    return /\.(?:js|html|css|map|json|txt|xml)$/.test(entry.name) ? [await readFile(path, 'utf8')] : []
  }))).flat()
}

const publicBuild = (await texts('dist')).join('\n')
const adminBuild = (await texts('dist-admin')).join('\n')
const prefix = readAdminApiPrefix('../config/admin-api.properties')
if (publicBuild.includes(prefix) || publicBuild.includes('/api/admin/users')) {
  throw new Error('Public build exposes the admin API path')
}
if (!adminBuild.includes(prefix)) throw new Error('Admin build is missing its API path')
if (publicBuild.includes('Checking administrator access')) throw new Error('Public build contains admin screen code')
