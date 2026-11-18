// Replaces the generator banner so readers know where the types come from.
import { readFileSync, writeFileSync } from 'node:fs';

const file = process.argv[2];
const banner = '/** Generated from app/api/openapi.yaml — do not edit; run npm run gen:api. */\n';
const body = readFileSync(file, 'utf8').replace(/^\/\*\*[\s\S]*?\*\/\n/, '');
writeFileSync(file, banner + body);
