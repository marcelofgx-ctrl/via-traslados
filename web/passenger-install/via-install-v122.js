// Passenger home only. No requests to the booking API and no timer in background tabs.
(() => {
  'use strict';
  const home = document.querySelector('body[data-page="passenger"] #inicio');
  if (!home || window.top !== window || !window.isSecureContext) return;
  const ua = navigator.userAgent;
  const ios = /iPhone|iPad|iPod/i.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1);
  if (!(ios || /Android/i.test(ua) || navigator.userAgentData?.mobile)) return;
  if (/; wv\)|FBAN|FBAV|Instagram|Line\//i.test(ua)) return;

  const mode = matchMedia('(display-mode: standalone), (display-mode: minimal-ui), (display-mode: fullscreen), (display-mode: window-controls-overlay)');
  const key = 'via.passenger.install.v1';
  const repeat = 5 * 60_000;
  let memory = '', wake, fade, promptEvent, bubble, observing, busy = false;
  let due = Date.now() + 30_000;
  const read = () => { try { return localStorage.getItem(key) || memory; } catch { return memory; } };
  function save(value) {
    memory = String(value);
    try { localStorage.setItem(key, memory); } catch { /* private browsing */ }
  }
  const installed = () => navigator.standalone || mode.matches || read() === 'installed';
  const stopped = () => installed() || read() === 'never';
  function hide() {
    clearTimeout(fade);
    observing?.disconnect();
    bubble?.remove();
    bubble = null;
  }
  function finish() {
    due = Infinity;
    clearTimeout(wake);
    promptEvent = null;
    if (read() !== 'never') save('installed');
    hide();
  }
  function schedule() {
    clearTimeout(wake);
    if (busy || document.hidden || stopped() || bubble) return;
    const next = Math.max(due, Number(read()) || 0);
    wake = setTimeout(offer, Math.max(0, next - Date.now()));
  }
  function later() {
    due = Date.now() + repeat;
    save(due);
    hide();
    schedule();
  }
  function quiet() {
    const active = document.activeElement;
    return !document.hidden && !document.body.matches('.in-booking,.in-identity,.via-address-editing')
      && home.getClientRects().length && !home.matches('.hidden,[hidden]')
      && !document.querySelector('#header-menu:not(.hidden), #solicitar:not(.hidden), dialog[open], [aria-modal="true"]:not([hidden]):not(.hidden)')
      && !active?.matches('input, textarea, select, [contenteditable="true"]')
      && !document.querySelector('#home-origin').value.trim()
      && !document.querySelector('#home-destination').value.trim();
  }
  function offer() {
    if (busy || stopped() || bubble || document.hidden) return;
    if (Number(read()) > Date.now()) return schedule();
    // Wait for a user event to return to the idle home instead of polling the page.
    if (!quiet()) return;
    show();
  }
  function place() {
    const badge = home.querySelector('.via120-identity')?.getBoundingClientRect();
    const form = home.querySelector('.reference-booking')?.getBoundingClientRect();
    const credit = home.querySelector('.via120-photo-credit')?.getBoundingClientRect();
    if (!badge || !form || !credit || badge.top < 0) return false;

    // Prefer the static benefits panel. Keep links, version, fields and navigation uncovered.
    const end = Math.min(form.top, innerHeight);
    const bands = [[credit.bottom, end], [badge.bottom, Math.min(credit.top, end)]];
    bubble.classList.remove('compact');
    if (!bands.some(([a,b]) => b - a >= bubble.offsetHeight + 8)) bubble.classList.add('compact');
    const height = bubble.offsetHeight;
    for (const [a, b] of bands) {
      if (b - a < height + 8) continue;
      bubble.style.top = Math.round((a + b - height) / 2) + 'px';
      return true;
    }
    return false;
  }
  function show() {
    const en = home.lang === 'en';
    const t = (es, english) => en ? english : es;
    bubble = document.createElement('aside');
    bubble.id = 'via-install';
    bubble.lang = en ? 'en' : 'es-UY';
    bubble.setAttribute('aria-label', t('Instalar Vía Traslados', 'Install Vía Traslados'));
    const root = bubble.attachShadow({mode:'open'});
    root.innerHTML = `
      <style>
        :host{position:fixed;display:block;z-index:100;inset-inline:0;margin:auto;width:min(362px,calc(100% - 24px));text-align:left;color-scheme:light}
        section{position:relative;font:14px/1.25 system-ui,sans-serif;color:#094b43;background:linear-gradient(112deg,#fff 32%,#e4fcf6);
          border:1px solid #bcf3e7;border-radius:21px;box-shadow:0 8px 28px #001e2870,0 1px 5px #012c3926;padding:12px 13px 10px}
        @media(prefers-reduced-motion:no-preference){section{animation:rise .32s ease-out}}
        @keyframes rise{from{opacity:0;transform:translateY(6px)}}
        header,footer,button{display:flex;align-items:center}
        header{gap:10px;padding-right:21px}
        img{border-radius:13px;box-shadow:0 2px 7px #00665521;flex:none}
        strong{display:block;font-size:clamp(14px,4.2vw,16px);letter-spacing:-.4px}
        p{margin:3px 0 0;color:#365d56;font-size:13px}
        footer{gap:5px;justify-content:space-between;margin-top:9px}
        button{justify-content:center;cursor:pointer;min-height:40px;border:0;background:none;color:#375e58;font:600 12px system-ui;padding:0 6px;border-radius:14px}
        button:focus-visible{outline:3px solid #145cba;outline-offset:1px}
        #close{position:absolute;right:0;top:0;width:38px;font-size:22px;font-weight:400}
        #install{flex:1;max-width:185px;color:white;background:linear-gradient(110deg,#00836d,#00584f);font-size:14px;gap:6px;box-shadow:0 3px 8px #075b4729}
        @media(max-width:359px){section{padding:9px 10px 7px}header{gap:7px}img{width:36px;height:36px}footer{margin-top:6px}#install{font-size:13px}}
        :host(.compact) section{padding:6px 10px;border-radius:17px}
        :host(.compact) header{gap:6px;min-height:30px}
        :host(.compact) img{width:30px;height:30px;border-radius:9px}
        :host(.compact) footer{margin-top:4px}
        :host(.compact) strong{font-size:14px}
        :host(.compact:not(.guide)) p,:host(.compact.guide) strong{display:none}
        :host(.compact.guide) p{font-size:12px;margin:0}
      </style>
      <section>
        <header>
          <img src="./via-pwa-192.png" width="44" height="44" alt="">
          <div><strong>${t('Llevá Vía Traslados con vos','Take Vía Traslados with you')}</strong>
          <p aria-live="polite">${t('Accedé a tus reservas desde la pantalla de inicio.','Open your bookings from your home screen.')}</p></div>
        </header>
        <button id="close" type="button" aria-label="${t('Recordarme en 5 minutos','Remind me in 5 minutes')}">×</button>
        <footer>
          <button id="install" type="button"><svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4"/></svg><span></span></button>
          <button id="never" type="button">${t('No mostrar más','Don’t show again')}</button>
        </footer>
      </section>`;
    const cta = root.querySelector('#install');
    const label = cta.querySelector('span');
    label.textContent = promptEvent ? t('Instalar','Install') : t('Cómo instalar','How to install');
    function guide() {
      clearTimeout(fade);
      bubble.classList.add('guide');
      root.querySelector('img').hidden = true;
      root.querySelector('strong').textContent = t('Agregá Vía a tu inicio','Add Vía to your home screen');
      root.querySelector('p').textContent = ios
        ? t('En Safari, tocá Compartir → Agregar a la pantalla de inicio → Agregar.', 'In Safari, tap Share, then Add to Home Screen. Tap Add.')
        : t('En el menú, elegí Instalar app o Agregar a la pantalla de inicio.', 'Open the menu → Install app or Add to Home screen.');
      cta.textContent = t('Entendido','Got it');
      cta.onclick = later;
      if (!place()) { hide(); schedule(); }
    }
    cta.onclick = async () => {
      const event = promptEvent;
      if (!event) return guide();
      promptEvent = null;
      busy = true;
      clearTimeout(fade);
      cta.disabled = true;
      try {
        const result = await event.prompt() || await event.userChoice;
        if (stopped()) return;
        if (result?.outcome === 'accepted') finish();
        else later();
      } catch {
        if (bubble && !stopped()) { cta.disabled = false; guide(); }
      } finally {
        busy = false;
        schedule();
      }
    };
    root.querySelector('#close').onclick = later;
    root.querySelector('#never').onclick = () => { due = Infinity; save('never'); hide(); };
    document.body.append(bubble);
    if (!place()) return hide();
    due = Date.now() + repeat;
    save(due);
    observing = new MutationObserver(() => {
      if (bubble && (!quiet() || !place())) { hide(); schedule(); }
    });
    for (const el of [document.body, home, document.querySelector('#solicitar'), document.querySelector('#header-menu')]) {
      if (el) observing.observe(el, {attributes:true, attributeFilter:['class','hidden','lang']});
    }
    fade = setTimeout(() => {
      if (document.activeElement !== bubble) { hide(); schedule(); }
    }, 16_000);
  }

  window.addEventListener('appinstalled', finish);
  mode.addEventListener?.('change', () => { if (mode.matches) finish(); });
  if (mode.matches || navigator.standalone) return finish();
  if (read() === 'never') return;
  window.addEventListener('beforeinstallprompt', e => {
    if (read() === 'never' || mode.matches || navigator.standalone) return;
    e.preventDefault();
    // A new eligible prompt can follow an uninstall.
    if (read() === 'installed') { save(''); due = Date.now() + 30_000; }
    promptEvent = e;
    if (bubble) {
      const label = bubble.shadowRoot.querySelector('#install span');
      if (label) label.textContent = home.lang === 'en' ? 'Install' : 'Instalar';
    }
    schedule();
  });
  if (navigator.getInstalledRelatedApps) {
    navigator.getInstalledRelatedApps().then(apps => {
      const url = document.querySelector('link[rel="manifest"]').href;
      if (apps.some(a => a.platform === 'webapp' && a.url === url)) finish();
    }).catch(() => {});
  }
  window.addEventListener('storage', e => {
    if (e.key !== key) return;
    memory = e.newValue || '';
    hide();
    schedule();
  });
  function resume() {
    if (document.hidden || stopped()) { clearTimeout(wake); hide(); return; }
    if (due <= Date.now()) due = Date.now() + 3000;
    schedule();
  }
  document.addEventListener('visibilitychange', resume);
  window.addEventListener('pageshow', resume);
  window.addEventListener('pagehide', () => { clearTimeout(wake); hide(); });
  for (const type of ['pointerdown', 'focusin', 'keydown', 'input', 'change', 'click']) {
    document.addEventListener(type, e => {
      if (e.key === 'Escape' && bubble) return later();
      if (e.target === bubble || busy || due === Infinity) return;
      if (!bubble && due - Date.now() >= 10_000) return;
      if (bubble) hide();
      due = Math.max(due, Date.now() + 10_000);
      schedule();
    }, true);
  }
  document.addEventListener('focusout', () => {
    if (!bubble && !busy && !stopped()) resume();
  });
  window.addEventListener('resize', () => {
    if (bubble && !place()) hide();
    resume();
  });
  document.addEventListener('scroll', () => {
    if (bubble) { hide(); schedule(); }
  }, {capture:true, passive:true});
  schedule();
})();
