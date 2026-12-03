import { readFileSync } from 'node:fs'

export function parseAdminApiPrefix(text) {
  const entries = text.split(/\r?\n/).map(line => line.trim()).filter(line => line && !line.startsWith('#') && !line.startsWith('!'))
    .filter(line => /^app\.admin-api-prefix\s*=/.test(line))
  if (entries.length !== 1) throw new Error('Expected exactly one app.admin-api-prefix')
  const value = entries[0].slice(entries[0].indexOf('=') + 1).trim()
  if (!/^\/api\/admin-[a-f0-9]{32}$/.test(value)) throw new Error('Invalid admin API prefix')
  return value
}
export function readAdminApiPrefix(path) { return parseAdminApiPrefix(readFileSync(path, 'utf8')) }
