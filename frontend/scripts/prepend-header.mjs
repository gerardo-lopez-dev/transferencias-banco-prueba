// Prepends the "generated" banner to the file given as argv[2].
// argv[3] is the source contract the file was generated from.
import { readFileSync, writeFileSync } from 'node:fs'

const file = process.argv[2]
const source = process.argv[3] ?? 'app/api/openapi.yaml'
const banner = `// Generated from ${source} — do not edit; run npm run gen:api\n`
const body = readFileSync(file, 'utf8')
if (!body.startsWith(banner)) writeFileSync(file, banner + body)
