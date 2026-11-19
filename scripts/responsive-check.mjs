// Responsive check in a real headless Chrome, driven through the DevTools protocol (no dependencies:
// Node 24 ships fetch and WebSocket). Logs in as the seed users, opens every screen at 375 and 768 px
// and fails if the page scrolls sideways, a container hides content behind a horizontal scroll, or a
// «Reversar» button is out of view. Saves one screenshot per screen and width.
// Usage: node scripts/responsive-check.mjs <chromeBinary> <baseUrl> <outDir>   (see responsive-check.sh)
import { spawn } from 'node:child_process'
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const [chromeBin, base, outDir] = process.argv.slice(2)
const widths = [375, 768]
const users = {
  client: { username: 'cliente1', password: 'Cliente1!2026' },
  operator: { username: 'operador1', password: 'Operador1!2026' },
}

mkdirSync(outDir, { recursive: true })
const port = 9300 + Math.floor(Math.random() * 600)
const profile = mkdtempSync(join(tmpdir(), 'responsive-check-'))
const chrome = spawn(
  chromeBin,
  ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, '--no-first-run',
    '--no-default-browser-check', '--disable-gpu', '--hide-scrollbars', 'about:blank'],
  { stdio: 'ignore' },
)
const chromeExited = new Promise((resolve) => chrome.once('exit', resolve))
async function cleanup() {
  chrome.kill()
  await chromeExited
  rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 })
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

async function connect() {
  for (let i = 0; i < 75; i++) {
    try {
      const targets = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()
      const page = targets.find((t) => t.type === 'page')
      if (page) return page.webSocketDebuggerUrl
    } catch {
      // Chrome is still starting.
    }
    await sleep(200)
  }
  throw new Error('Chrome did not start.')
}

const ws = new WebSocket(await connect())
await new Promise((resolve) => ws.addEventListener('open', resolve))
let lastId = 0
const pending = new Map()
ws.addEventListener('message', (event) => {
  const message = JSON.parse(event.data)
  const resolve = pending.get(message.id)
  if (resolve) {
    pending.delete(message.id)
    resolve(message)
  }
})
function send(method, params = {}) {
  const id = ++lastId
  return new Promise((resolve, reject) => {
    pending.set(id, (m) => (m.error ? reject(new Error(`${method}: ${m.error.message}`)) : resolve(m.result)))
    ws.send(JSON.stringify({ id, method, params }))
  })
}
async function evaluate(expression) {
  const result = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true })
  if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description ?? 'evaluation failed')
  return result.result.value
}

// Runs inside the page: returns the list of problems on the current screen.
const findProblems = `(() => {
  const vw = window.innerWidth
  const problems = []
  const describe = (el) => {
    const text = (el.innerText || '').trim().replace(/\\s+/g, ' ').slice(0, 50)
    return '<' + el.tagName.toLowerCase() + (el.dataset.slot ? ' ' + el.dataset.slot : '') + '> "' + text + '"'
  }
  const shown = (el) => el.getClientRects().length > 0 && getComputedStyle(el).visibility !== 'hidden'
  if (document.documentElement.scrollWidth > vw) {
    problems.push('the page scrolls sideways (' + document.documentElement.scrollWidth + ' > ' + vw + ' px)')
  }
  for (const el of document.body.querySelectorAll('*')) {
    if (!shown(el)) continue
    const overflowX = getComputedStyle(el).overflowX
    if (['auto', 'scroll', 'hidden', 'clip'].includes(overflowX) && el.scrollWidth > el.clientWidth + 1) {
      problems.push('content hidden behind a horizontal scroll in ' + describe(el) + ' (' + el.scrollWidth + ' > ' + el.clientWidth + ' px)')
    }
  }
  for (const button of document.querySelectorAll('button')) {
    if (!shown(button) || !button.innerText.includes('Reversar')) continue
    const r = button.getBoundingClientRect()
    if (r.left < 0 || r.right > vw) problems.push('«Reversar» out of view (' + Math.round(r.left) + '..' + Math.round(r.right) + ' px)')
  }
  return problems
})()`

async function open(path) {
  await send('Page.navigate', { url: base + path })
  await sleep(1500)
}

async function logIn({ username, password }) {
  await send('Network.clearBrowserCookies')
  await open('/login')
  const status = await evaluate(
    `fetch('/bff/session', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: ${JSON.stringify(JSON.stringify({ username, password }))} }).then((r) => r.status)`,
  )
  if (status !== 200 && status !== 204) throw new Error(`login as ${username} failed with ${status}`)
}

const openMenu = `(() => {
  const button = document.querySelector('button[aria-label="Abrir menú"]')
  button?.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, button: 0, pointerType: 'mouse' }))
  return button !== null
})()`

const results = []
async function check(screen, width, path, action) {
  await send('Emulation.setDeviceMetricsOverride', { width, height: 820, deviceScaleFactor: 1, mobile: width < 768 })
  await open(path)
  const problems = []
  if (action) {
    await evaluate(action.script)
    await sleep(600)
    if (action.expect && !(await evaluate(action.expect))) problems.push(action.failure)
  }
  problems.push(...(await evaluate(findProblems)))
  const { data } = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true })
  writeFileSync(join(outDir, `${width}-${screen}.png`), Buffer.from(data, 'base64'))
  results.push({ screen, width, problems })
}

const menuAction = {
  script: openMenu,
  expect: `document.querySelector('[role="menu"]') !== null`,
  failure: 'the «Abrir menú» button did not open the menu',
}

try {
  await send('Page.enable')
  await send('Network.enable')
  for (const width of widths) await check('login', width, '/login')

  await logIn(users.client)
  const accounts = await evaluate(`fetch('/api/v1/accounts').then((r) => r.json())`)
  const accountId = (accounts.items ?? accounts)[0]?.id
  const transfers = await evaluate(`fetch('/api/v1/transfers').then((r) => r.json())`)
  const transferId = (transfers.items ?? transfers)[0]?.id
  for (const width of widths) {
    await check('cuentas', width, '/cuentas')
    if (width < 768) await check('menu', width, '/cuentas', menuAction)
    if (accountId) await check('movimientos', width, `/cuentas/${accountId}`)
    await check('transferir', width, '/transferir')
    await check('mis-transferencias', width, '/transferencias')
    if (transferId) await check('detalle-transferencia', width, `/transferencias/${transferId}`)
    await check('avisos', width, '/avisos')
    await check('reclamos', width, '/reclamos')
  }

  await logIn(users.operator)
  for (const width of widths) {
    await check('operaciones', width, '/operaciones')
    if (width < 768) await check('menu-operador', width, '/operaciones', menuAction)
  }
} finally {
  ws.close()
  await cleanup()
}

let failed = 0
for (const { screen, width, problems } of results) {
  console.log(`${problems.length ? 'FAIL' : 'PASS'} ${String(width).padStart(4)} px  ${screen}`)
  for (const problem of problems) console.log(`       - ${problem}`)
  if (problems.length) failed++
}
console.log(`\n${results.length - failed} PASS, ${failed} FAIL. Screenshots in ${outDir}`)
process.exit(failed ? 1 : 0)
