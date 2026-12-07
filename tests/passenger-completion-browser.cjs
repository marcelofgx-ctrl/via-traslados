const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs/promises');
const { createServer } = require('node:http');
const os = require('node:os');
const path = require('node:path');
const playwright = require('playwright');

const fixture = String.raw`
const esc = String;
const fmtDate = String;
function statusHTML(b){
 const actions='';
 return '<div class="via-trip-facts"><div><small>FECHA Y HORA</small><strong>'+esc(b.date)+' · '+esc(b.time)+'</strong></div></div>'+
 '<div class="status-actions">'+actions+'</div>'+ '';
}
async function initMine(){
 const item=b=>{
  return '<a href="/reserva.html">'+'<div class="via-booking-card__bottom"><span>'+esc(fmtDate(b.date))+' · '+esc(b.time)+'</span>'+'</div></a>';
 };
 const displayRows=[window.booking];
 document.querySelector('main').innerHTML=displayRows.map(item).join('');
}
window.renderBooking=async booking=>{
 window.booking=booking;
 if(location.pathname==='/mis-reservas.html')await initMine();
 else document.querySelector('main').innerHTML=statusHTML(booking);
};
`;

async function run() {
 const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'via-completion-'));
 const files = new Map([
  ['app.js', fixture],
  ['reserva.html', '<meta charset="UTF-8"><main></main><script src="./app.js?v=old"></script>'],
  ['mis-reservas.html', '<meta charset="UTF-8"><main></main><script src="./app.js?v=old"></script>'],
  ['sw.js', "const VERSION='previous';\nself.addEventListener('fetch',()=>{});"],
  ['map.js', '// unrelated asset stays byte-identical'],
 ]);
 const patch = () => execFileSync('python3', ['scripts/via-v131-passenger-web-patch.py', dir], { stdio: 'pipe' });
 let server;
 try {
  for (const [name, data] of files) await fs.writeFile(path.join(dir, name), data);
  await fs.writeFile(path.join(dir, 'sw.js'), 'invalid for this patch');
  assert.throws(patch);
  assert.equal(await fs.readFile(path.join(dir, 'app.js'), 'utf8'), fixture);
  await fs.writeFile(path.join(dir, 'sw.js'), files.get('sw.js'));
  patch();
  assert.equal(await fs.readFile(path.join(dir, 'map.js'), 'utf8'), files.get('map.js'));
  assert.equal(await fs.readFile(path.join(dir, 'sw.js'), 'utf8'), files.get('sw.js').replace('previous', 'via-traslados-v1.1.0-prod-completion-131'));

  server = createServer(async (req, res) => {
   const name = new URL(req.url, 'http://localhost').pathname.slice(1);
   if (!files.has(name)) return res.writeHead(404).end();
   res.setHeader('Content-Type', name.endsWith('.html') ? 'text/html; charset=utf-8' : 'application/javascript');
   res.end(await fs.readFile(path.join(dir, name)));
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const base = `http://127.0.0.1:${server.address().port}`;
  const booking = { status: 'completed', date: '2026-12-29', time: '10:00', completedAt: '2026-12-03T02:27:55Z' };
  for (const engine of process.argv.slice(2).length ? process.argv.slice(2) : ['chromium', 'webkit']) {
   const options = engine === 'chromium' && process.env.VIA_CHROMIUM ? { executablePath: process.env.VIA_CHROMIUM } : {};
   const browser = await playwright[engine].launch(options);
   try {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    await page.route('**/*', route => route.request().url().startsWith(base + '/') ? route.continue() : route.abort());
    for (const name of ['reserva', 'mis-reservas']) {
     const app = page.waitForResponse(response => response.url().endsWith('/app.js?v=131-completion'));
     await page.goto(`${base}/${name}.html`);
     assert.equal((await app).status(), 200);
     for (const [input, expected] of [
      [booking, /02.*dic.*23:27/i],
      [{ ...booking, completedAt: null }, /Fecha no disponible/],
      [{ ...booking, completedAt: '2026-02-30T10:00:00Z' }, /Fecha no disponible/],
     ]) {
      await page.evaluate(input => window.renderBooking(input), input);
      const content = await page.locator('main').innerText();
      assert.match(content, /2026-12-29 · 10:00/);
      assert.match(content, expected);
     }
     await page.evaluate(input => window.renderBooking(input), { ...booking, status: 'confirmed' });
     assert.doesNotMatch(await page.locator('main').innerText(), /finalización/i);
    }
    console.log(`${engine}: detalle e historial, fecha local, evento ausente, fecha inválida y traslado activo`);
   } finally {
    await browser.close();
   }
  }
 } finally {
  if (server) await new Promise(resolve => server.close(resolve));
  await fs.rm(dir, { recursive: true, force: true });
 }
}
run().catch(error => { console.error(error); process.exitCode = 1; });
