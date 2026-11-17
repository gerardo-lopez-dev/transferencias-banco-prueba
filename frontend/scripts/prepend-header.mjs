// Prepends the "generated" banner to the file given as argv[2].
import { readFileSync, writeFileSync } from 'node:fs'

const file = process.argv[2]
const banner = '// Generated from app/api/openapi.yaml — do not edit; run npm run gen:api\n'
const body = readFileSync(file, 'utf8')
if (!body.startsWith(banner)) writeFileSync(file, banner + body)
