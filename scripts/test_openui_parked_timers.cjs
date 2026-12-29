// Run with node scripts/test_openui_parked_timers.cjs (no npm dependencies).
// Execute the Kotlin-injected source with a deterministic browser timer queue.
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const file = 'app/src/main/java/com/luckyagent/android/ui/components/OpenUiPageState.kt'
const source = fs.readFileSync(path.join(__dirname, '..', file), 'utf8')
const js = source.split('internal val OPEN_UI_PAGE_STATE = """')[1].split('""".trimIndent()')[0]
function page() {
  let now = 0, serial = 0
  const pending = new Map(), discarded = [], calls = []
  function schedule(fn, delay = 0, repeat = false) {
    const id = ++serial
    pending.set(id, { fn, repeat, due: now + delay, delay })
    return id
  }
  const win = {
    document: { documentElement: {hasAttribute: () => false}, body: {getElementsByTagName: () => []} },
    Date: { now: () => now },
    setTimeout: (fn, ms) => schedule(fn, ms),
    setInterval: (fn, ms) => schedule(fn, ms, true),
    clearTimeout: id => pending.delete(id),
    LuckyOpenUiBridge: { discardParked: ticket => discarded.push(ticket) }
  }
  win.window = win
  vm.runInNewContext(js, win)
  function turn(elapsed = 0) {
    now += elapsed
    for (const [id, task] of [...pending]) {
      if (task.due > now || !pending.has(id)) continue
      if (task.repeat) task.due = now + task.delay
      else pending.delete(id)
      task.fn()
    }
  }
  const add = n => Array.from({length:n}, (_, i) =>
    win.setTimeout((v, tail) => calls.push(v + tail), 0, i, 10))
  return {win, pending, discarded, calls, turn, add}
}
{
  const {win, pending, discarded, calls, turn, add} = page()
  win.__luckyPark('overflow')
  add(256)
  turn()
  assert.deepEqual(discarded, ['overflow'])
  assert.equal(pending.size, 0)
  win.__luckyResume()
  turn()
  assert.deepEqual(calls, [])
}
{
  const {win, pending, discarded, calls, turn, add} = page()
  win.__luckyPark('one')
  const ids = add(12)
  win.clearTimeout(ids[1])
  turn()
  const staleExpiry = [...pending.values()][0].fn
  win.clearInterval(String(ids[2]))
  win.__luckyResume()
  win.__luckyResume()
  assert.equal(pending.size, 1)
  win.clearTimeout(ids[3])
  turn()
  assert.deepEqual(calls, [10,14,15,16])
  const staleDrain = [...pending.values()][0].fn
  win.__luckyPark('two')
  staleExpiry()
  turn(100)
  win.__luckyResume()
  staleDrain()
  assert.equal(calls.length, 4)
  turn()
  assert.equal(calls.length, 8)
  turn(15)
  assert.equal(calls.length, 8)
  turn(1)
  assert.deepEqual(calls, [10,14,15,16,17,18,19,20,21])
  assert.equal(pending.size, 0)
  assert.deepEqual(discarded, [])
}
{
  const {win, pending, discarded, calls, turn, add} = page()
  const id = win.setInterval(v => calls.push(v), 5, 7)
  win.__luckyPark('timer')
  add(1)
  turn(5)
  turn(29999)
  assert.deepEqual(calls, [])
  assert.deepEqual(discarded, [])
  turn(1)
  assert.deepEqual(discarded, ['timer'])
  win.clearTimeout(id)
  assert.equal(pending.size, 0)
}
{
  const {win, pending, discarded, calls, turn, add} = page()
  win.__luckyPark('cancel')
  const [id] = add(1)
  turn()
  win.clearInterval(id)
  turn(60000)
  assert.equal(pending.size, 0)
  assert.deepEqual(discarded, [])
  win.__luckyResume()
  win.setTimeout(() => { throw Error('widget failure') }, 0)
  add(1)
  win.__luckyPark('throw')
  turn()
  win.__luckyResume()
  assert.throws(() => turn(), /widget failure/)
  turn(16)
  assert.deepEqual(calls, [10])
}
console.log('OK: 256 due timers discarded, one pending drain, bounded batches, cancellation, expiry, repeat park, errors')
