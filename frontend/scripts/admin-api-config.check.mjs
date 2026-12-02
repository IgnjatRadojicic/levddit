import { strict as assert } from 'node:assert'
import { parseAdminApiPrefix } from './admin-api-config.mjs'
const valid = '/api/admin-' + 'a'.repeat(32)
assert.equal(parseAdminApiPrefix(`# comment\napp.admin-api-prefix = ${valid}\n`), valid)
for (const input of ['', 'app.admin-api-prefix=/api/admin', `app.admin-api-prefix=${valid}\napp.admin-api-prefix=${valid}`]) {
  assert.throws(() => parseAdminApiPrefix(input))
}
